package com.diamon.curso.core;

import java.io.File;
import java.util.Locale;

/** Lista cerrada de herramientas I2C. Cada una necesita su propio protocolo USB. */
public enum EepromTool {
    CH341A("ch341eeprom", 0x1a86, 0x5512),
    CH347T("ch347eeprom", 0x1a86, 0x55db),
    FT232H("ft232heeprom", 0x0403, 0x6014);

    public final String command;
    public final String library;
    private final int vid;
    private final int pid;

    EepromTool(String command, int vid, int pid) {
        this.command = command;
        this.library = "lib" + command + ".so";
        this.vid = vid;
        this.pid = pid;
    }

    public boolean matches(int vendor, int product) {
        return vendor == vid && product == pid;
    }

    public static EepromTool fromCommand(String token) {
        if (token == null || token.isEmpty()) return null;
        String base = new File(token).getName().toLowerCase(Locale.US);
        for (EepromTool tool : values()) {
            if (base.equals(tool.command) || base.equals(tool.command + "_bin")
                    || base.equals(tool.library)) return tool;
        }
        return null;
    }
}
