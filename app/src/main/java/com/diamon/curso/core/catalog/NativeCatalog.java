package com.diamon.curso.core.catalog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Los identificadores se entregan literalmente a -c (Flashrom) o -p (AVRDUDE). */
public final class NativeCatalog {
    private NativeCatalog() {}

    public static final class Entry {
        public final String id;
        public final String label;

        Entry(String id, String detail) {
            this.id = id;
            this.label = id + " · " + detail;
        }

        public boolean matches(String query) {
            return label.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
        }
    }

    /** -L ajusta los anchos a su base de chips y divide nombres compuestos en varias líneas. */
    public static List<Entry> flashrom(Reader output) throws IOException {
        BufferedReader reader = new BufferedReader(output);
        List<Entry> results = new ArrayList<>();
        int model = -1, test = -1, size = -1, bus = -1;
        String vendor = "", name = "", details = "";
        String line;
        while ((line = reader.readLine()) != null) {
            if (model < 0) {
                if (line.startsWith("Vendor ") && line.contains("Device")) {
                    model = line.indexOf("Device");
                    test = line.indexOf("Test");
                    size = line.indexOf("Size");
                    bus = line.indexOf("Type");
                    if (model < 1 || test <= model || size <= test || bus <= size) {
                        throw new IOException("flashrom -L");
                    }
                }
                continue;
            }
            if (line.startsWith("Supported programmers")) break;
            if (line.length() > bus && !line.substring(size, bus).trim().isEmpty()
                    && Character.isDigit(line.substring(size).trim().charAt(0))) {
                if (!name.isEmpty()) results.add(new Entry(name, vendor + " · " + details));
                vendor = line.substring(0, model).trim();
                name = line.substring(model, test).trim();
                details = line.substring(size, bus).trim() + " KiB · " + line.substring(bus).trim();
            } else if (!name.isEmpty() && !line.trim().isEmpty() && line.length() <= test) {
                vendor += line.substring(0, Math.min(line.length(), model)).trim();
                if (line.length() > model) name += line.substring(model).trim();
            }
        }
        if (!name.isEmpty()) results.add(new Entry(name, vendor + " · " + details));
        if (results.isEmpty()) throw new IOException("flashrom -L");
        return results;
    }

    /** MiniPro -a imprime en stdout los modelos entre estos dos diagnósticos de stderr. */
    public static List<String> miniProVariants(String output) {
        List<String> variants = new ArrayList<>();
        boolean listing = false;
        for (String raw : output.split("\r?\n")) {
            String line = raw.trim();
            if (line.startsWith("Autodetecting device (ID:")) {
                listing = true;
            } else if (listing && line.endsWith("device(s) found.")) {
                return variants;
            } else if (listing && !line.isEmpty() && !line.startsWith("Using ")
                    && !line.startsWith("Found ") && !line.contains(":") && !line.startsWith("-")) {
                String name = line.replace("(custom)", "").trim();
                if (!name.isEmpty() && !variants.contains(name)) variants.add(name);
            }
        }
        return java.util.Collections.emptyList();
    }

    private static final Pattern PART = Pattern.compile("^part(?:\\s.*)?$");
    private static final Pattern FIELD = Pattern.compile("^\\s+(desc|id)\\s*=\\s*\"([^\"]+)\"");

    /** Omite programadores y las plantillas internas cuyo ID comienza por punto. */
    public static List<Entry> avrdude(Reader config) throws IOException {
        BufferedReader reader = new BufferedReader(config);
        List<Entry> results = new ArrayList<>();
        String line, description = null;
        boolean part = false;
        while ((line = reader.readLine()) != null) {
            if (PART.matcher(line).matches()) {
                part = true;
                description = null;
            } else if (part) {
                Matcher field = FIELD.matcher(line);
                if (!field.find()) continue;
                if ("desc".equals(field.group(1))) {
                    description = field.group(2);
                } else {
                    String id = field.group(2);
                    if (!id.startsWith(".")) results.add(new Entry(id, description == null ? "AVR" : description));
                    part = false;
                }
            }
        }
        if (results.isEmpty()) throw new IOException("avrdude.conf");
        return results;
    }
}
