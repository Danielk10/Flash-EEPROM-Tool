package com.diamon.curso.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Utilidades para operaciones avanzadas de flashrom con layout y múltiples
 * archivos de región ({@code -l <layout> -i <region>:<file> ...}).
 */
public final class FlashromLayout {

    public static final String OP_READ = "-r";
    public static final String OP_WRITE = "-w";
    public static final String OP_VERIFY = "-v";
    public static final String OP_EXTRACT = "-x";

    private static final Pattern REGION_LINE =
            Pattern.compile("^\\s*([0-9a-fA-F]+)\\s*:\\s*([0-9a-fA-F]+)\\s+(\\S+)\\s*$");

    private FlashromLayout() {
    }

    public static final class Region {
        public final String name;
        public final long start;
        public final long end;

        public Region(String name, long start, long end) {
            this.name = name;
            this.start = start;
            this.end = end;
        }

        public long length() {
            return end - start + 1;
        }

        public String rangeLabel() {
            return String.format(Locale.US, "0x%08X - 0x%08X", start, end);
        }
    }

    /**
     * Lee un archivo de layout de flashrom con líneas "inicio:fin nombre".
     */
    public static List<Region> parse(File layoutFile) throws IOException {
        if (layoutFile == null || !layoutFile.exists() || !layoutFile.isFile()) {
            throw new IOException("Layout file not found");
        }
        List<Region> regions = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(layoutFile), StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
                    continue;
                }
                Matcher matcher = REGION_LINE.matcher(trimmed);
                if (!matcher.matches()) {
                    throw new IOException("Invalid layout line " + lineNumber + ": " + trimmed);
                }
                long start;
                long end;
                try {
                    start = Long.parseLong(matcher.group(1), 16);
                    end = Long.parseLong(matcher.group(2), 16);
                } catch (NumberFormatException e) {
                    throw new IOException("Invalid layout range on line " + lineNumber);
                }
                if (start > end) {
                    throw new IOException("Invalid layout range on line " + lineNumber
                            + ": start > end");
                }
                String name = matcher.group(3);
                if (names.contains(name)) {
                    throw new IOException("Duplicate region on line " + lineNumber + ": " + name);
                }
                names.add(name);
                regions.add(new Region(name, start, end));
            }
        }
        if (regions.isEmpty()) {
            throw new IOException("Layout file contains no regions");
        }
        return regions;
    }

    /**
     * Construye los argumentos completos para flashrom con múltiples regiones.
     */
    public static List<String> buildRegionArgs(String programmer, String layoutFile,
                                               String operation, Map<String, String> regionFiles) {
        List<String> args = new ArrayList<>();
        if (programmer != null && !programmer.trim().isEmpty()) {
            args.add("-p");
            args.add(programmer.trim());
        }
        if (layoutFile != null && !layoutFile.trim().isEmpty()) {
            args.add("-l");
            args.add(layoutFile.trim());
        }
        if (regionFiles != null) {
            for (Map.Entry<String, String> entry : regionFiles.entrySet()) {
                if (entry.getKey() == null || entry.getKey().trim().isEmpty()) continue;
                if (entry.getValue() == null || entry.getValue().trim().isEmpty()) continue;
                args.add("-i");
                args.add(entry.getKey().trim() + ":" + entry.getValue().trim());
            }
        }
        args.add(operation);
        return args;
    }

    /**
     * Devuelve los archivos de salida que una invocación de flashrom va a
     * escribir cuando es una lectura ({@code -r}) o extracción ({@code -x}).
     *
     * <p>Contempla tanto {@code -r archivo.bin} como las lecturas avanzadas
     * con layout: {@code -r -l layout.txt -i r1:uno.bin -i r2:dos.bin}, y la
     * extracción de regiones {@code -x -l layout.txt}.</p>
     */
    public static List<File> findReadOutputs(String[] args, File workDir) {
        List<File> outputs = new ArrayList<>();
        if (args == null || args.length == 0) {
            return outputs;
        }
        boolean isRead = false;
        boolean isExtract = false;
        String singleReadFile = null;
        Map<String, String> includedOutputs = new LinkedHashMap<>();
        String layoutFile = null;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg == null) continue;
            if ("-r".equals(arg) || "--read".equals(arg)) {
                isRead = true;
                if (i + 1 < args.length) {
                    String candidate = args[i + 1];
                    if (candidate != null && !candidate.startsWith("-") && !candidate.isEmpty()) {
                        singleReadFile = candidate;
                    }
                }
            } else if ("-x".equals(arg) || "--extract".equals(arg)) {
                isExtract = true;
            } else if ("-l".equals(arg) || "--layout".equals(arg)) {
                if (i + 1 < args.length) {
                    layoutFile = args[i + 1];
                }
            } else if ("-i".equals(arg) || "--include".equals(arg) || "--image".equals(arg)) {
                if (i + 1 < args.length && args[i + 1] != null) {
                    String spec = args[i + 1];
                    int colon = spec.indexOf(':');
                    if (colon > 0 && colon + 1 < spec.length()) {
                        String region = spec.substring(0, colon);
                        String file = spec.substring(colon + 1);
                        if (!region.isEmpty() && !file.isEmpty()) {
                            includedOutputs.put(region, file);
                        }
                    }
                }
            }
        }

        File base = workDir != null ? workDir : new File(".");
        if (isRead) {
            if (!includedOutputs.isEmpty()) {
                for (String file : includedOutputs.values()) {
                    outputs.add(resolve(base, file));
                }
            } else if (singleReadFile != null && !"-".equals(singleReadFile)) {
                outputs.add(resolve(base, singleReadFile));
            }
        }
        if (isExtract) {
            if (!includedOutputs.isEmpty()) {
                for (String file : includedOutputs.values()) {
                    outputs.add(resolve(base, file));
                }
            } else if (layoutFile != null) {
                File layout = resolve(base, layoutFile);
                try {
                    for (Region region : parse(layout)) {
                        outputs.add(new File(base, region.name));
                    }
                } catch (IOException ignored) {
                }
            }
        }
        return outputs;
    }

    private static File resolve(File base, String path) {
        File file = new File(path);
        return file.isAbsolute() ? file : new File(base, path);
    }
}
