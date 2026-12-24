package com.diamon.curso.core;

import java.io.File;
import java.util.Locale;

/**
 * Lista cerrada de herramientas I2C 24Cxx / 24LC1025.
 * Cada binario soporta su familia de adaptadores USB (CH341A, CH347T/F, FTDI MPSSE).
 */
public enum EepromTool {
    CH341A("ch341eeprom", new int[][]{{0x1a86, 0x5512}}),
    CH347T("ch347eeprom", new int[][]{{0x1a86, 0x55db}, {0x1a86, 0x55de}}),
    FT232H("ft232heeprom", new int[][]{{0x0403, 0x6014}, {0x0403, 0x6010}, {0x0403, 0x6011}});

    public final String command;
    public final String library;
    private final int[][] supportedVidPids;

    EepromTool(String command, int[][] supportedVidPids) {
        this.command = command;
        this.library = "lib" + command + ".so";
        this.supportedVidPids = supportedVidPids;
    }

    public boolean matches(int vendor, int product) {
        for (int[] pair : supportedVidPids) {
            if (pair[0] == vendor && pair[1] == product) {
                return true;
            }
        }
        return false;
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
