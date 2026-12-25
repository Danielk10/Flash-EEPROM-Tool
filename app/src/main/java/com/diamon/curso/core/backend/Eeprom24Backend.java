package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.EepromTool;
import com.diamon.curso.core.MemoryFamily;
import com.diamon.curso.core.OperationCoordinator;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationResult;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.catalog.ChipCatalog;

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

/**
 * Adaptador unificado para EEPROM I2C 24Cxx / 24LC1025 ({@code ch341eeprom},
 * {@code ch347eeprom}, {@code ft232heeprom}) y memorias extendidas de
 * {@code memtool} (SPI EEPROM 25LC/95xxx, Microwire 93Cxx, DataFlash AT45DB y
 * SPI NAND W25N-GV).
 */
public final class Eeprom24Backend implements ProgrammerBackend {

    private static final Set<OperationType> SUPPORTED = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ, OperationType.VERIFY,
            OperationType.WRITE, OperationType.ERASE)));

    private final String engineId;

    public Eeprom24Backend(String engineId) {
        this.engineId = engineId != null ? engineId : CapabilityRegistry.ENGINE_CH341EEPROM;
    }

    @Override
    public String getEngineId() {
        return engineId;
    }

    @Override
    public Set<OperationType> getSupportedOperations() {
        return SUPPORTED;
    }

    @Override
    public String validate(OperationRequest request) {
        if (request == null) return "Null request";
        if (request.chipProfile == null && (request.chipName == null || request.chipName.isEmpty())) {
            return "Explicit memory model is required";
        }
        if (CapabilityRegistry.ENGINE_FT232HEEPROM.equals(engineId)
                && request.channel != null && !request.channel.isEmpty()) {
            String ch = request.channel.trim().toUpperCase(Locale.US);
            if (!"A".equals(ch) && !"B".equals(ch)) {
                return "FTDI MPSSE supports channels A and B only (rejected channel " + ch + ")";
            }
        }
        if (CapabilityRegistry.ENGINE_MEMTOOL.equals(engineId)
                && request.family == MemoryFamily.MICROWIRE_EEPROM
                && request.programmerSpec != null
                && request.programmerSpec.toLowerCase(Locale.US).contains("ch347")) {
            return "Microwire 93Cxx is not supported on CH347";
        }
        if (request.family == MemoryFamily.SPI_NAND
                && (request.operationType == OperationType.WRITE || request.operationType == OperationType.ERASE)) {
            return "SPI NAND write/erase requires a verified per-model bad-block strategy";
        }
        if ((request.operationType == OperationType.WRITE || request.operationType == OperationType.VERIFY)
                && request.targetFile == null && request.frozenInputFile == null) {
            return "Image file is required";
        }
        if (request.operationType == OperationType.READ && request.targetFile == null) {
            return "Output file is required";
        }
        // Exigir tamaño exacto para EEPROM completas antes de iniciar escritura/verificación
        File input = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;
        if ((request.operationType == OperationType.WRITE || request.operationType == OperationType.VERIFY)
                && input != null && input.isFile()
                && request.family.requiresExactImageSize
                && request.family != MemoryFamily.DATAFLASH
                && request.expectedBytes > 0L
                && input.length() != request.expectedBytes) {
            return String.format(Locale.US,
                    "Exact image size required: %d bytes (got %d bytes)",
                    request.expectedBytes, input.length());
        }
        return null;
    }

    @Override
    public PreparedInvocation prepare(Context context, OperationRequest request, String serialPort) {
        String err = validate(request);
        if (err != null) {
            throw new IllegalArgumentException(err);
        }
        File binary = resolveBinary(context, engineId);
        if (binary == null || !binary.isFile()) {
            throw new IllegalArgumentException("Native engine binary missing for " + engineId);
        }
        List<String> args = buildArgs(engineId, request);
        String equivalent = FlashromBackend.formatCommand(engineId, args);
        return new PreparedInvocation(binary, args.toArray(new String[0]), true, false, equivalent);
    }

    public static List<String> buildArgs(String engineId, OperationRequest request) {
        if (request.operationType == OperationType.CUSTOM && !request.customArgs.isEmpty()) {
            return new ArrayList<>(request.customArgs);
        }
        List<String> args = new ArrayList<>();
        String nativeChip = resolveNativeChipId(engineId, request);
        File file = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;

        if (CapabilityRegistry.ENGINE_MEMTOOL.equals(engineId)) {
            args.add("--family");
            args.add(toMemtoolFamily(request.family));
            args.add("--chip");
            args.add(nativeChip);
            args.add("--transport");
            args.add(toMemtoolTransport(request.programmerSpec));
            if (request.channel != null && !request.channel.isEmpty()) {
                args.add("--channel");
                args.add(request.channel.toUpperCase(Locale.US));
            }
            if (request.rawOob) {
                args.add("--raw-oob");
            }
            appendOpArgs(args, request.operationType, file);
            args.add("--events");
            return args;
        }

        // ch341eeprom / ch347eeprom / ft232heeprom
        args.add("-s");
        args.add(nativeChip);
        if (!CapabilityRegistry.ENGINE_CH341EEPROM.equals(engineId)) {
            if (request.i2cAddressHex != null && !request.i2cAddressHex.isEmpty()) {
                args.add("--addr");
                args.add(request.i2cAddressHex);
            }
            if (CapabilityRegistry.ENGINE_FT232HEEPROM.equals(engineId)
                    && request.channel != null && !request.channel.isEmpty()) {
                args.add("--channel");
                args.add(request.channel.toUpperCase(Locale.US));
            }
            if (CapabilityRegistry.ENGINE_CH347EEPROM.equals(engineId) && request.programmerSpec != null) {
                String lower = request.programmerSpec.toLowerCase(Locale.US);
                if (lower.contains("ch347f")) {
                    args.add("--mode");
                    args.add("F");
                } else if (lower.contains("ch347t")) {
                    args.add("--mode");
                    args.add("T");
                }
            }
            args.add("--events");
        }
        appendOpArgs(args, request.operationType, file);
        return args;
    }

    private static void appendOpArgs(List<String> args, OperationType op, File file) {
        switch (op) {
            case PROBE:
                args.add("-p");
                break;
            case READ:
                args.add("-r");
                args.add(file.getAbsolutePath());
                break;
            case WRITE:
                args.add("-w");
                args.add(file.getAbsolutePath());
                break;
            case VERIFY:
                args.add("-V");
                args.add(file.getAbsolutePath());
                break;
            case ERASE:
                args.add("-e");
                break;
            default:
                break;
        }
    }

    @Override
    public OperationResult evaluate(OperationRequest request, int exitCode, String fullOutput,
                                    File outputFile, File backupFile, long durationMs) {
        if (CapabilityRegistry.ENGINE_CH341EEPROM.equals(engineId)) {
            return OperationCoordinator.evaluateCh341EepromResult(
                    request, exitCode, fullOutput, outputFile,
                    request != null ? request.expectedBytes : -1L, durationMs);
        }
        String sid = request != null ? request.sessionId : "";
        String out = fullOutput != null ? fullOutput : "";
        long mismatch = OperationCoordinator.parseFirstMismatchOffset(out);
        if (mismatch >= 0L) {
            return new OperationResult.Builder(sid, OperationResult.Status.MISMATCH_FOUND)
                    .exitCode(exitCode == 0 ? 1 : exitCode)
                    .firstMismatchOffset(mismatch)
                    .recoveryBackupFile(backupFile)
                    .errorCode("EEPROM_MISMATCH")
                    .durationMs(durationMs)
                    .build();
        }
        if (exitCode != 0) {
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(exitCode)
                    .recoveryBackupFile(backupFile)
                    .errorCode(exitCode == 3 ? "NAND_ECC_UNCORRECTABLE" : "EEPROM_TOOL_ERROR")
                    .durationMs(durationMs)
                    .build();
        }
        OperationType op = request != null ? request.operationType : OperationType.CUSTOM;
        OperationResult.Status status;
        if (op == OperationType.READ) status = OperationResult.Status.READ_COMPLETE;
        else if (op == OperationType.PROBE) status = OperationResult.Status.PROBE_OK;
        else status = OperationResult.Status.VERIFIED_OK; // ch347eeprom/ft232heeprom/memtool siempre releen y verifican tras -w/-e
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
        return false;
    }

    private static File resolveBinary(Context context, String engineId) {
        if (CapabilityRegistry.ENGINE_MEMTOOL.equals(engineId)) {
            File bin = new File(context.getApplicationInfo().nativeLibraryDir, "libmemtool.so");
            return bin.isFile() ? bin : null;
        }
        EepromTool tool = EepromTool.fromCommand(engineId);
        return tool != null ? AssetHelper.resolveEepromBinary(context, tool) : null;
    }

    private static String resolveNativeChipId(String engineId, OperationRequest request) {
        if (request.chipProfile != null) {
            ChipCatalog.EngineBinding binding = request.chipProfile.getEngine(engineId);
            if (binding != null && !binding.nativeId.isEmpty()) {
                return binding.nativeId;
            }
        }
        return request.chipName != null ? request.chipName.toLowerCase(Locale.US) : "";
    }

    private static String toMemtoolFamily(MemoryFamily family) {
        if (family == null) return "spi_eeprom";
        switch (family) {
            case MICROWIRE_EEPROM: return "microwire";
            case DATAFLASH: return "dataflash";
            case SPI_NAND: return "spi_nand";
            case SPI_EEPROM:
            default: return "spi_eeprom";
        }
    }

    private static String toMemtoolTransport(String spec) {
        if (spec == null) return "ch341a";
        String lower = spec.toLowerCase(Locale.US);
        if (lower.startsWith("sim:")) return spec;
        if (lower.contains("ch347f")) return "ch347f";
        if (lower.contains("ch347t")) return "ch347t";
        if (lower.contains("ch347")) return "ch347";
        if (lower.contains("ft232") || lower.contains("ft2232") || lower.contains("ft4232") || lower.contains("ftdi")) {
            return "ftdi";
        }
        return "ch341a";
    }
}
