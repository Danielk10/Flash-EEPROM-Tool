package com.diamon.curso.core;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Resultado estructurado de una operación nativa o serie.
 * Distingue explícitamente lectura completa, escritura pendiente de verificar,
 * verificación correcta, primera diferencia, interrupción por desconexión,
 * cancelación, ambigüedad de chip y estado desconocido.
 */
public final class OperationResult {

    public enum Status {
        READ_COMPLETE,
        WRITE_UNVERIFIED,
        VERIFIED_OK,
        PROBE_OK,
        MISMATCH_FOUND,
        AMBIGUOUS_CHIP,
        INTERRUPTED_DISCONNECTED,
        CANCELLED,
        FAILED,
        UNKNOWN_STATE
    }

    public final String sessionId;
    public final Status status;
    public final String phase;
    public final int exitCode;
    public final long expectedBytes;
    public final long actualBytes;
    public final long firstMismatchOffset;
    public final File outputFile;
    public final File recoveryBackupFile;
    public final String outputSha256;
    public final String errorCode;
    public final String message;
    public final String equivalentCommand;
    public final List<String> suggestedChips;
    public final long durationMs;

    private OperationResult(Builder b) {
        this.sessionId = b.sessionId;
        this.status = b.status;
        this.phase = b.phase;
        this.exitCode = b.exitCode;
        this.expectedBytes = b.expectedBytes;
        this.actualBytes = b.actualBytes;
        this.firstMismatchOffset = b.firstMismatchOffset;
        this.outputFile = b.outputFile;
        this.recoveryBackupFile = b.recoveryBackupFile;
        this.outputSha256 = b.outputSha256;
        this.errorCode = b.errorCode;
        this.message = b.message;
        this.equivalentCommand = b.equivalentCommand;
        this.suggestedChips = Collections.unmodifiableList(new ArrayList<>(b.suggestedChips));
        this.durationMs = b.durationMs;
    }

    public boolean isSuccess() {
        return status == Status.READ_COMPLETE
                || status == Status.VERIFIED_OK
                || status == Status.WRITE_UNVERIFIED
                || status == Status.PROBE_OK;
    }

    public static final class Builder {
        private final String sessionId;
        private final Status status;
        private String phase = "done";
        private int exitCode = 0;
        private long expectedBytes = -1L;
        private long actualBytes = -1L;
        private long firstMismatchOffset = -1L;
        private File outputFile;
        private File recoveryBackupFile;
        private String outputSha256 = "";
        private String errorCode = "";
        private String message = "";
        private String equivalentCommand = "";
        private final List<String> suggestedChips = new ArrayList<>();
        private long durationMs = 0L;

        public Builder(String sessionId, Status status) {
            this.sessionId = sessionId != null ? sessionId : "";
            this.status = status != null ? status : Status.UNKNOWN_STATE;
        }

        public Builder phase(String phase) { this.phase = phase != null ? phase : ""; return this; }
        public Builder exitCode(int code) { this.exitCode = code; return this; }
        public Builder expectedBytes(long bytes) { this.expectedBytes = bytes; return this; }
        public Builder actualBytes(long bytes) { this.actualBytes = bytes; return this; }
        public Builder firstMismatchOffset(long offset) { this.firstMismatchOffset = offset; return this; }
        public Builder outputFile(File file) { this.outputFile = file; return this; }
        public Builder recoveryBackupFile(File file) { this.recoveryBackupFile = file; return this; }
        public Builder outputSha256(String sha) { this.outputSha256 = sha != null ? sha : ""; return this; }
        public Builder errorCode(String code) { this.errorCode = code != null ? code : ""; return this; }
        public Builder message(String msg) { this.message = msg != null ? msg : ""; return this; }
        public Builder equivalentCommand(String cmd) { this.equivalentCommand = cmd != null ? cmd : ""; return this; }
        public Builder suggestedChips(List<String> chips) {
            this.suggestedChips.clear();
            if (chips != null) this.suggestedChips.addAll(chips);
            return this;
        }
        public Builder durationMs(long ms) { this.durationMs = Math.max(0L, ms); return this; }

        public OperationResult build() {
            return new OperationResult(this);
        }
    }
}
