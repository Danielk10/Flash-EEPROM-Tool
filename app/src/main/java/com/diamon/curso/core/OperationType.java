package com.diamon.curso.core;

/**
 * Tipos canónicos de operación para clasificar permisos, confirmación,
 * respaldo previo y políticas Pro independientemente de la sintaxis de cada motor.
 */
public enum OperationType {
    PROBE(false, false, false),
    IDENTIFY_PROGRAMMER(false, false, false),
    READ(false, false, false),
    VERIFY(false, false, false),
    CHECK_WP(false, false, false),
    WRITE(true, true, false),
    ERASE(true, true, false),
    UNLOCK_WP(true, false, true),
    CUSTOM(false, false, false);

    /** True si modifica el contenido o estado del componente físico. */
    public final boolean destructive;
    /** True si conviene o se exige respaldo previo del componente original. */
    public final boolean recommendsChipBackup;
    /** True si requiere acceso Pro por defecto. */
    public final boolean requiresPro;

    OperationType(boolean destructive, boolean recommendsChipBackup, boolean requiresPro) {
        this.destructive = destructive;
        this.recommendsChipBackup = recommendsChipBackup;
        this.requiresPro = requiresPro;
    }
}
