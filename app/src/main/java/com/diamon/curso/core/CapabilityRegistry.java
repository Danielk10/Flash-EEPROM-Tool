package com.diamon.curso.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Registro central de capacidades de dispositivos USB, puentes serie,
 * programadores universales (MiniPro), programadores AVR, placas Espressif y
 * buses locales.
 *
 * <p>Separa el reconocimiento de hardware de los filtros de Android, resuelve
 * colisiones conocidas (RP2040 BOOTSEL {@code 2e8a:0003}, Pico SDK/MicroPython
 * frente a MiniPro, PICkit 2 frente a TL866) y declara el nivel de soporte por
 * combinación (dispositivo, familia, motor, operación).</p>
 */
public final class CapabilityRegistry {

    /** Entrada declarativa de una combinación soportada y su nivel de evidencia. */
    public static final class CapabilityEntry {
        public final String deviceId;
        public final DeviceFunction function;
        public final MemoryFamily family;
        public final String engineId;
        public final SupportLevel supportLevel;
        public final Set<OperationType> allowedOperations;
        public final String note;

        public CapabilityEntry(String deviceId, DeviceFunction function, MemoryFamily family,
                               String engineId, SupportLevel supportLevel,
                               Set<OperationType> allowedOperations, String note) {
            this.deviceId = deviceId;
            this.function = function;
            this.family = family;
            this.engineId = engineId;
            this.supportLevel = supportLevel;
            this.allowedOperations = Collections.unmodifiableSet(new LinkedHashSet<>(allowedOperations));
            this.note = note != null ? note : "";
        }

        public boolean supports(OperationType op) {
            return op != null && allowedOperations.contains(op);
        }
    }

    /** Par VID:PID canónico para validación cruzada con device_filter.xml. */
    public static final class UsbIdPair {
        public final int vendorId;
        public final int productId; // -1 significa wildcard (solo vendor-id)
        public final String label;

        public UsbIdPair(int vendorId, int productId, String label) {
            this.vendorId = vendorId;
            this.productId = productId;
            this.label = label;
        }

        public String hexKey() {
            if (productId < 0) {
                return String.format(Locale.US, "%04x:*", vendorId);
            }
            return String.format(Locale.US, "%04x:%04x", vendorId, productId);
        }
    }

    public static final String ENGINE_FLASHROM = "flashrom";
    public static final String ENGINE_CH341EEPROM = "ch341eeprom";
    public static final String ENGINE_CH347EEPROM = "ch347eeprom";
    public static final String ENGINE_FT232HEEPROM = "ft232heeprom";
    public static final String ENGINE_MEMTOOL = "memtool";
    public static final String ENGINE_MINIPRO = "minipro";
    public static final String ENGINE_AVRDUDE = "avrdude";
    public static final String ENGINE_ESPFLASHER = "espflasher";
    public static final String ENGINE_ARDUINO_I2C = "arduino_i2c";
    public static final String ENGINE_BUSPIRATE_I2C = "buspirate_i2c";

