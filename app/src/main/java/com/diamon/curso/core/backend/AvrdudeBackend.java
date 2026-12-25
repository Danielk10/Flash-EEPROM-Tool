package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationResult;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.PtyBridge;

import android.content.Context;

import com.diamon.curso.utils.AssetHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adaptador de {@link ProgrammerBackend} para AVRDUDE 8.3
 * ({@code libavrdude_bin.so} + {@code avrdude.conf} de la misma revisión).
 *
 * <p>Soporta USBasp, USBtinyISP, AVRISP mkII (USB directo mediante la libusb
 * parcheada) y Arduino como ISP / cargadores STK500 (mediante PtyBridge).
 * Distingue Flash y EEPROM interna y mantiene fusibles, bloqueos y reloj
 * fuera de las operaciones estándar.</p>
 */
public final class AvrdudeBackend implements ProgrammerBackend {

    private static final Set<OperationType> SUPPORTED = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ, OperationType.VERIFY,
            OperationType.WRITE, OperationType.ERASE, OperationType.CUSTOM)));

    private static final Pattern SIGNATURE_PATTERN = Pattern.compile(
            "Device signature\\s*=\\s*0x([0-9a-fA-F]{6})", Pattern.CASE_INSENSITIVE);

    @Override
    public String getEngineId() {
        return CapabilityRegistry.ENGINE_AVRDUDE;
    }

    @Override
    public Set<OperationType> getSupportedOperations() {
        return SUPPORTED;
    }

    public static boolean isSerialAvrProgrammer(String prog) {
        if (prog == null) return false;
        String lower = prog.trim().toLowerCase(Locale.US);
        return lower.equals("arduino") || lower.equals("stk500v1") || lower.equals("stk500v2")
                || lower.equals("wiring") || lower.equals("avr109") || lower.equals("urclock");
    }

    @Override
    public String validate(OperationRequest request) {
        if (request == null) return "Null operation request";
        if (request.operationType == OperationType.CUSTOM) {
            return validateCustomArgs(request.customArgs);
        }
        String part = resolvePartId(request);
        if (part.isEmpty()) {
            return "AVR MCU part (e.g. m328p, t85) is required";
        }
        String mem = resolveMemoryRegion(request);
        if (!"flash".equals(mem) && !"eeprom".equals(mem)) {
            return "Standard AVR operations only allow 'flash' or 'eeprom' (fuses/locks blocked): " + mem;
        }
        if ((request.operationType == OperationType.WRITE || request.operationType == OperationType.VERIFY)
                && request.targetFile == null && request.frozenInputFile == null) {
            return "Image file is required";
        }
        if (request.operationType == OperationType.READ && request.targetFile == null) {
            return "Output file is required";
        }
        return null;
    }

    public static String validateCustomArgs(List<String> args) {
        if (args == null) return null;
        for (String a : args) {
            if (a == null) continue;
            String lower = a.toLowerCase(Locale.US);
            if (lower.startsWith("lfuse:") || lower.startsWith("hfuse:")
                    || lower.startsWith("efuse:") || lower.startsWith("lock:")
                    || lower.contains("fuse:w:") || lower.contains("lock:w:")) {
                return "Fuse/lock-bit writes are disabled in standard operations to prevent bricking the AVR";
            }
            if ("-C".equals(a) || a.startsWith("-C")) {
                return "Manual -C override is not permitted; app passes verified avrdude.conf";
            }
        }
        return null;
    }

    @Override
    public PreparedInvocation prepare(Context context, OperationRequest request, String serialPort) {
        String err = validate(request);
        if (err != null) {
            throw new IllegalArgumentException(err);
        }
        File binary = AssetHelper.resolveNativeBinary(context, "libavrdude_bin.so");
        if (binary == null || !binary.isFile()) {
            throw new IllegalArgumentException("AVRDUDE binary (libavrdude_bin.so) missing");
        }
        File conf = AssetHelper.ensureAvrdudeConfigReady(context);
        if (conf == null || !conf.isFile()) {
            throw new IllegalArgumentException("AVRDUDE configuration (avrdude.conf) missing");
        }
        boolean isSerial = SerialOptions.baud(request) > 0;
        List<String> args = buildArgs(request, conf, serialPort);
        String equivalent = FlashromBackend.formatCommand("avrdude", args);
        return new PreparedInvocation(binary, args.toArray(new String[0]), !isSerial && !SerialOptions.offline(request), isSerial, equivalent);
    }

    /** Construye los argumentos de AVRDUDE (pure Java para pruebas unitarias). */
    public static List<String> buildArgs(OperationRequest request, File avrdudeConf, String serialPortPath) {
        List<String> args = new ArrayList<>();
        if (avrdudeConf != null) {
            args.add("-C");
            args.add(avrdudeConf.getAbsolutePath());
        }
        if (request.operationType == OperationType.CUSTOM) {
            if (serialPortPath != null && SerialOptions.value(request.customArgs, "-c") == null) {
                args.add("-c");
                args.add(resolveProgrammerId(request));
            }
            args.addAll(serialPortPath == null ? request.customArgs
                    : SerialOptions.withPort(request.customArgs, "-P", serialPortPath));
            if (serialPortPath != null) {
                if (SerialOptions.value(request.customArgs, "-b") == null) {
                    args.add("-b");
                    args.add(Integer.toString(SerialOptions.baud(request)));
                }
            }
            return args;
        }
        String prog = resolveProgrammerId(request);
        String part = resolvePartId(request);
        args.add("-c");
        args.add(prog);
        args.add("-p");
        args.add(part);
        if (isSerialAvrProgrammer(prog) && serialPortPath != null && !serialPortPath.isEmpty()) {
            args.add("-P");
            args.add(serialPortPath);
            args.add("-b");
            args.add(Integer.toString(SerialOptions.baud(request)));
        }

        String mem = resolveMemoryRegion(request);
        File file = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;
        switch (request.operationType) {
            case PROBE:
                // Lectura de firma solamente (-n evita cualquier modificación accidental)
                args.add("-n");
                break;
            case READ: {
                String fmt = file.getName().toLowerCase(Locale.US).endsWith(".hex") ? "i" : "r";
                args.add("-U");
                args.add(mem + ":r:" + file.getAbsolutePath() + ":" + fmt);
                break;
            }
            case WRITE: {
                String fmt = file.getName().toLowerCase(Locale.US).endsWith(".hex") ? "i" : "r";
                // Preservar flash si se escribe solo EEPROM (-D evita borrado completo del chip)
                if ("eeprom".equals(mem)) {
                    args.add("-D");
                }
                if (!request.verifyAfterWrite) {
                    args.add("-V");
                }
                args.add("-U");
                args.add(mem + ":w:" + file.getAbsolutePath() + ":" + fmt);
                break;
            }
            case VERIFY: {
                String fmt = file.getName().toLowerCase(Locale.US).endsWith(".hex") ? "i" : "r";
                args.add("-U");
                args.add(mem + ":v:" + file.getAbsolutePath() + ":" + fmt);
                break;
            }
            case ERASE:
                args.add("-e");
                break;
            default:
                break;
        }
        return args;
    }

    public static String parseDeviceSignature(String output) {
        if (output == null) return null;
        Matcher m = SIGNATURE_PATTERN.matcher(output);
        return m.find() ? m.group(1).toLowerCase(Locale.US) : null;
    }

    @Override
    public OperationResult evaluate(OperationRequest request, int exitCode, String fullOutput,
                                    File outputFile, File backupFile, long durationMs) {
        String sid = request != null ? request.sessionId : "";
        String out = fullOutput != null ? fullOutput : "";
        String sig = parseDeviceSignature(out);

        if (out.contains("verification error") || out.contains("content mismatch")) {
            return new OperationResult.Builder(sid, OperationResult.Status.MISMATCH_FOUND)
                    .exitCode(exitCode == 0 ? 1 : exitCode)
                    .recoveryBackupFile(backupFile)
                    .errorCode("AVRDUDE_MISMATCH")
                    .message("AVR verification error")
                    .durationMs(durationMs)
                    .build();
        }
        if (exitCode != 0) {
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(exitCode)
                    .recoveryBackupFile(backupFile)
                    .errorCode("AVRDUDE_ERROR")
                    .message(sig != null ? "Signature 0x" + sig : "AVRDUDE failed")
                    .durationMs(durationMs)
                    .build();
        }

        // Comprobar firma si el perfil la declara
        if (request != null && request.chipProfile != null && request.chipProfile.avr != null
                && !request.chipProfile.avr.signatureHex.isEmpty() && sig != null
                && !request.chipProfile.avr.signatureHex.equalsIgnoreCase(sig)) {
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(1)
                    .errorCode("AVR_SIGNATURE_MISMATCH")
                    .message("Unexpected AVR signature 0x" + sig + " (expected 0x" + request.chipProfile.avr.signatureHex + ")")
                    .durationMs(durationMs)
                    .build();
        }

        OperationType op = request != null ? request.operationType : OperationType.CUSTOM;
        OperationResult.Status st;
        if (op == OperationType.READ) st = OperationResult.Status.READ_COMPLETE;
        else if (op == OperationType.VERIFY) st = OperationResult.Status.VERIFIED_OK;
        else if (op == OperationType.WRITE) st = request.verifyAfterWrite ? OperationResult.Status.VERIFIED_OK : OperationResult.Status.WRITE_UNVERIFIED;
        else st = OperationResult.Status.PROBE_OK;

        long actual = (outputFile != null && outputFile.isFile()) ? outputFile.length() : -1L;
        return new OperationResult.Builder(sid, st)
                .exitCode(0)
                .outputFile(outputFile)
                .recoveryBackupFile(backupFile)
                .actualBytes(actual)
                .message(sig != null ? "AVR signature 0x" + sig : "")
                .durationMs(durationMs)
                .build();
    }

    @Override
    public boolean requiresPro(OperationRequest request, List<String> args) {
        return false;
    }

    public static String resolveProgrammerId(OperationRequest req) {
        if (req.operationType == OperationType.CUSTOM) {
            String requested = SerialOptions.value(req.customArgs, "-c");
            if (requested != null) return requested;
        }
        if (req.programmerSpec != null && !req.programmerSpec.isEmpty()) {
            String lower = req.programmerSpec.toLowerCase(Locale.US);
            if (lower.contains("usbasp")) return "usbasp";
            if (lower.contains("usbtiny")) return "usbtiny";
            if (lower.contains("avrispmk")) return "avrispmkII";
            if (lower.contains("stk500v1") || lower.contains("arduino_isp")) return "stk500v1";
            if (lower.contains("arduino")) return "arduino";
            return req.programmerSpec;
        }
        return "usbasp";
    }

    private static String resolvePartId(OperationRequest req) {
        if (req.chipProfile != null && req.chipProfile.avr != null
                && !req.chipProfile.avr.avrdudePart.isEmpty()) {
            return req.chipProfile.avr.avrdudePart;
        }
        return req.chipName != null ? req.chipName.trim() : "";
    }

    private static String resolveMemoryRegion(OperationRequest req) {
        if (req.regionName != null && !req.regionName.trim().isEmpty()) {
            return req.regionName.trim().toLowerCase(Locale.US);
        }
        return "flash";
    }
}
