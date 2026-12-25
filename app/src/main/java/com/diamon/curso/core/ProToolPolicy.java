package com.diamon.curso.core;

/**
 * Políticas compartidas para distinguir operaciones nativas de flashrom que
 * corresponden a herramientas Pro (protección de escritura / registros de
 * estado) y para localizar el archivo origen de una escritura antes de crear
 * el snapshot automático de la bóveda Antibrick.
 */
public final class ProToolPolicy {

    private ProToolPolicy() {
    }

    /** Devuelve true si los argumentos de flashrom modifican la protección de escritura (herramienta Pro). */
    public static boolean requiresPro(String[] args) {
        if (args == null) return false;
        for (String arg : args) {
            if (arg == null) continue;
            if ("--wp-disable".equals(arg)
                    || "--wp-enable".equals(arg)
                    || "--wp-region".equals(arg)
                    || arg.startsWith("--wp-region=")
                    || "--wp-range".equals(arg)
                    || arg.startsWith("--wp-range=")) {
                return true;
            }
        }
        return false;
    }

    /** Devuelve true si los argumentos contienen una operación de escritura (-w / --write). */
    public static boolean isWriteOperation(String[] args) {
        if (args == null) return false;
        for (String arg : args) {
            if (arg == null) continue;
            if (arg.startsWith("-w") || "--write".equals(arg) || arg.startsWith("--write=")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Extrae la ruta del archivo fuente de una escritura: el argumento de -w/--write
     * o el archivo asociado a una región -i/--include región:archivo.
     */
    public static String findWriteSourcePath(String[] args) {
        if (args == null) return null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg == null) continue;
            if (arg.startsWith("-w") && arg.length() > 2) return arg.substring(2);
            if (arg.startsWith("--write=")) {
                String value = arg.substring("--write=".length());
                if (!value.isEmpty() && !"-".equals(value)) return value;
            }
            if ("-w".equals(arg) || "--write".equals(arg)) {
                if (i + 1 < args.length) {
                    String next = args[i + 1];
                    if (next != null && !next.isEmpty() && !next.startsWith("-")) {
                        return next;
                    }
                }
            }
        }
        // Multi-región: -i region:archivo
        for (int i = 0; i < args.length - 1; i++) {
            String arg = args[i];
            if ("-i".equals(arg) || "--include".equals(arg) || "--image".equals(arg)) {
                String value = args[i + 1];
                if (value == null) continue;
                String path = null;
                int colon = value.indexOf(':');
                if (colon >= 0 && colon + 1 < value.length()) {
                    path = value.substring(colon + 1);
                } else if (colon < 0 && !value.isEmpty()) {
                    path = value;
                }
                if (path != null && !path.isEmpty() && !"-".equals(path)) {
                    return path;
                }
            }
        }
        return null;
    }
}
