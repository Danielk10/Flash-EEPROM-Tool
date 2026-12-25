package com.diamon.curso.core.backend;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationType;

import java.util.List;

/** Parámetros del puerto USB serie que la app abre para cada invocación. */
public final class SerialOptions {
    private SerialOptions() {}

    static String value(List<String> args, String key) {
        for (int i = 0; i < args.size(); i++) {
            String token = args.get(i);
            if (key.equals(token) && i + 1 < args.size()) return args.get(i + 1);
            if (key.length() == 2 && token.startsWith(key) && token.length() > 2) return token.substring(2);
        }
        return null;
    }

    public static boolean offline(OperationRequest req) {
        if (req.operationType != OperationType.CUSTOM) return false;
        List<String> args = req.customArgs;
        if (CapabilityRegistry.ENGINE_MINIPRO.equals(req.engineId)) return !MiniproBackend.requiresUsb(req, args);
        if (CapabilityRegistry.ENGINE_ESPFLASHER.equals(req.engineId)) {
            return args.contains("--validate-map") || args.contains("--help") || args.contains("-h")
                    || args.contains("-V") || args.contains("--version");
        }
        return CapabilityRegistry.ENGINE_AVRDUDE.equals(req.engineId)
                && ("dryrun".equalsIgnoreCase(value(args, "-c")) || args.contains("-?") || args.contains("--help") || "?".equals(value(args, "-p"))
                || "?".equals(value(args, "-c")));
    }

    /** La app administra el puerto. Acepta el argumento nativo y sustituye su valor por el PTY actual. */
    static List<String> withPort(List<String> args, String key, String port) {
        List<String> result = new java.util.ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (arg.equals(key)) {
                if (++i >= args.size()) throw new IllegalArgumentException(key);
            } else if (!(key.length() == 2 && arg.startsWith(key)) && !arg.startsWith(key + "=")) {
                result.add(arg);
            }
        }
        result.add(key);
        result.add(port);
        return result;
    }

    /** Cero indica que el motor usa libusb o no necesita transporte. */
    public static int baud(OperationRequest req) {
        if (offline(req)) return 0;
        if (CapabilityRegistry.ENGINE_ESPFLASHER.equals(req.engineId)) {
            return readBaud(req.customArgs, "--baud", 115200);
        }
        if (CapabilityRegistry.ENGINE_AVRDUDE.equals(req.engineId)) {
            String programmer = AvrdudeBackend.resolveProgrammerId(req);
            if (AvrdudeBackend.isSerialAvrProgrammer(programmer)) {
                return readBaud(req.customArgs, "-b", "stk500v1".equalsIgnoreCase(programmer) ? 19200 : 115200);
            }
        }
        return 0;
    }

    private static int readBaud(List<String> args, String key, int fallback) {
        String option = value(args, key);
        int baud = option == null ? fallback : Integer.parseInt(option);
        if (baud <= 0) throw new IllegalArgumentException(key);
        return baud;
    }
}
