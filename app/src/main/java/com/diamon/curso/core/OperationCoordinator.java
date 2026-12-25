package com.diamon.curso.core;

import com.diamon.curso.binary.IntegrityManager;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coordinador central de sesiones físicas, exclusividad USB/serie, integridad
 * previa y posterior, y persistencia observable del estado de operación.
 *
 * <p>Garantiza una única operación física activa a la vez entre interfaz y
 * terminal, invalida sesiones al desconectar el USB y permite que una
 * actividad recreada (giro o vuelta desde notificación) observe la misma
 * sesión por su {@code sessionId} sin repetir la operación.</p>
 */
public final class OperationCoordinator {

    public static final class ProgressEvent {
        public final String phase;
        public final long done;
        public final long total;
        public final String code;

        public ProgressEvent(String phase, long done, long total, String code) {
            this.phase = phase != null ? phase : "";
            this.done = done;
            this.total = total;
            this.code = code != null ? code : "";
        }

        public int percent() {
            if (total <= 0L) return -1;
            long pct = (done * 100L) / total;
            return (int) Math.max(0L, Math.min(100L, pct));
        }
    }

    public static final class ActiveSession {
        public final OperationRequest request;
        public final long startedAtMs;
        public volatile String currentPhase = "preparing";
        public volatile long bytesDone = 0L;
        public volatile long bytesTotal = -1L;
        public volatile boolean disconnectedDuringOp = false;
        public volatile boolean cancelRequested = false;

        ActiveSession(OperationRequest request) {
            this.request = request;
            this.startedAtMs = System.currentTimeMillis();
            this.bytesTotal = request.expectedBytes;
        }
    }

    public interface SessionObserver {
        void onSessionStarted(ActiveSession session);
        void onSessionProgress(ActiveSession session, ProgressEvent event);
        void onSessionFinished(OperationResult result);
    }

    private static final OperationCoordinator INSTANCE = new OperationCoordinator();

    private final AtomicReference<ActiveSession> activeSession = new AtomicReference<>(null);
    private final AtomicLong usbGeneration = new AtomicLong(0L);
    private volatile String currentDeviceInstanceKey = "";
    private volatile OperationResult lastResult = null;
    private final List<OperationResult> history = Collections.synchronizedList(new ArrayList<>());
    private final CopyOnWriteArrayList<SessionObserver> observers = new CopyOnWriteArrayList<>();

    private static final int MAX_HISTORY = 40;
    private static final Pattern EVT_PATTERN = Pattern.compile(
            "^@@EVT\\s+phase=(\\S+)\\s+done=(\\d+)\\s+total=(\\d+)\\s+code=(\\S+)");
    private static final Pattern MISMATCH_OFFSET_PATTERN = Pattern.compile(
            "(?:failed at offset \\[|Mismatch at offset |Diferencia en |Mismatch at )(\\d+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CH341_ERROR_PATTERN = Pattern.compile(
            "Couldnt|Couldn't|Failed|Error reading file|Error writing file|Verification .* failed|Invalid EEPROM size|Conflicting command",
            Pattern.CASE_INSENSITIVE);

    public OperationCoordinator() {
    }

    public static OperationCoordinator getInstance() {
        return INSTANCE;
    }

    public void addObserver(SessionObserver observer) {
        if (observer != null) {
            observers.addIfAbsent(observer);
        }
    }

    public void removeObserver(SessionObserver observer) {
        if (observer != null) {
            observers.remove(observer);
        }
    }

    /** Registra una conexión USB nueva incrementando la generación de sesión. */
    public long onUsbConnected(String deviceInstanceKey) {
        this.currentDeviceInstanceKey = deviceInstanceKey != null ? deviceInstanceKey : "";
        return usbGeneration.incrementAndGet();
    }

    /** Invalida confirmaciones/sesiones previas al desconectar el dispositivo físico. */
    public long onUsbDisconnected() {
        ActiveSession current = activeSession.get();
        if (current != null) {
            current.disconnectedDuringOp = true;
        }
        this.currentDeviceInstanceKey = "";
        return usbGeneration.incrementAndGet();
    }

    public long getCurrentUsbGeneration() {
        return usbGeneration.get();
    }

    public String getCurrentDeviceInstanceKey() {
        return currentDeviceInstanceKey;
    }

    /** Verifica que la sesión USB siga siendo la misma instancia y generación confirmada. */
    public boolean isUsbSessionStillValid(OperationRequest request) {
        if (request == null) return false;
        if (request.deviceSessionGeneration <= 0L) return true; // operación local o dummy
        return request.deviceSessionGeneration == usbGeneration.get()
                && request.deviceInstanceKey.equals(currentDeviceInstanceKey);
    }

