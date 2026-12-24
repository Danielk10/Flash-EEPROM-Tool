package com.diamon.curso.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Perfil resuelto de un dispositivo USB, adaptador serie, placa destino,
 * programador universal o transporte local/simulado.
 *
 * <p>Un identificador VID/PID reconocido solo aporta una pista: el perfil
 * expone el rol del hardware, sus funciones posibles, canales válidos y
 * requisitos de firmware o confirmación.</p>
 */
public final class DeviceProfile {

    public enum Role {
        DEDICATED_PROGRAMMER,
        UNIVERSAL_PROGRAMMER,
        SERIAL_ADAPTER,
        TARGET_BOARD,
        BOOTLOADER,
        LOCAL_BUS,
        VIRTUAL_DUMMY
    }

    public enum Transport {
        USB_DIRECT,
        SERIAL_BRIDGE,
        LOCAL_BUS,
        VIRTUAL
    }

    public final String id;
    public final String displayName;
    public final int vendorId;
    public final int productId;
    public final Role role;
    public final Transport transport;
    public final String defaultFlashromProgrammer;
    public final String defaultEngineId;
    public final boolean requiresUserModeSelection;
    public final boolean requiresPostPermissionProbe;
    public final boolean isBootloaderMode;
    public final String firmwareAssistantHint;
    public final List<String> supportedChannels;
    public final List<DeviceFunction> supportedFunctions;
    public final List<MemoryFamily> supportedFamilies;

    private DeviceProfile(Builder b) {
        this.id = b.id;
        this.displayName = b.displayName;
        this.vendorId = b.vendorId;
        this.productId = b.productId;
        this.role = b.role;
        this.transport = b.transport;
        this.defaultFlashromProgrammer = b.defaultFlashromProgrammer;
        this.defaultEngineId = b.defaultEngineId;
        this.requiresUserModeSelection = b.requiresUserModeSelection;
        this.requiresPostPermissionProbe = b.requiresPostPermissionProbe;
        this.isBootloaderMode = b.isBootloaderMode;
        this.firmwareAssistantHint = b.firmwareAssistantHint;
        this.supportedChannels = Collections.unmodifiableList(new ArrayList<>(b.supportedChannels));
        this.supportedFunctions = Collections.unmodifiableList(new ArrayList<>(b.supportedFunctions));
        this.supportedFamilies = Collections.unmodifiableList(new ArrayList<>(b.supportedFamilies));
    }

    public String getVidPidHex() {
        if (vendorId < 0 || productId < 0) {
            return "";
        }
        return String.format(Locale.US, "%04x:%04x", vendorId, productId);
    }

    public boolean supportsFunction(DeviceFunction function) {
        return function != null && supportedFunctions.contains(function);
    }

    public boolean supportsFamily(MemoryFamily family) {
        return family != null && supportedFamilies.contains(family);
    }

    public boolean isChannelValid(String channel) {
        if (supportedChannels.isEmpty()) {
            return channel == null || channel.trim().isEmpty();
        }
        if (channel == null || channel.trim().isEmpty()) {
            return true;
        }
        String upper = channel.trim().toUpperCase(Locale.US);
        return supportedChannels.contains(upper);
    }

    public Set<DeviceFunction> functionSet() {
        EnumSet<DeviceFunction> set = EnumSet.noneOf(DeviceFunction.class);
        set.addAll(supportedFunctions);
        return set;
    }

    public static final class Builder {
        private final String id;
        private final String displayName;
        private int vendorId = -1;
        private int productId = -1;
        private Role role = Role.DEDICATED_PROGRAMMER;
        private Transport transport = Transport.USB_DIRECT;
        private String defaultFlashromProgrammer = "";
        private String defaultEngineId = "flashrom";
        private boolean requiresUserModeSelection = false;
        private boolean requiresPostPermissionProbe = false;
        private boolean isBootloaderMode = false;
        private String firmwareAssistantHint = "";
        private final List<String> supportedChannels = new ArrayList<>();
        private final List<DeviceFunction> supportedFunctions = new ArrayList<>();
        private final List<MemoryFamily> supportedFamilies = new ArrayList<>();

        public Builder(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public Builder vidPid(int vid, int pid) {
            this.vendorId = vid;
            this.productId = pid;
            return this;
        }

        public Builder role(Role role) {
            this.role = role;
            return this;
        }

        public Builder transport(Transport transport) {
            this.transport = transport;
            return this;
        }

        public Builder defaultFlashromProgrammer(String prog) {
            this.defaultFlashromProgrammer = prog != null ? prog : "";
            return this;
        }

        public Builder defaultEngineId(String engineId) {
            this.defaultEngineId = engineId != null ? engineId : "flashrom";
            return this;
        }

        public Builder requiresUserModeSelection(boolean value) {
            this.requiresUserModeSelection = value;
            return this;
        }

        public Builder requiresPostPermissionProbe(boolean value) {
            this.requiresPostPermissionProbe = value;
            return this;
        }

        public Builder bootloaderMode(boolean value, String hint) {
            this.isBootloaderMode = value;
            this.firmwareAssistantHint = hint != null ? hint : "";
            return this;
        }

        public Builder firmwareAssistantHint(String hint) {
            this.firmwareAssistantHint = hint != null ? hint : "";
            return this;
        }

        public Builder channels(String... channels) {
            supportedChannels.clear();
            if (channels != null) {
                for (String c : channels) {
                    if (c != null && !c.trim().isEmpty()) {
                        supportedChannels.add(c.trim().toUpperCase(Locale.US));
                    }
                }
            }
            return this;
        }

        public Builder functions(DeviceFunction... functions) {
            supportedFunctions.clear();
            if (functions != null) {
                Collections.addAll(supportedFunctions, functions);
            }
            return this;
        }

        public Builder families(MemoryFamily... families) {
            supportedFamilies.clear();
            if (families != null) {
                Collections.addAll(supportedFamilies, families);
            }
            return this;
        }

        public DeviceProfile build() {
            return new DeviceProfile(this);
        }
    }
}
