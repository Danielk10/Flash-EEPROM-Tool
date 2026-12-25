package com.diamon.curso.core.serial;

import com.diamon.curso.core.DeviceProfile;

/**
 * Asistente estructurado de firmware y diagnóstico para placas serie y modos
 * bootloader:
 * <ul>
 *   <li>Raspberry Pi Pico RP2040 en modo BOOTSEL ({@code 2e8a:0003}) → instalar {@code pico-serprog}</li>
 *   <li>Arduino UNO/Nano ({@code serprog_arduino.ino/.hex}) para SPI NOR</li>
 *   <li>Arduino UNO/Nano ({@code i2c_eeprom_arduino.ino}) para EEPROM I2C 24Cxx / 24LC1025</li>
 *   <li>TL866II+ en modo bootloader ({@code 04d8:00e0}) → restaurar firmware con Xgpro</li>
 * </ul>
 */
public final class FirmwareAssistant {

    public enum DiagnosticCategory {
        READY,
        BOOTLOADER_NEEDS_FIRMWARE,
        COMMUNICATION_ERROR,
        MISSING_OR_WRONG_FIRMWARE,
        CHIP_NOT_DETECTED
    }

    public static final class Guide {
        public final String id;
        public final String boardTitle;
        public final String firmwareName;
        public final String bundledAsset;
        public final String wiringSummary;
        public final String stepsSummary;

        public Guide(String id, String boardTitle, String firmwareName,
                     String bundledAsset, String wiringSummary, String stepsSummary) {
            this.id = id;
            this.boardTitle = boardTitle;
            this.firmwareName = firmwareName;
            this.bundledAsset = bundledAsset;
            this.wiringSummary = wiringSummary;
            this.stepsSummary = stepsSummary;
        }
    }

    private FirmwareAssistant() {
    }

    public static Guide forHint(String hint) {
        if ("rp2040_bootsel".equals(hint) || "pico_serprog".equals(hint)) {
            return new Guide(
                    "pico_serprog",
                    "Raspberry Pi Pico (RP2040)",
                    "pico-serprog (UF2)",
                    "",
                    "SPI0: GP2=SCK, GP3=MOSI(DI), GP4=MISO(DO), GP5=CS#, 3V3=VCC/WP#/HOLD#, GND=GND (3.3V logic)",
                    "1. VID:PID 2e8a:0003 is RP2040 BOOTSEL mass-storage mode (not serprog).\n"
                            + "2. Copy a verified pico-serprog .uf2 onto the RPI-RP2 drive on PC or Android.\n"
                            + "3. Reconnect the Pico (it will enumerate as CDC 2e8a:000a / 2e8a:0005) and run Serprog handshake.");
        }
        if ("arduino_i2c".equals(hint)) {
            return new Guide(
                    "arduino_i2c",
                    "Arduino UNO / Nano (I2C EEPROM)",
                    "i2c_eeprom_arduino.ino (proto v1, CRC-8)",
                    "i2c_eeprom_arduino.ino",
                    "A4=SDA (+4.7k pull-up), A5=SCL (+4.7k pull-up), GND=GND & WP, VCC=5V/3.3V per datasheet",
                    "1. Export i2c_eeprom_arduino.ino from the app menu.\n"
                            + "2. Compile and upload to Arduino UNO/Nano at 115200 baud.\n"
                            + "3. Select Function: External Memory -> Family: I2C EEPROM and run HELLO diagnostic.");
        }
        if ("tl866ii_bootloader".equals(hint)) {
            return new Guide(
                    "tl866ii_bootloader",
                    "XGecu TL866II+ (Bootloader 04d8:00e0)",
                    "XGpro official firmware",
                    "",
                    "USB direct connection to PC running XGpro",
                    "1. Device 04d8:00e0 is in Microchip bootloader mode; MiniPro 0.7.4 cannot operate on it.\n"
                            + "2. Reflash firmware on a PC using official XGpro.\n"
                            + "3. Reconnect to Android: it should enumerate as a466:0a53.");
        }
        return new Guide(
                "arduino_serprog",
                "Arduino UNO / Nano (Serprog SPI)",
                "serprog_arduino.ino / serprog_arduino.hex",
                "serprog_arduino.ino",
                "D10=CS#, D11=MOSI(DI), D12=MISO(DO), D13=SCK, 3.3V=VCC/WP#/HOLD# (use 3.3V level shifting on 5V boards!), GND=GND",
                "1. Export serprog_arduino.ino or serprog_arduino.hex from Settings.\n"
                        + "2. Flash to Arduino UNO/Nano (115200 baud).\n"
                        + "3. Reconnect and verify HELLO/NOP handshake before reading SPI NOR.");
    }

    /**
     * Clasifica un fallo de diagnóstico serie diferenciando claramente:
     * bootloader sin firmware, error de comunicación USB/puerto, firmware
     * ausente/incorrecto y chip externo no detectado.
     */
    public static DiagnosticCategory classifySerialOutcome(DeviceProfile profile,
                                                           boolean portOpened,
                                                           boolean handshakeOk,
                                                           boolean chipDetected) {
        if (profile != null && profile.isBootloaderMode) {
            return DiagnosticCategory.BOOTLOADER_NEEDS_FIRMWARE;
        }
        if (!portOpened) {
            return DiagnosticCategory.COMMUNICATION_ERROR;
        }
        if (!handshakeOk) {
            return DiagnosticCategory.MISSING_OR_WRONG_FIRMWARE;
        }
        if (!chipDetected) {
            return DiagnosticCategory.CHIP_NOT_DETECTED;
        }
        return DiagnosticCategory.READY;
    }
}