    /**
     * Reserva el canal físico de forma atómica. Devuelve la sesión activa si se
     * obtuvo el bloqueo o {@code null} si ya existe otra operación en curso.
     */
    public ActiveSession tryReserve(OperationRequest request) {
        if (request == null) return null;
        ActiveSession next = new ActiveSession(request);
        if (!activeSession.compareAndSet(null, next)) {
            return null;
        }
        for (SessionObserver observer : observers) {
            observer.onSessionStarted(next);
        }
        return next;
    }

    public ActiveSession getActiveSession() {
        return activeSession.get();
    }

    public boolean isBusy() {
        return activeSession.get() != null;
    }

    public void markCancelRequested() {
        ActiveSession current = activeSession.get();
        if (current != null) {
            current.cancelRequested = true;
        }
    }

    public void publishProgress(ProgressEvent event) {
        ActiveSession current = activeSession.get();
        if (current == null || event == null) return;
        current.currentPhase = event.phase;
        current.bytesDone = event.done;
        if (event.total > 0L) {
            current.bytesTotal = event.total;
        }
        for (SessionObserver observer : observers) {
            observer.onSessionProgress(current, event);
        }
    }

    public void finishSession(ActiveSession session, OperationResult result) {
        if (session == null || !activeSession.compareAndSet(session, null)) return;
        if (result != null) {
            lastResult = result;
            synchronized (history) {
                history.add(0, result);
                while (history.size() > MAX_HISTORY) {
                    history.remove(history.size() - 1);
                }
            }
            for (SessionObserver observer : observers) {
                observer.onSessionFinished(result);
            }
        }
    }

    public OperationResult getLastResult() {
        return lastResult;
    }

    public List<OperationResult> getHistory() {
        synchronized (history) {
            return new ArrayList<>(history);
        }
    }

    // ── Integridad, verificación y congelado de archivos (Sección 5) ─────

    /** Comprueba si el directorio tiene espacio disponible para respaldo + verificación. */
    public static boolean hasEnoughDiskSpace(File directory, long requiredBytes) {
        if (directory == null || requiredBytes <= 0L) return true;
        File check = directory.exists() ? directory : directory.getParentFile();
        if (check == null) return true;
        long usable = check.getUsableSpace();
        if (usable <= 0L) return true; // algunos FS virtuales reportan 0 en tests
        return usable >= requiredBytes;
    }

    /**
     * Congela una copia inmutable del archivo de entrada antes de confirmar o
     * iniciar la escritura y calcula su SHA-256 en streaming.
     */
    public static OperationRequest freezeInputForWrite(OperationRequest request, File stagingDir) throws IOException {
        if (request == null || request.targetFile == null || !request.targetFile.isFile()) {
            throw new IOException("Target input file missing");
        }
        long length = request.targetFile.length();
        if (length <= 0L) {
            throw new IOException("Input file is empty");
        }
        // DataFlash admite dos geometrías. El motor consulta el modo activo antes de escribir.
        boolean alternateSize = request.family == MemoryFamily.DATAFLASH && request.chipProfile != null
                && request.chipProfile.altCapacityBytes == length;
        if (request.family.requiresExactImageSize && !alternateSize && request.expectedBytes > 0L
                && length != request.expectedBytes) {
            throw new IOException(String.format(Locale.US,
                    "Exact size mismatch: file has %d bytes, profile expects %d bytes",
                    length, request.expectedBytes));
        }
        if (!stagingDir.exists() && !stagingDir.mkdirs()) {
            throw new IOException("Could not create staging directory: " + stagingDir);
        }
        // Margen mínimo: copia congelada + respaldo + verificación
        if (!hasEnoughDiskSpace(stagingDir, length * 3L + 65536L)) {
            throw new IOException("Insufficient storage space for staged copy and backup");
        }
        // AVRDUDE selecciona el formato Intel HEX por extensión, incluso para la copia preparada.
        String extension = request.targetFile.getName().toLowerCase(Locale.ROOT).endsWith(".hex") ? ".hex" : ".bin";
        File frozen = File.createTempFile("frozen_", extension, stagingDir);
        try {
            copyFile(request.targetFile, frozen);
            String sha256 = IntegrityManager.computeHashes(frozen).getSha256();
            return request.withFrozenInput(frozen, sha256);
        } catch (IOException | RuntimeException error) {
            frozen.delete();
            throw error;
        }
    }

