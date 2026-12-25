package com.diamon.curso.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Almacenamiento privado por chip. Leer o borrar el simulador nunca modifica la ROM de origen. */
public enum FlashromDummy {
    VARIABLE("VARIABLE_SIZE", 16384, null),
    WINBOND("W25Q128FV", 16384, "W25Q128.V"),
    MACRONIX("MX25L6436", 8192, "MX25L6405D"),
    SST32("SST25VF032B", 4096, null),
    SST4("SST25VF040.REMS", 512, "SST25VF040"),
    MICRON("M25P10.RES", 128, null),
    SPANSION("S25FL128L", 16384, null);

    private final String emulation;
    public final int bytes;
    private final String chip;

    FlashromDummy(String emulation, int kib, String chip) {
        this.emulation = emulation;
        this.bytes = kib * 1024;
        this.chip = chip;
    }

    public File image(File directory) {
        return image(directory, "dummy");
    }

    /** Imagen del chip virtual; el prefijo separa la copia activa de las pruebas del menú. */
    public File image(File directory, String prefix) {
        return new File(directory, prefix + "-" + emulation + ".bin");
    }

    public String label(File directory) {
        return label(directory, "dummy");
    }

    public String label(File directory, String prefix) {
        return (chip == null ? emulation : chip) + " (" + size(directory, prefix) / 1024 + " KiB)";
    }

    public long size(File directory) {
        return size(directory, "dummy");
    }

    public long size(File directory, String prefix) {
        long length = image(directory, prefix).length();
        return this == VARIABLE && length > 0 ? length : bytes;
    }

    public boolean accepts(long length) {
        return this == VARIABLE ? length > 0 && length <= Integer.MAX_VALUE && length % 1024 == 0
                : length == bytes;
    }

    /** Sustituye la imagen solo después de copiar y comprobar el archivo completo. */
    public void load(File directory, File source) throws IOException {
        load(directory, "dummy", source);
    }

    public void load(File directory, String prefix, File source) throws IOException {
        if (!accepts(source.length())) throw new IOException(source.getName());
        File temp = File.createTempFile("chip-", ".tmp", directory);
        try {
            try (FileInputStream in = new FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                out.getFD().sync();
            }
            if (temp.length() != source.length() || !accepts(temp.length())
                    || !temp.renameTo(image(directory, prefix))) throw new IOException(source.getName());
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    /** Patrón reproducible de las pruebas rápidas. Nunca se obtiene de la ROM activa. */
    public File sample(File directory) throws IOException {
        File file = new File(directory, "pattern-" + emulation + ".bin");
        if (file.isFile() && file.length() == bytes) return file;
        byte[] block = new byte[8192];
        for (int i = 0; i < block.length; i++) block[i] = (byte) i;
        try (FileOutputStream out = new FileOutputStream(file)) {
            for (int offset = 0; offset < bytes; offset += block.length) {
                out.write(block, 0, Math.min(block.length, bytes - offset));
            }
        }
        return file;
    }

    public String[] arguments(File directory, String operation, File file) {
        return arguments(directory, "dummy", operation, file);
    }

    public String[] arguments(File directory, String prefix, String operation, File file) {
        String programmer = "dummy:emulate=" + emulation
                + (this == VARIABLE ? ",size=" + size(directory, prefix) : "")
                + ",image=" + image(directory, prefix).getAbsolutePath();
        List<String> args = new ArrayList<>(Arrays.asList("-p", programmer));
        if (chip != null) {
            args.add("-c");
            args.add(chip);
        }
        if (!operation.isEmpty()) args.add(operation);
        if (file != null) args.add(file.getAbsolutePath());
        return args.toArray(new String[0]);
    }
}
