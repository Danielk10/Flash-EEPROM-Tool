package com.diamon.curso.core;

/**
 * Nivel de soporte de una combinación (dispositivo, familia, motor, operación)
 * según la sección 2 de PLAN_V2.0.0.md.
 */
public enum SupportLevel {
    /** Perfil o controlador incompleto; oculto de la interfaz normal. */
    IN_DEVELOPMENT,
    /** Validado con pruebas automáticas sobre archivo o dispositivo virtual. */
    SIMULATED,
    /** Motor integrado en ambas ABI y alcance documentado; se marca visiblemente. */
    EXPERIMENTAL,
    /** Evidencia de hardware real, verificación independiente y regresión correcta. */
    VALIDATED;

    public boolean isVisibleInNormalUi() {
        return this == VALIDATED || this == EXPERIMENTAL;
    }

    public boolean isVisibleInDiagnostics() {
        return true;
    }

    public boolean isDestructiveAllowedByDefault() {
        return this == VALIDATED;
    }
}
