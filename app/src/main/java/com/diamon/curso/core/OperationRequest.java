package com.diamon.curso.core;

import com.diamon.curso.core.catalog.ChipCatalog;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Solicitud inmutable y congelada de una operación de lectura, comparación,
 * escritura, borrado o identificación.
 *
 * <p>Tanto la pantalla principal como la terminal construyen un
 * {@code OperationRequest} antes de pedir confirmación y reservar el transporte
 * USB/serie, evitando reutilizar argumentos o canales de una familia anterior.</p>
 */
public final class OperationRequest {

    public final String sessionId;
    public final String deviceInstanceKey;
    public final long deviceSessionGeneration;
    public final DeviceFunction function;
    public final MemoryFamily family;
    public final String engineId;
    public final String programmerSpec;
    public final String channel;
    public final ChipCatalog.ChipProfile chipProfile;
    public final String chipName;
    public final OperationType operationType;
    public final File targetFile;
    public final File frozenInputFile;
    public final String inputSha256;
    public final long expectedBytes;
    public final boolean verifyAfterWrite;
    public final boolean requirePreBackup;
    public final boolean dualReadBackup;
    public final boolean rawOob;
    public final String regionName;
    public final String i2cAddressHex;
    public final List<String> customArgs;
    public final File workingDir;
    public final long createdAtMs;

    private OperationRequest(Builder b) {
        this.sessionId = b.sessionId;
        this.deviceInstanceKey = b.deviceInstanceKey;
        this.deviceSessionGeneration = b.deviceSessionGeneration;
        this.function = b.function;
        this.family = b.family;
        this.engineId = b.engineId;
        this.programmerSpec = b.programmerSpec;
        this.channel = b.channel;
        this.chipProfile = b.chipProfile;
        this.chipName = b.chipName;
        this.operationType = b.operationType;
        this.targetFile = b.targetFile;
        this.frozenInputFile = b.frozenInputFile;
        this.inputSha256 = b.inputSha256;
        this.expectedBytes = b.expectedBytes;
        this.verifyAfterWrite = b.verifyAfterWrite;
        this.requirePreBackup = b.requirePreBackup;
        this.dualReadBackup = b.dualReadBackup;
        this.rawOob = b.rawOob;
        this.regionName = b.regionName;
        this.i2cAddressHex = b.i2cAddressHex;
        this.customArgs = Collections.unmodifiableList(new ArrayList<>(b.customArgs));
        this.workingDir = b.workingDir;
        this.createdAtMs = b.createdAtMs;
    }

    public OperationRequest withFrozenInput(File frozenFile, String sha256) {
        return toBuilder()
                .frozenInputFile(frozenFile)
                .inputSha256(sha256)
                .build();
    }

    public Builder toBuilder() {
        return new Builder(engineId, operationType)
                .sessionId(sessionId)
                .deviceInstance(deviceInstanceKey, deviceSessionGeneration)
                .function(function)
                .family(family)
                .programmerSpec(programmerSpec)
                .channel(channel)
                .chipProfile(chipProfile)
                .chipName(chipName)
                .targetFile(targetFile)
                .frozenInputFile(frozenInputFile)
                .inputSha256(inputSha256)
                .expectedBytes(expectedBytes)
                .verifyAfterWrite(verifyAfterWrite)
                .requirePreBackup(requirePreBackup)
                .dualReadBackup(dualReadBackup)
                .rawOob(rawOob)
                .regionName(regionName)
                .i2cAddressHex(i2cAddressHex)
                .customArgs(customArgs)
                .workingDir(workingDir);
    }

    public static final class Builder {
        private String sessionId = UUID.randomUUID().toString();
        private String deviceInstanceKey = "";
        private long deviceSessionGeneration = 0L;
        private DeviceFunction function = DeviceFunction.EXTERNAL_MEMORY;
        private MemoryFamily family = MemoryFamily.SPI_NOR;
        private final String engineId;
        private String programmerSpec = "";
        private String channel = "";
        private ChipCatalog.ChipProfile chipProfile;
        private String chipName = "";
        private final OperationType operationType;
        private File targetFile;
        private File frozenInputFile;
        private String inputSha256 = "";
        private long expectedBytes = -1L;
        private boolean verifyAfterWrite = true;
        private boolean requirePreBackup = false;
        private boolean dualReadBackup = false;
        private boolean rawOob = false;
        private String regionName = "";
        private String i2cAddressHex = "";
        private final List<String> customArgs = new ArrayList<>();
        private File workingDir;
        private final long createdAtMs = System.currentTimeMillis();

        public Builder(String engineId, OperationType operationType) {
            this.engineId = engineId != null ? engineId : CapabilityRegistry.ENGINE_FLASHROM;
            this.operationType = operationType != null ? operationType : OperationType.PROBE;
        }

        public Builder sessionId(String id) {
            if (id != null && !id.trim().isEmpty()) this.sessionId = id.trim();
            return this;
        }

        public Builder deviceInstance(String instanceKey, long generation) {
            this.deviceInstanceKey = instanceKey != null ? instanceKey : "";
            this.deviceSessionGeneration = generation;
            return this;
        }

        public Builder function(DeviceFunction function) {
            if (function != null) this.function = function;
            return this;
        }

        public Builder family(MemoryFamily family) {
            if (family != null) this.family = family;
            return this;
        }

        public Builder programmerSpec(String spec) {
            this.programmerSpec = spec != null ? spec.trim() : "";
            return this;
        }

        public Builder channel(String channel) {
            this.channel = channel != null ? channel.trim() : "";
            return this;
        }

        public Builder chipProfile(ChipCatalog.ChipProfile profile) {
            this.chipProfile = profile;
            if (profile != null) {
                if (this.chipName.isEmpty()) this.chipName = profile.model;
                if (this.expectedBytes <= 0) this.expectedBytes = profile.capacityBytes;
            }
            return this;
        }

        public Builder chipName(String chipName) {
            this.chipName = chipName != null ? chipName.trim() : "";
            return this;
        }

        public Builder targetFile(File file) {
            this.targetFile = file;
            return this;
        }

        public Builder frozenInputFile(File file) {
            this.frozenInputFile = file;
            return this;
        }

        public Builder inputSha256(String sha256) {
            this.inputSha256 = sha256 != null ? sha256 : "";
            return this;
        }

        public Builder expectedBytes(long bytes) {
            this.expectedBytes = bytes;
            return this;
        }

        public Builder verifyAfterWrite(boolean verify) {
            this.verifyAfterWrite = verify;
            return this;
        }

        public Builder requirePreBackup(boolean require) {
            this.requirePreBackup = require;
            return this;
        }

        public Builder dualReadBackup(boolean dual) {
            this.dualReadBackup = dual;
            return this;
        }

        public Builder rawOob(boolean rawOob) {
            this.rawOob = rawOob;
            return this;
        }

        public Builder regionName(String region) {
            this.regionName = region != null ? region.trim() : "";
            return this;
        }

        public Builder i2cAddressHex(String addr) {
            this.i2cAddressHex = addr != null ? addr.trim() : "";
            return this;
        }

        public Builder customArgs(List<String> args) {
            this.customArgs.clear();
            if (args != null) this.customArgs.addAll(args);
            return this;
        }

        public Builder workingDir(File dir) {
            this.workingDir = dir;
            return this;
        }

        public OperationRequest build() {
            return new OperationRequest(this);
        }
    }
}
