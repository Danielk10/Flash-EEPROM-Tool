package com.diamon.curso.utils;

import java.util.Locale;

/**
 * Conversiones de ancho fijo (8/16/32 bits) con orden de bytes explícito,
 * usadas por el editor hexadecimal.
 */
public final class HexEndianUtils {

    private HexEndianUtils() {
    }

    public static long bytesToLong(byte[] bytes, boolean littleEndian) {
        long value = 0L;
        if (littleEndian) {
            for (int i = bytes.length - 1; i >= 0; i--) {
                value = (value << 8) | (bytes[i] & 0xFFL);
            }
        } else {
            for (byte b : bytes) {
                value = (value << 8) | (b & 0xFFL);
            }
        }
        return value;
    }

    public static byte[] longToBytes(long value, boolean littleEndian, int width) {
        if (width != 1 && width != 2 && width != 4) {
            throw new IllegalArgumentException("Unsupported width: " + width);
        }
        byte[] out = new byte[width];
        for (int i = 0; i < width; i++) {
            int shift = (littleEndian ? i : width - 1 - i) * 8;
            out[i] = (byte) ((value >> shift) & 0xFFL);
        }
        return out;
    }

    public static long maxValueForWidth(int width) {
        switch (width) {
            case 1:
                return 0xFFL;
            case 2:
                return 0xFFFFL;
            case 4:
                return 0xFFFFFFFFL;
            default:
                throw new IllegalArgumentException("Unsupported width: " + width);
        }
    }

    public static String formatHexWidth(long value, int width) {
        int digits = width * 2;
        return String.format(Locale.US, "%0" + digits + "X", value);
    }

    public static long parseHex(String raw) {
        if (raw == null) {
            throw new NumberFormatException("Empty value");
        }
        String clean = raw.trim()
                .replace("0x", "")
                .replace("0X", "")
                .replace(" ", "");
        if (clean.isEmpty()) {
            throw new NumberFormatException("Empty value");
        }
        long value = Long.parseLong(clean, 16);
        if (value < 0) {
            throw new NumberFormatException("Negative value");
        }
        return value;
    }
}
