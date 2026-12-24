package com.diamon.curso.core;

/**
 * Familias de memoria y destinos soportados por Flash SPI Tool v2.0.0.
 */
public enum MemoryFamily {
    SPI_NOR("spi_nor", true, true),
    I2C_EEPROM("i2c_eeprom", false, true),
    SPI_EEPROM("spi_eeprom", false, true),
    MICROWIRE_EEPROM("microwire_eeprom", false, true),
    DATAFLASH("dataflash", true, true),
    SPI_NAND("spi_nand", true, false),
    AVR_MCU("avr_mcu", true, false),
    ESP_FIRMWARE("esp_firmware", true, false),
    MINIPRO_UNIVERSAL("minipro_universal", true, false),
    LOCAL_BUS("local_bus", true, false);

    public final String id;
    /** True cuando la familia ofrece identificación/detección fiable del chip conectado. */
    public final boolean supportsReliableDetect;
    /** True cuando la escritura exige que el archivo tenga el tamaño exacto del perfil. */
    public final boolean requiresExactImageSize;

    MemoryFamily(String id, boolean supportsReliableDetect, boolean requiresExactImageSize) {
        this.id = id;
        this.supportsReliableDetect = supportsReliableDetect;
        this.requiresExactImageSize = requiresExactImageSize;
    }

    public static MemoryFamily fromId(String id) {
        if (id == null) return SPI_NOR;
        for (MemoryFamily family : values()) {
            if (family.id.equalsIgnoreCase(id.trim())) {
                return family;
            }
        }
        return SPI_NOR;
    }
}
