package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationResult;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.catalog.MiniproCatalog;

import android.content.Context;

import com.diamon.curso.utils.AssetHelper;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Adaptador de {@link ProgrammerBackend} para MiniPro 0.7.4
 * ({@code libminipro_bin.so}) con soporte para TL866CS, TL866A, TL866II+,
 * T48, T56 y T76.
 *
 * <p>Pasa siempre {@code --infoic} y {@code --logicic} apuntando a los XML
 * verificados dentro de {@code getFilesDir()/usr/share/minipro}, impide rutas
 * externas o duplicadas y bloquea actualizaciones de firmware o cambios
 * automáticos de fusibles/protección.</p>
 */
public final class MiniproBackend implements ProgrammerBackend {

    private static final Set<OperationType> SUPPORTED = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.IDENTIFY_PROGRAMMER, OperationType.PROBE,
            OperationType.READ, OperationType.VERIFY,
            OperationType.WRITE, OperationType.ERASE, OperationType.CUSTOM)));

    @Override
    public String getEngineId() {
        return CapabilityRegistry.ENGINE_MINIPRO;
    }

    @Override
    public Set<OperationType> getSupportedOperations() {
        return SUPPORTED;
    }

    /**
     * Parsea la salida de {@code minipro -k} para distinguir modelos que
     * comparten VID:PID ({@code a466:0a53} → TL866II+, T48, T56) así como
     * TL866A/CS y T76.
     */
    public static String parseProgrammerProbe(String output) {
        if (output == null || output.isEmpty()) return null;
        for (String rawLine : output.split("\\r?\\n")) {
            String line = rawLine.trim().toLowerCase(Locale.US);
            if (line.startsWith("tl866a:")) {
                return line.contains("tl866cs") ? "TL866CS" : "TL866A";
            }
            if (line.startsWith("tl866ii:")) {
                return "TL866II+";
            }
            if (line.startsWith("t48:")) {
                return "T48";
            }
            if (line.startsWith("t56:")) {
                return "T56";
            }
            if (line.startsWith("t76:")) {
                return "T76";
            }
        }
        return null;
    }

    /** True si {@code algorithm.xml} está presente en el directorio aprobado de MiniPro. */
    public static boolean hasAlgorithmXml(File miniproShareDir) {
        if (miniproShareDir == null) return false;
        File algo = new File(miniproShareDir, "algorithm.xml");
        return algo.isFile() && algo.length() > 1024L;
    }

    @Override
    public String validate(OperationRequest request) {
        if (request == null) return "Null operation request";
        if (request.operationType == OperationType.IDENTIFY_PROGRAMMER) {
            return null;
        }
        if (request.operationType == OperationType.CUSTOM) {
            return validateCustomArgs(request.customArgs);
        }
        if (request.operationType != OperationType.PROBE
                && (request.chipName == null || request.chipName.trim().isEmpty())) {
            return "Chip reference (-p <chip>) is required for MiniPro";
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

    /** Valida argumentos personalizados de terminal para evitar fugas o cambios peligrosos. */
    public static String validateCustomArgs(List<String> args) {
        if (args == null) return null;
        for (String a : args) {
            if (a == null) continue;
            if ("--infoic".equals(a) || a.startsWith("--infoic=")) {
                return "Manual --infoic override is not permitted; app uses verified internal catalog";
            }
            if ("--logicic".equals(a) || a.startsWith("--logicic=")) {
                return "Manual --logicic override is not permitted; app uses verified internal catalog";
            }
            if (a.startsWith("-F") || "--update".equals(a) || a.startsWith("--update=")) {
                return "Automatic programmer firmware updates (-F/--update) are blocked for safety";
            }
            if ("-P".equals(a) || "--protect".equals(a) || "-u".equals(a) || "--unprotect".equals(a)) {
                return "Automatic protection changes are disabled in standard operations";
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
        File binary = AssetHelper.resolveNativeBinary(context, "libminipro_bin.so");
        if (binary == null || !binary.isFile()) {
            throw new IllegalArgumentException("MiniPro binary (libminipro_bin.so) missing");
        }
        if (!AssetHelper.ensureMiniproCatalogsReady(context)) {
            throw new IllegalArgumentException("MiniPro XML catalogs could not be prepared (check free storage)");
        }
        File shareDir = AssetHelper.getMiniproShareDir(context);
        // Si es T56 o T76 y la operación accede al chip (no -k/-V/-h), comprobar algorithm.xml
        if (MiniproCatalog.programmerNeedsAlgorithmXml(request.programmerSpec)
                && request.operationType != OperationType.IDENTIFY_PROGRAMMER
                && requiresUsb(request, request.customArgs)
                && !isPresenceCheck(request.customArgs)
                && !hasAlgorithmXml(shareDir)) {
            throw new IllegalArgumentException(
                    request.programmerSpec + " requires algorithm.xml (external FPGA algorithms not bundled)");
        }

        List<String> args = buildArgs(request, shareDir);
        boolean needsUsb = requiresUsb(request, args);
        String equivalent = FlashromBackend.formatCommand("minipro", args);
        return new PreparedInvocation(binary, args.toArray(new String[0]), needsUsb, false, equivalent);
    }

    /** Construye el vector de argumentos de minipro con --infoic y --logicic aprobados. */
    public static List<String> buildArgs(OperationRequest request, File approvedShareDir) {
        List<String> args = new ArrayList<>();
        File infoic = new File(approvedShareDir, "infoic.xml");
        File logicic = new File(approvedShareDir, "logicic.xml");
        // Validar canónicamente que las rutas permanecen dentro del directorio aprobado
        try {
            String baseCanon = approvedShareDir.getCanonicalPath();
            String infoCanon = infoic.getCanonicalPath();
            String logicCanon = logicic.getCanonicalPath();
            if (infoCanon.startsWith(baseCanon + File.separator)) {
                args.add("--infoic");
                args.add(infoCanon);
            }
            if (logicCanon.startsWith(baseCanon + File.separator)) {
                args.add("--logicic");
                args.add(logicCanon);
            }
        } catch (IOException e) {
            args.add("--infoic");
            args.add(infoic.getAbsolutePath());
            args.add("--logicic");
            args.add(logicic.getAbsolutePath());
        }

        if (request.operationType == OperationType.CUSTOM) {
            // Sin dispositivo, MiniPro pregunta por stdin. -q selecciona el XML sin interacción.
            if (queriesCatalog(request.customArgs) && request.customArgs.stream().noneMatch(
                    a -> a.startsWith("-q") || a.equals("--programmer") || a.startsWith("--programmer="))) {
                args.add("-q");
                switch (request.programmerSpec) {
                    case "TL866CS":
                    case "TL866A": args.add("TL866A"); break;
                    case "T48":
                    case "T56":
                    case "T76": args.add(request.programmerSpec); break;
                    default: args.add("TL866II"); break;
                }
            }
            args.addAll(request.customArgs);
            return args;
        }
        if (request.operationType == OperationType.IDENTIFY_PROGRAMMER) {
            args.add("-k");
            return args;
        }
        if (request.operationType == OperationType.PROBE) {
            if (request.chipName != null && !request.chipName.isEmpty()) {
                args.add("-p");
                args.add(request.chipName);
                args.add("-D");
            } else {
                args.add("-a");
                args.add("8");
            }
            return args;
        }

        args.add("-p");
        args.add(request.chipName);
        File file = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;
        switch (request.operationType) {
            case READ:
                args.add("-r");
                args.add(request.targetFile.getAbsolutePath());
                break;
            case WRITE:
                args.add("-w");
                args.add(file.getAbsolutePath());
                if (!request.verifyAfterWrite) {
                    args.add("-v"); // En minipro, -v = skip verify! (Distinto de flashrom!)
                }
                break;
            case VERIFY:
                args.add("-m");
                args.add(file.getAbsolutePath());
                break;
            case ERASE:
                args.add("-E");
                break;
            default:
                break;
        }
        return args;
    }

    public static boolean isPresenceCheck(List<String> args) {
        return args.size() == 1 && ("-k".equals(args.get(0)) || "--presence_check".equals(args.get(0)));
    }

    private static boolean queriesCatalog(List<String> args) {
        for (String a : args) {
            if ("-l".equals(a) || "--list".equals(a) || a.startsWith("-L") || a.startsWith("-d")
                    || "--search".equals(a) || a.startsWith("--search=")
                    || "--get_info".equals(a) || a.startsWith("--get_info=")) return true;
        }
        return false;
    }

    public static boolean requiresUsb(OperationRequest request, List<String> args) {
        if (request == null || request.operationType != OperationType.CUSTOM || args == null) return true;
        return !queriesCatalog(args) && Collections.disjoint(args,
                Arrays.asList("-V", "--version", "-h", "--help", "-Q", "--query_supported"));
    }

    @Override
    public OperationResult evaluate(OperationRequest request, int exitCode, String fullOutput,
                                    File outputFile, File backupFile, long durationMs) {
        String sid = request != null ? request.sessionId : "";
        String out = fullOutput != null ? fullOutput : "";
        if (request != null && request.operationType == OperationType.IDENTIFY_PROGRAMMER) {
            String detected = parseProgrammerProbe(out);
            if (exitCode == 0 && detected != null) {
                return new OperationResult.Builder(sid, OperationResult.Status.PROBE_OK)
                        .exitCode(0)
                        .message(detected)
                        .durationMs(durationMs)
                        .build();
            }
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(exitCode == 0 ? 1 : exitCode)
                    .errorCode("MINIPRO_UNKNOWN_PROGRAMMER")
                    .message("Could not identify connected MiniPro programmer")
                    .durationMs(durationMs)
                    .build();
        }

        if (out.contains("Verification failed at address")) {
            long mismatch = parseMiniproMismatchAddress(out);
            return new OperationResult.Builder(sid, OperationResult.Status.MISMATCH_FOUND)
                    .exitCode(exitCode == 0 ? 1 : exitCode)
                    .firstMismatchOffset(mismatch)
                    .recoveryBackupFile(backupFile)
                    .errorCode("MINIPRO_VERIFY_MISMATCH")
                    .durationMs(durationMs)
                    .build();
        }

        if (exitCode != 0) {
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(exitCode)
                    .recoveryBackupFile(backupFile)
                    .errorCode("MINIPRO_ERROR")
                    .durationMs(durationMs)
                    .build();
        }

        OperationType op = request != null ? request.operationType : OperationType.CUSTOM;
        OperationResult.Status st;
        if (op == OperationType.READ) {
            st = OperationResult.Status.READ_COMPLETE;
        } else if (op == OperationType.VERIFY) {
            st = OperationResult.Status.VERIFIED_OK;
        } else if (op == OperationType.WRITE) {
            st = request.verifyAfterWrite ? OperationResult.Status.VERIFIED_OK : OperationResult.Status.WRITE_UNVERIFIED;
        } else {
            st = OperationResult.Status.PROBE_OK;
        }
        long actual = (outputFile != null && outputFile.isFile()) ? outputFile.length() : -1L;
        return new OperationResult.Builder(sid, st)
                .exitCode(0)
                .outputFile(outputFile)
                .recoveryBackupFile(backupFile)
                .actualBytes(actual)
                .expectedBytes(request != null ? request.expectedBytes : -1L)
                .durationMs(durationMs)
                .build();
    }

    @Override
    public boolean requiresPro(OperationRequest request, List<String> args) {
        // Clasificar por significado: en minipro -v significa "skip verify", NO verify;
        // los cambios de protección/fusibles requieren política explícita.
        if (request != null && request.operationType.requiresPro) return true;
        return false;
    }

    private static long parseMiniproMismatchAddress(String out) {
        int idx = out.indexOf("0x");
        if (idx < 0) return -1L;
        int end = idx + 2;
        while (end < out.length() && Character.digit(out.charAt(end), 16) >= 0) {
            end++;
        }
        if (end <= idx + 2) return -1L;
        try {
            return Long.parseLong(out.substring(idx + 2, end), 16);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }
}
