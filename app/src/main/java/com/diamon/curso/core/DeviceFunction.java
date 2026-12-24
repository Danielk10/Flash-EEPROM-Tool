package com.diamon.curso.core;

/**
 * Función de alto nivel seleccionada por el usuario en la pantalla principal.
 * Permite separar de forma explícita usar una placa como programador de memoria
 * externa frente a programar la propia placa (AVR o Espressif) o un programador
 * universal (MiniPro).
 */
public enum DeviceFunction {
    EXTERNAL_MEMORY("external_memory"),
    AVR_MCU("avr_mcu"),
    ESPRESSIF_BOARD("espressif_board"),
    UNIVERSAL_PROGRAMMER("universal_programmer"),
    FLASHROM_DIRECT("flashrom_direct");

    public final String id;

    DeviceFunction(String id) {
        this.id = id;
    }

    public static DeviceFunction fromId(String id) {
        if (id == null) return EXTERNAL_MEMORY;
        for (DeviceFunction fn : values()) {
            if (fn.id.equalsIgnoreCase(id.trim())) {
                return fn;
            }
        }
        return EXTERNAL_MEMORY;
    }
}
