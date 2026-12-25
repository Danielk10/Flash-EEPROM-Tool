package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.DeviceProfile;
import com.diamon.curso.core.MemoryFamily;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.UsbController;
import com.diamon.curso.core.catalog.ChipCatalog;

import java.util.List;
import java.util.Locale;

/** Una sola decisión para los botones, el catálogo y el inicio de la operación. */
public final class ProgrammerRouter {
    private ProgrammerRouter() {}

    public static CapabilityRegistry.CapabilityEntry route(DeviceProfile device, MemoryFamily family) {
        if (device == null || device.isBootloaderMode || !device.supportsFamily(family)) return null;
        return CapabilityRegistry.findCapability(device.id, family);
    }

    public static boolean allows(DeviceProfile device, MemoryFamily family, OperationType operation,
                                 ChipCatalog.ChipProfile chip) {
        CapabilityRegistry.CapabilityEntry route = route(device, family);
        if (route == null || !route.supports(operation)) return false;
        // El motor ESP verifica durante la grabación. No tiene un comando de comparación aislado.
        if (family == MemoryFamily.ESP_FIRMWARE && operation == OperationType.VERIFY) return false;
        if (family == MemoryFamily.MINIPRO_UNIVERSAL || chip == null) return true;
        if (chip.family != family) return false;
        ChipCatalog.EngineBinding binding = chip.getEngine(route.engineId);
        if (binding == null) return false;
        return operation == OperationType.PROBE ||
                binding.enabledOperations.contains(operation.name().toLowerCase(Locale.ROOT));
    }

    public static boolean matchesEngine(DeviceProfile device, String engine) {
        if (device == null || device.isBootloaderMode) return false;
        for (CapabilityRegistry.CapabilityEntry entry : CapabilityRegistry.getCapabilities(device.id)) {
            if (entry.engineId.equals(engine)) return true;
        }
        return false;
    }

    /** El modo local, dummy y la ayuda nunca heredan el descriptor físico. */
    public static boolean usesUsb(String programmer) {
        return programmer != null && !programmer.isEmpty() && !programmer.equals("dummy")
                && !programmer.startsWith("dummy:") && !UsbController.isLocalProgrammer(programmer);
    }

    public static boolean compatibleFlashrom(DeviceProfile device, String programmer) {
        if (!usesUsb(programmer)) return true;
        if (device == null) return true; // Se permite elegir manualmente un adaptador desconocido.
        if (!matchesEngine(device, CapabilityRegistry.ENGINE_FLASHROM)
                || (device.transport == DeviceProfile.Transport.SERIAL_BRIDGE) != UsbController.needsPtyBridge(programmer)) {
            return false;
        }
        switch (device.id) {
            case "ch341a": case "ch347t": case "ch347f":
            case "ft232h": case "ft2232h": case "ft4232h":
                return device.defaultFlashromProgrammer.split(":", 2)[0].equals(programmer.split(":", 2)[0]);
            default:
                return true;
        }
    }

    public static String flashromProgrammer(String[] args) {
        if (args == null) return null;
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            if (("-p".equals(option) || "--programmer".equals(option)) && i + 1 < args.length) return args[i + 1];
            if (option.startsWith("--programmer=")) return option.substring("--programmer=".length());
            if (option.startsWith("-p") && option.length() > 2) return option.substring(2);
        }
        return null;
    }

    public static boolean compatibleMemtool(DeviceProfile device, List<String> args) {
        if (!matchesEngine(device, CapabilityRegistry.ENGINE_MEMTOOL)) return false;
        String transport = SerialOptions.value(args, "--transport");
        if (transport == null) transport = "ch341a";
        if (!(transport.equals(device.id) || ("ftdi".equals(transport) && device.id.startsWith("ft"))
                || ("ch347".equals(transport) && device.id.startsWith("ch347")))) return false;
        String family = SerialOptions.value(args, "--family");
        if ("microwire".equals(family) && device.id.startsWith("ch347")) return false;
        return device.isChannelValid(SerialOptions.value(args, "--channel"));
    }

    public static boolean simulatedMemtool(List<String> args) {
        String transport = SerialOptions.value(args, "--transport");
        return transport != null && transport.startsWith("sim:");
    }

    public static ProgrammerBackend backend(String engine) {
        switch (engine) {
            case CapabilityRegistry.ENGINE_MINIPRO: return new MiniproBackend();
            case CapabilityRegistry.ENGINE_AVRDUDE: return new AvrdudeBackend();
            case CapabilityRegistry.ENGINE_ESPFLASHER: return new EspFlasherBackend();
            case CapabilityRegistry.ENGINE_FLASHROM: return new FlashromBackend();
            case CapabilityRegistry.ENGINE_MEMTOOL:
            case CapabilityRegistry.ENGINE_CH341EEPROM:
            case CapabilityRegistry.ENGINE_CH347EEPROM:
            case CapabilityRegistry.ENGINE_FT232HEEPROM: return new Eeprom24Backend(engine);
            default: throw new IllegalArgumentException(engine);
        }
    }
}