    private static final Set<OperationType> FULL_OPS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ, OperationType.VERIFY,
            OperationType.WRITE, OperationType.ERASE, OperationType.CHECK_WP, OperationType.UNLOCK_WP)));

    private static final Set<OperationType> EEPROM_OPS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.READ, OperationType.VERIFY, OperationType.WRITE, OperationType.ERASE)));

    private static final Set<OperationType> SAFE_READ_VERIFY_OPS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ, OperationType.VERIFY)));

    private static final Set<OperationType> PROBE_RWV_OPS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.PROBE, OperationType.READ, OperationType.VERIFY, OperationType.WRITE)));

    private static final Set<OperationType> SERIAL_READ_OPS = Collections.unmodifiableSet(
            java.util.EnumSet.of(OperationType.PROBE, OperationType.READ));

    private static final Set<OperationType> MINIPRO_OPS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            OperationType.IDENTIFY_PROGRAMMER, OperationType.PROBE, OperationType.READ,
            OperationType.VERIFY, OperationType.WRITE, OperationType.ERASE)));

    private static final List<UsbIdPair> KNOWN_USB_FILTER_IDS;
    private static final Map<String, List<CapabilityEntry>> CAPABILITIES = new LinkedHashMap<>();

    static {
        List<UsbIdPair> pairs = new ArrayList<>();
        // FTDI
        pairs.add(new UsbIdPair(0x0403, 0x6001, "FT232R"));
        pairs.add(new UsbIdPair(0x0403, 0x6010, "FT2232H"));
        pairs.add(new UsbIdPair(0x0403, 0x6011, "FT4232H"));
        pairs.add(new UsbIdPair(0x0403, 0x6014, "FT232H"));
        pairs.add(new UsbIdPair(0x0403, 0x6015, "FT230X/FT231X"));
        pairs.add(new UsbIdPair(0x0403, 0x6041, "FT4233H"));
        pairs.add(new UsbIdPair(0x0403, 0x8a98, "TIAO TUMPA"));
        pairs.add(new UsbIdPair(0x0403, 0x8a99, "TIAO TUMPA Lite"));
        pairs.add(new UsbIdPair(0x0403, 0xbbe2, "KT-LINK"));
        pairs.add(new UsbIdPair(0x0403, 0xcff8, "Amontec JTAGkey"));
        // Otros FTDI / debuggers flashrom
        pairs.add(new UsbIdPair(0x096c, 0x1449, "PicoTAP"));
        pairs.add(new UsbIdPair(0x1457, 0x5118, "OpenMoko"));
        pairs.add(new UsbIdPair(0x15ba, 0x0003, "Olimex ARM-USB-OCD"));
        pairs.add(new UsbIdPair(0x15ba, 0x0004, "Olimex ARM-USB-TINY"));
        pairs.add(new UsbIdPair(0x15ba, 0x002a, "Olimex ARM-USB-TINY-H"));
        pairs.add(new UsbIdPair(0x15ba, 0x002b, "Olimex ARM-USB-OCD-H"));
        pairs.add(new UsbIdPair(0x18d1, -1, "Google Servo / Raiden"));
        // CP210x
        pairs.add(new UsbIdPair(0x10c4, 0xea60, "CP2102"));
        pairs.add(new UsbIdPair(0x10c4, 0xea61, "CP2104"));
        pairs.add(new UsbIdPair(0x10c4, 0xea70, "CP2105"));
        pairs.add(new UsbIdPair(0x10c4, 0xea71, "CP2108"));
        // PL2303
        pairs.add(new UsbIdPair(0x067b, 0x2303, "PL2303"));
        pairs.add(new UsbIdPair(0x067b, 0x23a3, "PL2303GC"));
        pairs.add(new UsbIdPair(0x067b, 0x23b3, "PL2303GB"));
        pairs.add(new UsbIdPair(0x067b, 0x23c3, "PL2303GT"));
        pairs.add(new UsbIdPair(0x067b, 0x23d3, "PL2303GL"));
        pairs.add(new UsbIdPair(0x067b, 0x23e3, "PL2303GE"));
        pairs.add(new UsbIdPair(0x067b, 0x23f3, "PL2303GS"));
        pairs.add(new UsbIdPair(0x067b, 0x2323, "PL2303 variant"));
        pairs.add(new UsbIdPair(0x067b, 0x2304, "PL2303 variant"));
        // Qinheng WCH
        pairs.add(new UsbIdPair(0x1a86, 0x5512, "CH341A"));
        pairs.add(new UsbIdPair(0x1a86, 0x55db, "CH347T"));
        pairs.add(new UsbIdPair(0x1a86, 0x55de, "CH347F"));
        pairs.add(new UsbIdPair(0x1a86, 0x55d4, "CH9102F"));
        pairs.add(new UsbIdPair(0x1a86, 0x55d3, "CH343"));
        pairs.add(new UsbIdPair(0x1a86, 0x55d2, "CH342"));
        pairs.add(new UsbIdPair(0x1a86, 0x7523, "CH340"));
        pairs.add(new UsbIdPair(0x1a86, 0xe523, "CH340 alt"));
        // CDC / Placas / Pico / Espressif
        pairs.add(new UsbIdPair(0x2341, -1, "Arduino"));
        pairs.add(new UsbIdPair(0x1b4f, 0x9205, "SparkFun Pro Micro 3.3V"));
        pairs.add(new UsbIdPair(0x1b4f, 0x9206, "SparkFun Pro Micro 5V"));
        pairs.add(new UsbIdPair(0x303a, 0x1001, "ESP32-S3/C3/C6 USB-JTAG/Serial"));
        pairs.add(new UsbIdPair(0x303a, 0x0002, "ESP32-S2 USB CDC"));
        pairs.add(new UsbIdPair(0x16c0, 0x0483, "Teensy"));
        pairs.add(new UsbIdPair(0x03eb, 0x2044, "Atmel LUFA"));
        pairs.add(new UsbIdPair(0x1eaf, 0x0004, "LeafLabs Maple"));
        pairs.add(new UsbIdPair(0x0d28, 0x0204, "ARM mbed"));
        pairs.add(new UsbIdPair(0x0483, 0x5740, "STM32 VCP"));
        pairs.add(new UsbIdPair(0x2e8a, 0x0005, "Raspberry Pi Pico MicroPython"));
        pairs.add(new UsbIdPair(0x2e8a, 0x000a, "Raspberry Pi Pico SDK"));
        pairs.add(new UsbIdPair(0x2e8a, 0x0003, "Raspberry Pi RP2040 BOOTSEL"));
        pairs.add(new UsbIdPair(0x2e8a, 0x0009, "Raspberry Pi Debug Probe"));
        // ST-LINK V3 / Dediprog / J-Link / PICkit 2 / USB-Blaster / Digilent / DirtyJTAG / NV-SMA
        pairs.add(new UsbIdPair(0x0483, 0x374f, "STLINK-V3S"));
        pairs.add(new UsbIdPair(0x0483, 0x3753, "STLINK-V3 dual VCP"));
        pairs.add(new UsbIdPair(0x0483, 0x3754, "STLINK-V3 no MSD"));
        pairs.add(new UsbIdPair(0x0483, 0xdada, "Dediprog"));
        pairs.add(new UsbIdPair(0x1366, -1, "SEGGER J-Link"));
        pairs.add(new UsbIdPair(0x1fc9, 0x000c, "J-Link OpenSDA"));
        pairs.add(new UsbIdPair(0x04d8, 0x0033, "Microchip PICkit 2"));
        pairs.add(new UsbIdPair(0x09fb, 0x6001, "Altera USB-Blaster"));
        pairs.add(new UsbIdPair(0x1443, 0x0007, "Digilent SPI"));
        pairs.add(new UsbIdPair(0x1209, 0xc0ca, "DirtyJTAG"));
        pairs.add(new UsbIdPair(0x1209, 0xc0cb, "DirtyJTAG 2"));
        pairs.add(new UsbIdPair(0x0955, 0xcf11, "NVIDIA SMA"));
        // MiniPro / XGecu (TL866CS, TL866A, TL866II+, T48, T56, T76)
        pairs.add(new UsbIdPair(0x04d8, 0xe11c, "MiniPro TL866A/CS"));
        pairs.add(new UsbIdPair(0x04d8, 0x00de, "MiniPro TL866A alt"));
        pairs.add(new UsbIdPair(0x04d8, 0x00df, "MiniPro TL866CS alt"));
        pairs.add(new UsbIdPair(0x04d8, 0x00e0, "MiniPro TL866II+ Bootloader"));
        pairs.add(new UsbIdPair(0xa466, 0x0a53, "XGecu TL866II+/T48/T56"));
        pairs.add(new UsbIdPair(0xa466, 0x1a86, "XGecu T76"));
        // Programadores AVR USB directos (AVRDUDE)
        pairs.add(new UsbIdPair(0x16c0, 0x05dc, "USBasp"));
        pairs.add(new UsbIdPair(0x1781, 0x0c9f, "USBtinyISP"));
        pairs.add(new UsbIdPair(0x03eb, 0x2104, "AVRISP mkII"));
        KNOWN_USB_FILTER_IDS = Collections.unmodifiableList(pairs);

        // Tabla de capacidades por deviceId
        register("ch341a",
                new CapabilityEntry("ch341a", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via flashrom ch341a_spi"),
                new CapabilityEntry("ch341a", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_CH341EEPROM, SupportLevel.VALIDATED, EEPROM_OPS, "24C01..24C1024 via ch341eeprom"),
                new CapabilityEntry("ch341a", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "25LC/95xxx via memtool"),
                new CapabilityEntry("ch341a", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.MICROWIRE_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "93Cxx x8/x16 with adapter"),
                new CapabilityEntry("ch341a", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.DATAFLASH,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AT45DB 256B/264B"),
                new CapabilityEntry("ch341a", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NAND,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, SAFE_READ_VERIFY_OPS, "SPI NAND read/verify + OOB"));

        register("ch347t",
                new CapabilityEntry("ch347t", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via flashrom ch347_spi"),
                new CapabilityEntry("ch347t", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_CH347EEPROM, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "24Cxx + 24LC1025 via ch347eeprom (Mode 3)"),
                new CapabilityEntry("ch347t", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "25LC/95xxx via memtool"),
                new CapabilityEntry("ch347t", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.DATAFLASH,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AT45DB via memtool"),
                new CapabilityEntry("ch347t", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NAND,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, SAFE_READ_VERIFY_OPS, "SPI NAND read/verify"));

        register("ch347f",
                new CapabilityEntry("ch347f", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via flashrom ch347_spi"),
                new CapabilityEntry("ch347f", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_CH347EEPROM, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "24Cxx + 24LC1025 via ch347eeprom (F iface)"),
                new CapabilityEntry("ch347f", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "25LC/95xxx via memtool"),
                new CapabilityEntry("ch347f", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.DATAFLASH,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AT45DB via memtool"),
                new CapabilityEntry("ch347f", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NAND,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, SAFE_READ_VERIFY_OPS, "SPI NAND read/verify"));

        register("ft232h",
                new CapabilityEntry("ft232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via ft2232_spi:type=232H"),
                new CapabilityEntry("ft232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_FT232HEEPROM, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "AN_113 MPSSE I2C (AD1+AD2 bridged)"),
                new CapabilityEntry("ft232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "25LC/95xxx via MPSSE"),
                new CapabilityEntry("ft232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.MICROWIRE_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "93Cxx x8/x16 via MPSSE"),
                new CapabilityEntry("ft232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.DATAFLASH,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AT45DB via MPSSE"));

        register("ft2232h",
                new CapabilityEntry("ft2232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR on channels A/B"),
                new CapabilityEntry("ft2232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_FT232HEEPROM, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "AN_113 MPSSE I2C on channel A or B"),
                new CapabilityEntry("ft2232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "25LC/95xxx on channel A or B"));

        register("ft4232h",
                new CapabilityEntry("ft4232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR on MPSSE channels A/B only"),
                new CapabilityEntry("ft4232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_FT232HEEPROM, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "AN_113 MPSSE I2C on A/B (C/D rejected)"),
                new CapabilityEntry("ft4232h", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_EEPROM,
                        ENGINE_MEMTOOL, SupportLevel.EXPERIMENTAL, EEPROM_OPS, "25LC/95xxx on A/B (C/D rejected)"));

        register("minipro",
                new CapabilityEntry("minipro", DeviceFunction.UNIVERSAL_PROGRAMMER, MemoryFamily.MINIPRO_UNIVERSAL,
                        ENGINE_MINIPRO, SupportLevel.EXPERIMENTAL, MINIPRO_OPS, "TL866CS/A/II+, T48, T56, T76 via MiniPro 0.7.4"));

        register("usbasp",
                new CapabilityEntry("usbasp", DeviceFunction.AVR_MCU, MemoryFamily.AVR_MCU,
                        ENGINE_AVRDUDE, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AVR Flash/EEPROM via AVRDUDE usbasp"));

        register("usbtiny",
                new CapabilityEntry("usbtiny", DeviceFunction.AVR_MCU, MemoryFamily.AVR_MCU,
                        ENGINE_AVRDUDE, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AVR Flash/EEPROM via AVRDUDE usbtiny"));

        register("avrispmk2",
                new CapabilityEntry("avrispmk2", DeviceFunction.AVR_MCU, MemoryFamily.AVR_MCU,
                        ENGINE_AVRDUDE, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "AVR Flash/EEPROM via AVRDUDE avrispmkII"));

        register("espressif_cdc",
                new CapabilityEntry("espressif_cdc", DeviceFunction.ESPRESSIF_BOARD, MemoryFamily.ESP_FIRMWARE,
                        ENGINE_ESPFLASHER, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "ESP32-S2/S3/C3/C6 via ESP Serial Flasher"),
                new CapabilityEntry("espressif_cdc", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR when running serprog firmware"));

        register("buspirate",
                new CapabilityEntry("buspirate", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via buspirate_spi"),
                new CapabilityEntry("buspirate", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_BUSPIRATE_I2C, SupportLevel.SIMULATED, SERIAL_READ_OPS, "Bus Pirate binary I2C mode (version-checked)"));

        register("spidriver",
                new CapabilityEntry("spidriver", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via spidriver"));

        register("serial_generic",
                new CapabilityEntry("serial_generic", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "SPI NOR via serprog firmware"),
                new CapabilityEntry("serial_generic", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM,
                        ENGINE_ARDUINO_I2C, SupportLevel.SIMULATED, SERIAL_READ_OPS, "Arduino dedicated I2C EEPROM firmware"),
                new CapabilityEntry("serial_generic", DeviceFunction.AVR_MCU, MemoryFamily.AVR_MCU,
                        ENGINE_AVRDUDE, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "Arduino as ISP / STK500 bootloader"),
                new CapabilityEntry("serial_generic", DeviceFunction.ESPRESSIF_BOARD, MemoryFamily.ESP_FIRMWARE,
                        ENGINE_ESPFLASHER, SupportLevel.EXPERIMENTAL, PROBE_RWV_OPS, "ESP8266/ESP32 UART flashing"));

        register("pico_running",
                new CapabilityEntry("pico_running", DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "RP2040 pico-serprog via CDC"));

        register("flashrom_legacy",
                new CapabilityEntry("flashrom_legacy", DeviceFunction.FLASHROM_DIRECT, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.VALIDATED, FULL_OPS, "Dedicated flashrom USB programmer"));

        register("local_bus",
                new CapabilityEntry("local_bus", DeviceFunction.FLASHROM_DIRECT, MemoryFamily.LOCAL_BUS,
                        ENGINE_FLASHROM, SupportLevel.EXPERIMENTAL, FULL_OPS, "Local PCI/I2C/MTD/parallel bus"));

        register("dummy",
                new CapabilityEntry("dummy", DeviceFunction.FLASHROM_DIRECT, MemoryFamily.SPI_NOR,
                        ENGINE_FLASHROM, SupportLevel.SIMULATED, FULL_OPS, "Flashrom dummy test mode"));
    }

    private CapabilityRegistry() {
    }

    private static void register(String deviceId, CapabilityEntry... entries) {
        CAPABILITIES.put(deviceId, Collections.unmodifiableList(Arrays.asList(entries)));
    }

    public static List<UsbIdPair> getKnownUsbFilterIds() {
        return KNOWN_USB_FILTER_IDS;
    }

    public static List<CapabilityEntry> getCapabilities(String deviceId) {
        if (deviceId == null) return Collections.emptyList();
        List<CapabilityEntry> list = CAPABILITIES.get(deviceId);
        return list != null ? list : Collections.emptyList();
    }

    public static CapabilityEntry findCapability(String deviceId, MemoryFamily family) {
        for (CapabilityEntry entry : getCapabilities(deviceId)) {
            if (entry.family == family) {
                return entry;
            }
        }
        return null;
    }

    /**
     * Resuelve un dispositivo USB sin abrirlo ni enviar comandos.
     * Prioriza descriptores específicos de placa sobre coincidencias genéricas
     * y aplica las reglas de desambiguación de RP2040 BOOTSEL, Pico y MiniPro.
     */
    public static DeviceProfile resolveUsbDevice(int vendorId, int productId,
                                                 String productName, boolean hasRaidenInterface) {
        String name = productName == null ? "" : productName.trim().toLowerCase(Locale.US);

        // 1) Descriptores específicos de placa sobre puentes serie genéricos
        if (name.contains("spidriver")) {
            return new DeviceProfile.Builder("spidriver", "SPIDriver")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.DEDICATED_PROGRAMMER)
                    .transport(DeviceProfile.Transport.SERIAL_BRIDGE)
                    .defaultFlashromProgrammer("spidriver")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }
        if (name.contains("bus pirate") || name.contains("buspirate")) {
            return new DeviceProfile.Builder("buspirate", "Bus Pirate")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.DEDICATED_PROGRAMMER)
                    .transport(DeviceProfile.Transport.SERIAL_BRIDGE)
                    .defaultFlashromProgrammer("buspirate_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM)
                    .build();
        }
        if (name.contains("developerbox")) {
            return new DeviceProfile.Builder("flashrom_legacy", "Developerbox")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("developerbox")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }
        if (name.contains("busblaster") || name.contains("bus blaster")) {
            return new DeviceProfile.Builder("flashrom_legacy", "Bus Blaster")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ft2232_spi:type=busblaster")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }
        if (name.contains("flyswatter")) {
            return new DeviceProfile.Builder("flashrom_legacy", "Flyswatter")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ft2232_spi:type=flyswatter")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }
        if (name.contains("usb-blaster") || name.contains("usb blaster")) {
            return new DeviceProfile.Builder("flashrom_legacy", "Altera USB-Blaster")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("usbblaster_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }

        // 2) Raspberry Pi RP2040 BOOTSEL (2e8a:0003) — CORREGIDO según registro USB de Raspberry Pi
        if (vendorId == 0x2e8a && productId == 0x0003) {
            return new DeviceProfile.Builder("rp2040_bootsel", "Raspberry Pi Pico (BOOTSEL)")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.BOOTLOADER)
                    .transport(DeviceProfile.Transport.USB_DIRECT)
                    .defaultFlashromProgrammer("")
                    .defaultEngineId("")
                    .bootloaderMode(true, "rp2040_bootsel")
                    .build();
        }

        // 3) Raspberry Pi Pico en ejecución (2e8a:0005 / 000a / 0009) — EXCLUIDO de MiniPro
        if (vendorId == 0x2e8a && (productId == 0x0005 || productId == 0x000a || productId == 0x0009)) {
            return new DeviceProfile.Builder("pico_running", "Raspberry Pi Pico (Serprog/CDC)")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.SERIAL_ADAPTER)
                    .transport(DeviceProfile.Transport.SERIAL_BRIDGE)
                    .defaultFlashromProgrammer("serprog")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .requiresUserModeSelection(true)
                    .firmwareAssistantHint("pico_serprog")
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }

        // 4) MiniPro / XGecu (TL866CS, TL866A, TL866II+, T48, T56, T76)
        if (vendorId == 0xa466 && productId == 0x0a53) {
            return new DeviceProfile.Builder("minipro", "XGecu TL866II+ / T48 / T56")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.UNIVERSAL_PROGRAMMER)
                    .transport(DeviceProfile.Transport.USB_DIRECT)
                    .defaultEngineId(ENGINE_MINIPRO)
                    .requiresPostPermissionProbe(true)
                    .functions(DeviceFunction.UNIVERSAL_PROGRAMMER)
                    .families(MemoryFamily.MINIPRO_UNIVERSAL)
                    .build();
        }
        if (vendorId == 0xa466 && productId == 0x1a86) {
            return new DeviceProfile.Builder("minipro", "XGecu T76")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.UNIVERSAL_PROGRAMMER)
                    .transport(DeviceProfile.Transport.USB_DIRECT)
                    .defaultEngineId(ENGINE_MINIPRO)
                    .requiresPostPermissionProbe(true)
                    .functions(DeviceFunction.UNIVERSAL_PROGRAMMER)
                    .families(MemoryFamily.MINIPRO_UNIVERSAL)
                    .build();
        }
        if (vendorId == 0x04d8 && (productId == 0xe11c || productId == 0x00de || productId == 0x00df)) {
            String model = (productId == 0x00df) ? "MiniPro TL866CS" : "MiniPro TL866A/CS";
            return new DeviceProfile.Builder("minipro", model)
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.UNIVERSAL_PROGRAMMER)
                    .transport(DeviceProfile.Transport.USB_DIRECT)
                    .defaultEngineId(ENGINE_MINIPRO)
                    .requiresPostPermissionProbe(true)
                    .functions(DeviceFunction.UNIVERSAL_PROGRAMMER)
                    .families(MemoryFamily.MINIPRO_UNIVERSAL)
                    .build();
        }
        if (vendorId == 0x04d8 && productId == 0x00e0) {
            return new DeviceProfile.Builder("tl866ii_bootloader", "TL866II+ (Bootloader)")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.BOOTLOADER)
                    .transport(DeviceProfile.Transport.USB_DIRECT)
                    .defaultEngineId("")
                    .bootloaderMode(true, "tl866ii_bootloader")
                    .build();
        }
        // Microchip PICkit 2 (04d8:0033) se mantiene independiente de MiniPro
        if (vendorId == 0x04d8 && productId == 0x0033) {
            return new DeviceProfile.Builder("flashrom_legacy", "Microchip PICkit 2")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("pickit2_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }

        // 5) CH341A, CH347T, CH347F
        if (vendorId == 0x1a86 && productId == 0x5512) {
            return new DeviceProfile.Builder("ch341a", "CH341A")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ch341a_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.SPI_EEPROM,
                            MemoryFamily.MICROWIRE_EEPROM, MemoryFamily.DATAFLASH, MemoryFamily.SPI_NAND)
                    .build();
        }
        if (vendorId == 0x1a86 && productId == 0x55db) {
            return new DeviceProfile.Builder("ch347t", "CH347T")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ch347_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.SPI_EEPROM,
                            MemoryFamily.DATAFLASH, MemoryFamily.SPI_NAND)
                    .build();
        }
        if (vendorId == 0x1a86 && productId == 0x55de) {
            return new DeviceProfile.Builder("ch347f", "CH347F")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ch347_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.SPI_EEPROM,
                            MemoryFamily.DATAFLASH, MemoryFamily.SPI_NAND)
                    .build();
        }

        // 6) FTDI MPSSE (FT232H, FT2232H, FT4232H)
        if (vendorId == 0x0403 && productId == 0x6014) {
            return new DeviceProfile.Builder("ft232h", "FTDI FT232H")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ft2232_spi:type=232H")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .channels("A")
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.SPI_EEPROM,
                            MemoryFamily.MICROWIRE_EEPROM, MemoryFamily.DATAFLASH)
                    .build();
        }
        if (vendorId == 0x0403 && productId == 0x6010) {
            return new DeviceProfile.Builder("ft2232h", "FTDI FT2232H")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ft2232_spi:type=2232H")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .channels("A", "B")
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.SPI_EEPROM)
                    .build();
        }
        if (vendorId == 0x0403 && productId == 0x6011) {
            return new DeviceProfile.Builder("ft4232h", "FTDI FT4232H")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("ft2232_spi:type=4232H")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .channels("A", "B")
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.SPI_EEPROM)
                    .build();
        }

        // 7) Programadores AVR USB directos
        if (vendorId == 0x16c0 && productId == 0x05dc) {
            return new DeviceProfile.Builder("usbasp", "USBasp AVR Programmer")
                    .vidPid(vendorId, productId)
                    .defaultEngineId(ENGINE_AVRDUDE)
                    .functions(DeviceFunction.AVR_MCU)
                    .families(MemoryFamily.AVR_MCU)
                    .build();
        }
        if (vendorId == 0x1781 && productId == 0x0c9f) {
            return new DeviceProfile.Builder("usbtiny", "USBtinyISP AVR Programmer")
                    .vidPid(vendorId, productId)
                    .defaultEngineId(ENGINE_AVRDUDE)
                    .functions(DeviceFunction.AVR_MCU)
                    .families(MemoryFamily.AVR_MCU)
                    .build();
        }
        if (vendorId == 0x03eb && productId == 0x2104) {
            return new DeviceProfile.Builder("avrispmk2", "AVRISP mkII")
                    .vidPid(vendorId, productId)
                    .defaultEngineId(ENGINE_AVRDUDE)
                    .functions(DeviceFunction.AVR_MCU)
                    .families(MemoryFamily.AVR_MCU)
                    .build();
        }

        // 8) Placas Espressif con USB CDC / JTAG-Serial nativo
        if (vendorId == 0x303a && (productId == 0x1001 || productId == 0x0002)) {
            return new DeviceProfile.Builder("espressif_cdc",
                    productId == 0x0002 ? "Espressif ESP32-S2 (USB CDC)" : "Espressif ESP32-S3/C3/C6 (USB Serial/JTAG)")
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.TARGET_BOARD)
                    .transport(DeviceProfile.Transport.SERIAL_BRIDGE)
                    .defaultFlashromProgrammer("serprog")
                    .defaultEngineId(ENGINE_ESPFLASHER)
                    .requiresUserModeSelection(true)
                    .functions(DeviceFunction.ESPRESSIF_BOARD, DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.ESP_FIRMWARE, MemoryFamily.SPI_NOR)
                    .build();
        }

        // 9) Raiden Debug SPI (interfaz vendor-specific 0xFF/0x51)
        if (vendorId == 0x18d1 && hasRaidenInterface) {
            return new DeviceProfile.Builder("flashrom_legacy", "Google Raiden Debug SPI")
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer("raiden_debug_spi")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }

        // 10) Resto de programadores flashrom USB directos conocidos + puentes serie genéricos
        String legacyProg = UsbController.resolveAutoProgrammer(vendorId, productId, productName, hasRaidenInterface);
        if ("serprog".equals(legacyProg) || (vendorId == 0x0403 && productId == 0x6001)) {
            String label = productName != null && !productName.trim().isEmpty()
                    ? productName.trim() : "USB-Serial Adapter";
            return new DeviceProfile.Builder("serial_generic", label)
                    .vidPid(vendorId, productId)
                    .role(DeviceProfile.Role.SERIAL_ADAPTER)
                    .transport(DeviceProfile.Transport.SERIAL_BRIDGE)
                    .defaultFlashromProgrammer("serprog")
                    .defaultEngineId(ENGINE_FLASHROM)
                    .requiresUserModeSelection(true)
                    .firmwareAssistantHint("arduino_serprog")
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.AVR_MCU,
                            DeviceFunction.ESPRESSIF_BOARD, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM,
                            MemoryFamily.AVR_MCU, MemoryFamily.ESP_FIRMWARE)
                    .build();
        }

        if (legacyProg != null && !legacyProg.isEmpty()) {
            String label = productName != null && !productName.trim().isEmpty()
                    ? productName.trim() : legacyProg;
            return new DeviceProfile.Builder("flashrom_legacy", label)
                    .vidPid(vendorId, productId)
                    .defaultFlashromProgrammer(legacyProg)
                    .defaultEngineId(ENGINE_FLASHROM)
                    .functions(DeviceFunction.EXTERNAL_MEMORY, DeviceFunction.FLASHROM_DIRECT)
                    .families(MemoryFamily.SPI_NOR)
                    .build();
        }

        return null;
    }

    public static DeviceProfile dummyProfile() {
        return new DeviceProfile.Builder("dummy", "Dummy (Test Simulator)")
                .role(DeviceProfile.Role.VIRTUAL_DUMMY)
                .transport(DeviceProfile.Transport.VIRTUAL)
                .defaultFlashromProgrammer("dummy")
                .defaultEngineId(ENGINE_FLASHROM)
                .functions(DeviceFunction.FLASHROM_DIRECT, DeviceFunction.EXTERNAL_MEMORY)
                .families(MemoryFamily.SPI_NOR)
                .build();
    }

    public static DeviceProfile localBusProfile(String programmer) {
        return new DeviceProfile.Builder("local_bus", "Local Bus (" + programmer + ")")
                .role(DeviceProfile.Role.LOCAL_BUS)
                .transport(DeviceProfile.Transport.LOCAL_BUS)
                .defaultFlashromProgrammer(programmer)
                .defaultEngineId(ENGINE_FLASHROM)
                .functions(DeviceFunction.FLASHROM_DIRECT)
                .families(MemoryFamily.LOCAL_BUS, MemoryFamily.SPI_NOR)
                .build();
    }
}
