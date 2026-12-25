package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationResult;
import com.diamon.curso.core.OperationType;

import android.content.Context;

import com.diamon.curso.utils.AssetHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adaptador de {@link ProgrammerBackend} para Espressif ESP8266 / ESP32 / S2 /
 * C3 / S3 / C6 mediante {@code libespflasher_bin.so} (basado en
 * {@code espressif/esp-serial-flasher} 2.2.0).
 *
 * <p>Valida alineación a 4 KiB, solapamientos y límites de capacidad antes de
 * modificar la placa, y nunca expone operaciones de grabación de eFuses.</p>
 */
public final class EspFlasherBackend implements ProgrammerBackend {

    public static final long SECTOR_ALIGNMENT = 4096L;

    public static final class FlashSegment {
        public final long offset;
        public final File file;
        public final long sizeBytes;

        public FlashSegment(long offset, File file, long sizeBytes) {
            this.offset = offset;
            this.file = file;
            this.sizeBytes = sizeBytes;
        }
    }

    private static final Set<OperationType> SUPPORTED = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ,
            OperationType.WRITE, OperationType.CUSTOM)));

    private static final Pattern CHIP_LINE = Pattern.compile("^CHIP=(.+)$", Pattern.MULTILINE);
    private static final Pattern FLASH_SIZE_LINE = Pattern.compile("^FLASH_SIZE=(\\d+)$", Pattern.MULTILINE);

    @Override
    public String getEngineId() {
        return CapabilityRegistry.ENGINE_ESPFLASHER;
    }

    @Override
    public Set<OperationType> getSupportedOperations() {
        return SUPPORTED;
    }

    /**
     * Valida un mapa de segmentos antes de grabar una placa Espressif:
     * alineación a 4 KiB, archivos no vacíos, ausencia de solapamientos y
     * límites de capacidad de 64 bits. Devuelve {@code null} si es válido.
     */
    public static String validateSegmentMap(List<FlashSegment> segments, long flashCapacityBytes) {
        if (segments == null || segments.isEmpty()) {
            return "At least one firmware segment is required";
        }
        List<FlashSegment> sorted = new ArrayList<>(segments);
        Collections.sort(sorted, new Comparator<FlashSegment>() {
            @Override
            public int compare(FlashSegment a, FlashSegment b) {
                return Long.compare(a.offset, b.offset);
            }
        });
        for (int i = 0; i < sorted.size(); i++) {
            FlashSegment seg = sorted.get(i);
            if (seg.offset < 0L) {
                return "Negative flash offset is invalid";
            }
            if ((seg.offset % SECTOR_ALIGNMENT) != 0L) {
                return String.format(Locale.US,
                        "Segment offset 0x%X is not aligned to 4 KiB (0x1000)", seg.offset);
            }
            if (seg.sizeBytes <= 0L) {
                return "Segment image is empty";
            }
            long end = seg.offset + seg.sizeBytes;
            if (end < seg.offset) {
                return "Segment range integer overflow";
            }
            if (flashCapacityBytes > 0L && end > flashCapacityBytes) {
                return String.format(Locale.US,
                        "Segment 0x%X..0x%X exceeds detected flash size (%d bytes)",
                        seg.offset, end, flashCapacityBytes);
            }
            if (i > 0) {
                FlashSegment prev = sorted.get(i - 1);
                long prevEnd = prev.offset + prev.sizeBytes;
                if (seg.offset < prevEnd) {
                    return String.format(Locale.US,
                            "Segments overlap: [0x%X..0x%X) and [0x%X..0x%X)",
                            prev.offset, prevEnd, seg.offset, end);
                }
            }
        }
        return null;
    }

    @Override
    public String validate(OperationRequest request) {
        if (request == null || !SUPPORTED.contains(request.operationType)) return "Unsupported ESP operation";
        if (request.operationType == OperationType.WRITE) {
            File file = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;
            if (file == null || !file.isFile()) return "Firmware image file missing";
            long offset = parseOffset(request);
            List<FlashSegment> segs = Collections.singletonList(new FlashSegment(offset, file, file.length()));
            return validateSegmentMap(segs, request.expectedBytes);
        }
        if (request.operationType == OperationType.READ && request.targetFile == null) {
            return "Output dump file is required";
        }
        return null;
    }

    @Override
    public PreparedInvocation prepare(Context context, OperationRequest request, String serialPort) {
        String err = validate(request);
        if (err != null) {
            throw new IllegalArgumentException(err);
        }
        File binary = AssetHelper.resolveNativeBinary(context, "libespflasher_bin.so");
        if (binary == null || !binary.isFile()) {
            throw new IllegalArgumentException("ESP Serial Flasher binary (libespflasher_bin.so) missing");
        }
        List<String> args = buildArgs(request, serialPort, 115200);
        String equivalent = FlashromBackend.formatCommand("espflasher", args);
        return new PreparedInvocation(binary, args.toArray(new String[0]), false, serialPort != null, equivalent);
    }

    public static List<String> buildArgs(OperationRequest request, String serialPortPath, int baud) {
        List<String> args = new ArrayList<>();
        if (request.operationType == OperationType.CUSTOM && !request.customArgs.isEmpty()) {
            return serialPortPath == null ? new ArrayList<>(request.customArgs)
                    : SerialOptions.withPort(request.customArgs, "--port", serialPortPath);
        }
        args.add("--port");
        args.add(serialPortPath != null ? serialPortPath : "");
        args.add("--baud");
        args.add(String.valueOf(baud > 0 ? baud : 115200));

        if (request.operationType == OperationType.PROBE) {
            args.add("--identify");
        } else if (request.operationType == OperationType.WRITE) {
            File file = request.frozenInputFile != null ? request.frozenInputFile : request.targetFile;
            long offset = parseOffset(request);
            args.add("--write");
            args.add(String.format(Locale.US, "0x%x:%s", offset, file.getAbsolutePath()));
            if (!request.verifyAfterWrite) {
                args.add("--no-verify");
            }
            args.add("--events");
        } else if (request.operationType == OperationType.READ) {
            long offset = parseOffset(request);
            long size = request.expectedBytes > 0L ? request.expectedBytes : 65536L;
            args.add("--read");
            args.add(String.format(Locale.US, "0x%x", offset));
            args.add(String.valueOf(size));
            args.add(request.targetFile.getAbsolutePath());
            args.add("--events");
        }
        return args;
    }

    public static String parseIdentifiedChip(String output) {
        if (output == null) return null;
        Matcher m = CHIP_LINE.matcher(output);
        return m.find() ? m.group(1).trim() : null;
    }

    public static long parseDetectedFlashSize(String output) {
        if (output == null) return -1L;
        Matcher m = FLASH_SIZE_LINE.matcher(output);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return -1L;
    }

    @Override
    public OperationResult evaluate(OperationRequest request, int exitCode, String fullOutput,
                                    File outputFile, File backupFile, long durationMs) {
        String sid = request != null ? request.sessionId : "";
        String out = fullOutput != null ? fullOutput : "";
        String chip = parseIdentifiedChip(out);
        long flashSize = parseDetectedFlashSize(out);

        if (exitCode != 0) {
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(exitCode)
                    .recoveryBackupFile(backupFile)
                    .errorCode("ESP_FLASHER_ERROR")
                    .message(chip != null ? "ESP target " + chip + " operation failed" : "ESP Serial Flasher failed")
                    .durationMs(durationMs)
                    .build();
        }
        OperationType op = request != null ? request.operationType : OperationType.PROBE;
        OperationResult.Status st;
        if (op == OperationType.READ) st = OperationResult.Status.READ_COMPLETE;
        else if (op == OperationType.WRITE) st = out.contains("verified=md5") ? OperationResult.Status.VERIFIED_OK : OperationResult.Status.WRITE_UNVERIFIED;
        else st = OperationResult.Status.PROBE_OK;

        return new OperationResult.Builder(sid, st)
                .exitCode(0)
                .outputFile(outputFile)
                .recoveryBackupFile(backupFile)
                .expectedBytes(flashSize)
                .actualBytes(outputFile != null && outputFile.isFile() ? outputFile.length() : flashSize)
                .message(chip != null ? chip + (flashSize > 0 ? " (" + (flashSize / 1024) + " KiB)" : "") : "")
                .durationMs(durationMs)
                .build();
    }

    @Override
    public boolean requiresPro(OperationRequest request, List<String> args) {
        return false;
    }

    private static long parseOffset(OperationRequest request) {
        String raw = request.regionName;
        if ((raw == null || raw.isEmpty()) && request.chipProfile != null && request.chipProfile.esp != null) {
            raw = request.chipProfile.esp.defaultOffsetHex;
        }
        if (raw == null || raw.trim().isEmpty()) return 0L;
        String trimmed = raw.trim();
        try {
            if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
                return Long.parseLong(trimmed.substring(2), 16);
            }
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
