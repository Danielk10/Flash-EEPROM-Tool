package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.FlashromExecutor;
import com.diamon.curso.core.OperationCoordinator;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationResult;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.ProToolPolicy;
import com.diamon.curso.core.SpiSpeed;
import com.diamon.curso.core.UsbController;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Adaptador de {@link ProgrammerBackend} para {@code flashrom}.
 * Encapsula la construcción de argumentos (-p, -c, SpiSpeed, -n, --progress),
 * la detección de chips ambiguos, las opciones de verificación y la política Pro.
 */
public final class FlashromBackend implements ProgrammerBackend {

    private static final Set<OperationType> SUPPORTED = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ, OperationType.VERIFY,
            OperationType.WRITE, OperationType.ERASE, OperationType.CHECK_WP,
            OperationType.UNLOCK_WP, OperationType.CUSTOM)));

    @Override
    public String getEngineId() {
        return CapabilityRegistry.ENGINE_FLASHROM;
    }

    @Override
    public Set<OperationType> getSupportedOperations() {
        return SUPPORTED;
    }

    @Override
    public String validate(OperationRequest request) {
        if (request == null) return "Null operation request";
        if (request.operationType != OperationType.CUSTOM
                && (request.programmerSpec == null || request.programmerSpec.isEmpty())) {
            return "No flashrom programmer specified";
        }
        if ((request.operationType == OperationType.WRITE || request.operationType == OperationType.VERIFY)
                && request.targetFile == null && request.frozenInputFile == null) {
            return "No image file selected";
        }
        if (request.operationType == OperationType.READ && request.targetFile == null) {
            return "No output file specified";
        }
        return null;
    }

    @Override
    public PreparedInvocation prepare(Context context, OperationRequest request, String serialPort) {
        String err = validate(request);
        if (err != null) {
            throw new IllegalArgumentException(err);
        }
        File bin = resolveBinary(context);
        List<String> args = buildArgs(request);
        String[] argArray = args.toArray(new String[0]);
        boolean needsSerial = UsbController.needsPtyBridge(request.programmerSpec);
        boolean isLocalOrDummy = UsbController.isLocalProgrammer(request.programmerSpec)
                || (request.programmerSpec != null && request.programmerSpec.startsWith("dummy"));
        String equivalent = formatCommand("flashrom", args);
        return new PreparedInvocation(bin, argArray, !needsSerial && !isLocalOrDummy, needsSerial, equivalent);
    }

    /** Construye los argumentos puros sin dependencias de Android (testeable en JVM). */
    public static List<String> buildArgs(OperationRequest request) {
        if (request.operationType == OperationType.CUSTOM && !request.customArgs.isEmpty()) {
            return new ArrayList<>(request.customArgs);
        }
        List<String> args = new ArrayList<>();
        String prog = request.programmerSpec;
        if (request.channel != null && !request.channel.isEmpty()
                && prog != null && prog.startsWith("ft2232_spi")
                && !prog.toLowerCase(Locale.US).contains("port=")) {
            String sep = prog.contains(":") ? "," : ":";
            prog = prog + sep + "port=" + request.channel.toUpperCase(Locale.US);
        }
        args.add("-p");
        args.add(prog);

        if (request.chipName != null && !request.chipName.isEmpty()
                && (prog == null || !prog.startsWith("dummy"))) {
            args.add("-c");
            args.add(request.chipName);
        }

        File inputFile = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;
        switch (request.operationType) {
            case READ:
                args.add("-r");
                args.add(request.targetFile.getAbsolutePath());
                args.add("--progress");
                break;
            case WRITE:
                args.add("-w");
                args.add(inputFile.getAbsolutePath());
                if (!request.verifyAfterWrite) {
                    args.add("-n");
                }
                args.add("--progress");
                break;
            case VERIFY:
                args.add("-v");
                args.add(inputFile.getAbsolutePath());
                args.add("--progress");
                break;
            case ERASE:
                args.add("--erase");
                args.add("--progress");
                break;
            case CHECK_WP:
                args.add("--wp-status");
                break;
            case UNLOCK_WP:
                args.add("--wp-disable");
                break;
            case PROBE:
            default:
                break;
        }
        return args;
    }

    @Override
    public OperationResult evaluate(OperationRequest request, int exitCode, String fullOutput,
                                    File outputFile, File backupFile, long durationMs) {
        String sid = request != null ? request.sessionId : "";
        String out = fullOutput != null ? fullOutput : "";
        FlashromExecutor.AmbiguityInfo amb = FlashromExecutor.parseOutputForAmbiguity(out);
        if (amb.multipleChipsFound) {
            return new OperationResult.Builder(sid, OperationResult.Status.AMBIGUOUS_CHIP)
                    .exitCode(exitCode)
                    .suggestedChips(amb.suggestedChips)
                    .recoveryBackupFile(backupFile)
                    .errorCode("FLASHROM_AMBIGUOUS_CHIP")
                    .message("Multiple matching flash chip definitions found")
                    .durationMs(durationMs)
                    .build();
        }
        if (exitCode != 0) {
            long mismatch = OperationCoordinator.parseFirstMismatchOffset(out);
            OperationResult.Status st = (mismatch >= 0L || out.contains("FAILED at 0x"))
                    ? OperationResult.Status.MISMATCH_FOUND : OperationResult.Status.FAILED;
            return new OperationResult.Builder(sid, st)
                    .exitCode(exitCode)
                    .firstMismatchOffset(mismatch)
                    .recoveryBackupFile(backupFile)
                    .errorCode(st == OperationResult.Status.MISMATCH_FOUND ? "FLASHROM_MISMATCH" : "FLASHROM_ERROR")
                    .durationMs(durationMs)
                    .build();
        }
        OperationType op = request != null ? request.operationType : OperationType.CUSTOM;
        OperationResult.Status status;
        if (op == OperationType.READ) {
            status = OperationResult.Status.READ_COMPLETE;
        } else if (op == OperationType.WRITE) {
            boolean verified = request.verifyAfterWrite && out.contains("VERIFIED");
            status = verified ? OperationResult.Status.VERIFIED_OK : OperationResult.Status.WRITE_UNVERIFIED;
        } else if (op == OperationType.VERIFY) {
            status = OperationResult.Status.VERIFIED_OK;
        } else {
            status = OperationResult.Status.PROBE_OK;
        }
        long actualBytes = (outputFile != null && outputFile.isFile()) ? outputFile.length() : -1L;
        return new OperationResult.Builder(sid, status)
                .exitCode(0)
                .outputFile(outputFile)
                .recoveryBackupFile(backupFile)
                .actualBytes(actualBytes)
                .expectedBytes(request != null ? request.expectedBytes : -1L)
                .durationMs(durationMs)
                .build();
    }

    @Override
    public boolean requiresPro(OperationRequest request, List<String> args) {
        if (request != null && request.operationType.requiresPro) return true;
        return args != null && ProToolPolicy.requiresPro(args.toArray(new String[0]));
    }

    public static File resolveBinary(Context context) {
        File preferred = new File(context.getFilesDir(), "usr/sbin/flashrom");
        if (preferred.isFile()) return preferred;
        return new File(context.getApplicationInfo().nativeLibraryDir, "libflashrom_bin.so");
    }

    static String formatCommand(String cmd, List<String> args) {
        StringBuilder sb = new StringBuilder(cmd);
        for (String a : args) {
            sb.append(' ');
            if (a.contains(" ")) {
                sb.append('"').append(a).append('"');
            } else {
                sb.append(a);
            }
        }
        return sb.toString();
    }
}