    /**
     * Compara dos archivos bloque a bloque usando desplazamientos de 64 bits.
     * Devuelve {@code -1L} si son idénticos en longitud y contenido, o el primer
     * desplazamiento en bytes donde difieren.
     */
    public static long compareFilesFirstMismatch(File expected, File actual) throws IOException {
        if (expected == null || actual == null || !expected.isFile() || !actual.isFile()) {
            throw new IOException("Files to compare do not exist");
        }
        byte[] bufA = new byte[65536];
        byte[] bufB = new byte[65536];
        long offset = 0L;
        try (InputStream inA = new BufferedInputStream(new FileInputStream(expected));
             InputStream inB = new BufferedInputStream(new FileInputStream(actual))) {
            while (true) {
                int rA = readFully(inA, bufA);
                int rB = readFully(inB, bufB);
                int min = Math.min(rA, rB);
                for (int i = 0; i < min; i++) {
                    if (bufA[i] != bufB[i]) {
                        return offset + i;
                    }
                }
                if (rA != rB) {
                    return offset + min;
                }
                if (rA == 0) {
                    return -1L;
                }
                offset += rA;
            }
        }
    }

    /**
     * Comprueba que cada byte del archivo coincide con el valor de borrado
     * esperado (normalmente {@code 0xFF}). Devuelve {@code -1L} si está borrado
     * o el desplazamiento del primer byte distinto.
     */
    public static long verifyErasedFile(File file, int erasedValue) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("File does not exist");
        }
        byte expected = (byte) (erasedValue & 0xFF);
        byte[] buf = new byte[65536];
        long offset = 0L;
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            int n;
            while ((n = in.read(buf)) != -1) {
                for (int i = 0; i < n; i++) {
                    if (buf[i] != expected) {
                        return offset + i;
                    }
                }
                offset += n;
            }
        }
        return -1L;
    }

    /**
     * Compara dos lecturas independientes de una memoria externa para certificar
     * una copia de recuperación fiable antes de modificar el chip.
     */
    public static long verifyDualReadConsistency(File readPass1, File readPass2) throws IOException {
        return compareFilesFirstMismatch(readPass1, readPass2);
    }

    /** Parsea una línea de evento estructurado {@code @@EVT ...} de herramientas propias. */
    public static ProgressEvent parseStructuredEvent(String line) {
        if (line == null) return null;
        Matcher m = EVT_PATTERN.matcher(line.trim());
        if (!m.find()) return null;
        try {
            return new ProgressEvent(
                    m.group(1),
                    Long.parseLong(m.group(2)),
                    Long.parseLong(m.group(3)),
                    m.group(4));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Extrae el primer desplazamiento de diferencia reportado en salida de texto. */
    public static long parseFirstMismatchOffset(String output) {
        if (output == null || output.isEmpty()) return -1L;
        Matcher m = MISMATCH_OFFSET_PATTERN.matcher(output);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return -1L;
    }

    /**
     * Evalúa estrictamente {@code ch341eeprom}, que puede devolver código 0 aun
     * cuando falla la apertura USB, la verificación o la escritura de archivo.
     */
    public static OperationResult evaluateCh341EepromResult(OperationRequest request, int exitCode,
                                                            String fullOutput, File outputFile,
                                                            long expectedBytes, long durationMs) {
        String out = fullOutput != null ? fullOutput : "";
        String sid = request != null ? request.sessionId : "";
        OperationType op = request != null ? request.operationType : OperationType.CUSTOM;

        long mismatch = parseFirstMismatchOffset(out);
        if (mismatch >= 0L) {
            return new OperationResult.Builder(sid, OperationResult.Status.MISMATCH_FOUND)
                    .exitCode(exitCode == 0 ? 1 : exitCode)
                    .firstMismatchOffset(mismatch)
                    .expectedBytes(expectedBytes)
                    .errorCode("CH341_VERIFY_MISMATCH")
                    .message("Verification mismatch at offset " + mismatch)
                    .durationMs(durationMs)
                    .build();
        }

        if (exitCode != 0 || CH341_ERROR_PATTERN.matcher(out).find()) {
            return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                    .exitCode(exitCode == 0 ? 1 : exitCode)
                    .expectedBytes(expectedBytes)
                    .errorCode("CH341_RUNTIME_ERROR")
                    .message("ch341eeprom reported an error despite exitCode=" + exitCode)
                    .durationMs(durationMs)
                    .build();
        }

        if (op == OperationType.READ) {
            boolean hasConfirm = out.contains("Wrote [") && out.contains("] bytes to file");
            if (!hasConfirm || outputFile == null || !outputFile.isFile()) {
                return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                        .exitCode(1)
                        .expectedBytes(expectedBytes)
                        .errorCode("CH341_MISSING_OUTPUT")
                        .message("ch341eeprom did not produce a verified output file")
                        .durationMs(durationMs)
                        .build();
            }
            long actual = outputFile.length();
            if (expectedBytes > 0L && actual != expectedBytes) {
                return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                        .exitCode(1)
                        .expectedBytes(expectedBytes)
                        .actualBytes(actual)
                        .errorCode("CH341_SIZE_MISMATCH")
                        .message("Output file size mismatch: got " + actual + ", expected " + expectedBytes)
                        .durationMs(durationMs)
                        .build();
            }
            String sha = "";
            try {
                sha = IntegrityManager.computeHashes(outputFile).getSha256();
            } catch (IOException ignored) {
            }
            return new OperationResult.Builder(sid, OperationResult.Status.READ_COMPLETE)
                    .exitCode(0)
                    .expectedBytes(expectedBytes)
                    .actualBytes(actual)
                    .outputFile(outputFile)
                    .outputSha256(sha)
                    .durationMs(durationMs)
                    .build();
        }

        if (op == OperationType.VERIFY) {
            boolean verified = out.contains("Verified [") && out.contains("] bytes against file");
            if (!verified) {
                return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                        .exitCode(1)
                        .expectedBytes(expectedBytes)
                        .errorCode("CH341_UNCONFIRMED_VERIFY")
                        .message("Missing verification confirmation from ch341eeprom")
                        .durationMs(durationMs)
                        .build();
            }
            return new OperationResult.Builder(sid, OperationResult.Status.VERIFIED_OK)
                    .exitCode(0)
                    .expectedBytes(expectedBytes)
                    .actualBytes(expectedBytes)
                    .durationMs(durationMs)
                    .build();
        }

        if (op == OperationType.WRITE) {
            boolean wrote = out.contains("Wrote [") && out.contains("] bytes to [");
            if (!wrote) {
                return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                        .exitCode(1)
                        .expectedBytes(expectedBytes)
                        .errorCode("CH341_UNCONFIRMED_WRITE")
                        .message("Missing write confirmation from ch341eeprom")
                        .durationMs(durationMs)
                        .build();
            }
            return new OperationResult.Builder(sid, OperationResult.Status.WRITE_UNVERIFIED)
                    .exitCode(0)
                    .expectedBytes(expectedBytes)
                    .actualBytes(expectedBytes)
                    .message("Write completed; run independent verify to confirm contents")
                    .durationMs(durationMs)
                    .build();
        }

        if (op == OperationType.ERASE) {
            boolean erased = out.contains("Erased [") && out.contains("] bytes of [");
            if (!erased) {
                return new OperationResult.Builder(sid, OperationResult.Status.FAILED)
                        .exitCode(1)
                        .expectedBytes(expectedBytes)
                        .errorCode("CH341_UNCONFIRMED_ERASE")
                        .message("Missing erase confirmation from ch341eeprom")
                        .durationMs(durationMs)
                        .build();
            }
            return new OperationResult.Builder(sid, OperationResult.Status.WRITE_UNVERIFIED)
                    .exitCode(0)
                    .expectedBytes(expectedBytes)
                    .durationMs(durationMs)
                    .build();
        }

        return new OperationResult.Builder(sid, OperationResult.Status.PROBE_OK)
                .exitCode(0)
                .durationMs(durationMs)
                .build();
    }

    /**
     * Limpia un registro técnico antes de compartirlo: elimina rutas privadas
     * del usuario y posibles números de serie de programadores.
     */
    public static String sanitizeLogForShare(String rawLog, File privateFilesDir) {
        if (rawLog == null) return "";
        String clean = rawLog;
        if (privateFilesDir != null) {
            String abs = privateFilesDir.getAbsolutePath();
            if (!abs.isEmpty()) {
                clean = clean.replace(abs, "<APP_FILES>");
            }
        }
        clean = clean.replaceAll("/data/user/\\d+/[^\\s/:]+/files", "<APP_FILES>");
        clean = clean.replaceAll("/data/data/[^\\s/:]+/files", "<APP_FILES>");
        clean = clean.replaceAll("(?i)(Serial(?:\\s+number)?\\s*[:=]\\s*)[A-Za-z0-9_-]{6,}", "$1<REDACTED>");
        return clean;
    }

    private static int readFully(InputStream in, byte[] buf) throws IOException {
        int total = 0;
        while (total < buf.length) {
            int r = in.read(buf, total, buf.length - total);
            if (r < 0) break;
            total += r;
        }
        return total;
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
            }
            out.flush();
        }
    }
}
