package com.diamon.curso.terminal;

import com.diamon.curso.core.EepromTool;
import com.diamon.curso.core.OperationType;

import java.io.File;
import java.util.Arrays;
import java.util.Locale;

/** Nombres y rutas que comparten la consola y el lanzador de herramientas nativas. */
public final class NativeCommand {
    private NativeCommand() {}

    public static OperationType shortcut(String command) {
        switch (command) {
            case "probe": return OperationType.PROBE;
            case "read": return OperationType.READ;
            case "write": return OperationType.WRITE;
            case "verify": return OperationType.VERIFY;
            case "erase": return OperationType.ERASE;
            default: return null;
        }
    }

    public static String engine(String token) {
        if (token == null) return null;
        EepromTool eeprom = EepromTool.fromCommand(token);
        if (eeprom != null) return eeprom.command;
        String name = new File(token).getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "flashrom": case "flashrom_bin": case "libflashrom_bin.so": return "flashrom";
            case "minipro": case "minipro_bin": case "libminipro_bin.so": return "minipro";
            case "memtool": case "memtool_bin": case "libmemtool.so": return "memtool";
            case "avrdude": case "avrdude_bin": case "libavrdude_bin.so": return "avrdude";
            case "espflasher": case "espflasher_bin": case "libespflasher_bin.so": return "espflasher";
            case "ftdi_eeprom": case "libftdi_eeprom.so": return "ftdi_eeprom";
            case "python": case "python3": case "python3_bin": case "libpython3_bin.so": return "python3";
            default: return null;
        }
    }

    /** También expande rutas en -U flash:r:~/archivo:r, 0x1000:~/app.bin y sim:~/chip. */
    public static String[] expandPaths(File root, String[] args) {
        if (args == null) return new String[0];
        String[] expanded = Arrays.copyOf(args, args.length);
        for (int i = 0; i < expanded.length; i++) {
            String arg = expanded[i];
            if (arg == null) continue;
            if ("~".equals(arg)) expanded[i] = root.getAbsolutePath();
            else if (arg.startsWith("~/")) expanded[i] = new File(root, arg.substring(2)).getAbsolutePath();
            else expanded[i] = arg.replace(":~/", ":" + root.getAbsolutePath() + "/");
        }
        return expanded;
    }
}
