package com.diamon.curso.core.backend;

import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationResult;
import com.diamon.curso.core.OperationType;

import android.content.Context;

import java.io.File;
import java.util.List;
import java.util.Set;

/**
 * Contrato común para todos los motores de programación (flashrom, herramientas
 * EEPROM 24C, memtool, MiniPro, AVRDUDE, ESP Serial Flasher y puentes serie).
 */
public interface ProgrammerBackend {

    /** Resultado de la preparación y validación de una invocación nativa. */
    final class PreparedInvocation {
        public final File executable;
        public final String[] args;
        public final boolean requiresUsbDirectFd;
        public final boolean requiresSerialBridge;
        public final String equivalentCommand;

        public PreparedInvocation(File executable, String[] args,
                                  boolean requiresUsbDirectFd, boolean requiresSerialBridge,
                                  String equivalentCommand) {
            this.executable = executable;
            this.args = args != null ? args : new String[0];
            this.requiresUsbDirectFd = requiresUsbDirectFd;
            this.requiresSerialBridge = requiresSerialBridge;
            this.equivalentCommand = equivalentCommand != null ? equivalentCommand : "";
        }
    }

    /** Identificador estable del motor (p. ej. "flashrom", "minipro", "avrdude"). */
    String getEngineId();

    /** Operaciones soportadas por este motor en general. */
    Set<OperationType> getSupportedOperations();

    /** Valida una solicitud antes de reservar el transporte; devuelve null si es válida o el error. */
    String validate(OperationRequest request);

    /** Resuelve el binario y construye el vector de argumentos sin shell. */
    PreparedInvocation prepare(Context context, OperationRequest request, String serialPort) throws IllegalArgumentException;

    /**
     * Evalúa el resultado de la ejecución nativa a partir del código de salida,
     * la salida capturada y los archivos producidos (evitando falsos positivos
     * como el exitCode 0 con error de ch341eeprom).
     */
    OperationResult evaluate(OperationRequest request, int exitCode, String fullOutput,
                             File outputFile, File backupFile, long durationMs);

    /** Devuelve true si los argumentos requieren acceso Pro (clasificación por significado). */
    boolean requiresPro(OperationRequest request, List<String> args);
}
