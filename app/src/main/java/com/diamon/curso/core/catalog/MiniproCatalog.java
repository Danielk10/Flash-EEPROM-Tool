package com.diamon.curso.core.catalog;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parser por flujo (O(1) RAM) para los catálogos XML de MiniPro ({@code infoic.xml}
 * y {@code logicic.xml}). Tolera comentarios de MiniPro con {@code --} interno,
 * rechaza XML truncados, no expande DTD/entidades externas y evita invocar
 * {@code minipro -L} interactivo cuando no hay programador conectado.
 */
public final class MiniproCatalog {

    public static final String DB_TL866A = "INFOIC";
    public static final String DB_TL866II = "INFOIC2PLUS";
    public static final String DB_T76 = "INFOICT76";
    public static final String DB_LOGIC = "LOGIC";

    public static final class ChipInfo {
        public final String name;
        public final String manufacturer;
        public final String database;
        public final int typeCode;
        public final String typeLabel;
        public final long codeMemoryBytes;
        public final long dataMemoryBytes;
        public final int pageSize;
        public final int pinCount;
        public final String packageName;
        public final String adapterHint;
        public final String pin1Note;
        public final boolean requiresExternalAlgorithm;

        public ChipInfo(String name, String manufacturer, String database,
                        int typeCode, long codeMemoryBytes, long dataMemoryBytes,
                        int pageSize, int pinCount, String packageName,
                        String adapterHint, String pin1Note,
                        boolean requiresExternalAlgorithm) {
            this.name = name;
            this.manufacturer = manufacturer;
            this.database = database;
            this.typeCode = typeCode;
            this.typeLabel = chipTypeLabel(typeCode);
            this.codeMemoryBytes = codeMemoryBytes;
            this.dataMemoryBytes = dataMemoryBytes;
            this.pageSize = pageSize;
            this.pinCount = pinCount;
            this.packageName = packageName;
            this.adapterHint = adapterHint;
            this.pin1Note = pin1Note;
            this.requiresExternalAlgorithm = requiresExternalAlgorithm;
        }

        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(name).append(" · ").append(typeLabel);
            if (codeMemoryBytes > 0L) {
                sb.append(" · ").append(formatBytes(codeMemoryBytes));
            }
            if (dataMemoryBytes > 0L) {
                sb.append(" (+").append(formatBytes(dataMemoryBytes)).append(" data)");
            }
            if (pinCount > 0) {
                sb.append(" · ").append(pinCount).append("p");
            }
            if (!packageName.isEmpty()) {
                sb.append(" · ").append(packageName);
            }
            return sb.toString();
        }
    }

    private MiniproCatalog() {
    }

    /** Resuelve la base de datos XML correspondiente al modelo de programador MiniPro. */
    public static String databaseForProgrammer(String programmerModel) {
        if (programmerModel == null) return DB_TL866II;
        String upper = programmerModel.trim().toUpperCase(Locale.US);
        if (upper.equals("TL866A") || upper.equals("TL866CS")) {
            return DB_TL866A;
        }
        if (upper.equals("T76")) {
            return DB_T76;
        }
        return DB_TL866II; // TL866II+, T48, T56
    }

    /**
     * Indica si el programador necesita el archivo externo {@code algorithm.xml}
     * (T56 y T76 cargan bitstreams FPGA desde {@code algorithm.xml}).
     */
    public static boolean programmerNeedsAlgorithmXml(String programmerModel) {
        if (programmerModel == null) return false;
        String upper = programmerModel.trim().toUpperCase(Locale.US);
        return upper.equals("T56") || upper.equals("T76");
    }

    /** Busca chips en {@code infoic.xml} por flujo SAX sin cargar el XML en DOM. */
    public static List<ChipInfo> searchInfoIc(File infoicXml, String programmerModel,
                                              String query, int maxResults) throws IOException {
        if (infoicXml == null || !infoicXml.isFile()) {
            return Collections.emptyList();
        }
        try (InputStream in = new FileInputStream(infoicXml)) {
            return searchInfoIc(in, programmerModel, query, maxResults);
        }
    }

    public static List<ChipInfo> searchInfoIc(InputStream xmlStream, String programmerModel,
                                              String query, int maxResults) throws IOException {
        if (xmlStream == null) return Collections.emptyList();
        final String targetDb = databaseForProgrammer(programmerModel);
        final boolean progNeedsAlgo = programmerNeedsAlgorithmXml(programmerModel);
        final String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
        final int limit = maxResults > 0 ? maxResults : 50;
        final List<ChipInfo> results = new ArrayList<>();

        final String[] currentDb = { "" };
        final String[] currentManufacturer = { "" };

        streamXmlTags(xmlStream, "infoic", (tagName, attrs) -> {
            if ("database".equalsIgnoreCase(tagName)) {
                currentDb[0] = safeAttr(attrs, "type");
            } else if ("manufacturer".equalsIgnoreCase(tagName) || "custom".equalsIgnoreCase(tagName)) {
                currentManufacturer[0] = safeAttr(attrs, "name");
            } else if ("ic".equalsIgnoreCase(tagName)) {
                if (!targetDb.isEmpty() && !targetDb.equalsIgnoreCase(currentDb[0])) {
                    return true;
                }
                String rawNames = safeAttr(attrs, "name");
                if (rawNames.isEmpty()) return true;

                int typeCode = parseIntHexOrDec(safeAttr(attrs, "type"), 1);
                long codeSize = parseLongHexOrDec(safeAttr(attrs, "code_memory_size"), 0L);
                long dataSize = parseLongHexOrDec(safeAttr(attrs, "data_memory_size"), 0L);
                int pageSize = parseIntHexOrDec(safeAttr(attrs, "page_size"), 0);
                long pkgDetails = parseLongHexOrDec(safeAttr(attrs, "package_details"), 0L);
                int pins = (int) ((pkgDetails >>> 24) & 0xFFL);

                for (String part : rawNames.split(",")) {
                    String chipName = part.trim();
                    if (chipName.isEmpty()) continue;
                    if (!needle.isEmpty()
                            && !chipName.toLowerCase(Locale.US).contains(needle)
                            && !currentManufacturer[0].toLowerCase(Locale.US).contains(needle)) {
                        continue;
                    }
                    String pkgName = extractPackageFromName(chipName, pins);
                    String adapter = inferAdapterHint(pkgName, pins);
                    String pin1 = "Align Pin 1 toward ZIF lever (top-left of socket)";
                    boolean needsAlgo = progNeedsAlgo || typeCode == 6 || typeCode == 7;
                    results.add(new ChipInfo(
                            chipName, currentManufacturer[0], currentDb[0],
                            typeCode, codeSize, dataSize, pageSize, pins,
                            pkgName, adapter, pin1, needsAlgo));
                    if (results.size() >= limit) {
                        return false;
                    }
                }
            }
            return true;
        });
        return results;
    }

    /** Busca integrados lógicos (74xx / 40xx) en {@code logicic.xml} por flujo. */
    public static List<ChipInfo> searchLogicIc(InputStream xmlStream, String query, int maxResults) throws IOException {
        if (xmlStream == null) return Collections.emptyList();
        final String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
        final int limit = maxResults > 0 ? maxResults : 50;
        final List<ChipInfo> results = new ArrayList<>();

        streamXmlTags(xmlStream, "logicic", (tagName, attrs) -> {
            if (!"ic".equalsIgnoreCase(tagName)) return true;
            String name = safeAttr(attrs, "name");
            if (name.isEmpty()) return true;
            if (!needle.isEmpty() && !name.toLowerCase(Locale.US).contains(needle)) return true;
            int pins = parseIntHexOrDec(safeAttr(attrs, "pins"), 14);
            String voltage = safeAttr(attrs, "voltage");
            results.add(new ChipInfo(
                    name, "Logic IC", DB_LOGIC, 5, 0L, 0L, 0, pins,
                    "DIP" + pins + (voltage.isEmpty() ? "" : " (" + voltage + ")"),
                    "Direct ZIF socket",
                    "Align Pin 1 toward ZIF lever (bottom-aligned for DIP" + pins + ")",
                    false));
            return results.size() < limit;
        });
        return results;
    }

    private interface TagVisitor {
        /** Devuelve false para detener la exploración tempranamente tras alcanzar el límite. */
        boolean onOpenTag(String tagName, Map<String, String> attrs);
    }

    /**
     * Lector ligero por flujo de etiquetas XML con detección de truncamiento
     * y soporte para comentarios con {@code --} interno (presentes en el
     * {@code infoic.xml} oficial de MiniPro).
     */
    private static void streamXmlTags(InputStream xmlStream, String expectedRoot, TagVisitor visitor) throws IOException {
        Reader reader = new InputStreamReader(new BufferedInputStream(xmlStream, 32768), StandardCharsets.UTF_8);
        StringBuilder tagBuf = new StringBuilder(256);
        boolean seenRootOpen = false;
        boolean seenRootClose = false;
        boolean stoppedEarly = false;

        int ch;
        while ((ch = reader.read()) != -1) {
            if (ch != '<') continue;
            int next = reader.read();
            if (next == -1) {
                throw new IOException("Truncated XML tag at EOF");
            }
            if (next == '!') {
                // Comentario <!-- ... --> (permite '--' dentro del comentario)
                int c1 = reader.read();
                int c2 = reader.read();
                if (c1 == '-' && c2 == '-') {
                    int prev2 = -1, prev1 = -1, cur;
                    boolean closed = false;
                    while ((cur = reader.read()) != -1) {
                        if (prev2 == '-' && prev1 == '-' && cur == '>') {
                            closed = true;
                            break;
                        }
                        prev2 = prev1;
                        prev1 = cur;
                    }
                    if (!closed) {
                        throw new IOException("Unterminated XML comment");
                    }
                } else {
                    // Saltar declaración hasta '>'
                    while ((ch = reader.read()) != -1 && ch != '>') {}
                    if (ch != '>') throw new IOException("Truncated XML declaration");
                }
                continue;
            }
            if (next == '?') {
                int prev = -1, cur;
                boolean closed = false;
                while ((cur = reader.read()) != -1) {
                    if (prev == '?' && cur == '>') {
                        closed = true;
                        break;
                    }
                    prev = cur;
                }
                if (!closed) throw new IOException("Unterminated XML processing instruction");
                continue;
            }

            tagBuf.setLength(0);
            tagBuf.append((char) next);
            boolean inQuote = false;
            char quoteChar = 0;
            boolean tagClosed = false;
            while ((ch = reader.read()) != -1) {
                if (inQuote) {
                    if (ch == quoteChar) inQuote = false;
                    tagBuf.append((char) ch);
                } else {
                    if (ch == '"' || ch == '\'') {
                        inQuote = true;
                        quoteChar = (char) ch;
                        tagBuf.append((char) ch);
                    } else if (ch == '>') {
                        tagClosed = true;
                        break;
                    } else {
                        tagBuf.append((char) ch);
                    }
                }
            }
            if (!tagClosed) {
                throw new IOException("Truncated XML tag: <" + tagBuf);
            }

            String rawTag = tagBuf.toString().trim();
            if (rawTag.isEmpty()) continue;
            if (rawTag.startsWith("/")) {
                String closeName = rawTag.substring(1).trim();
                if (expectedRoot.equalsIgnoreCase(closeName)) {
                    seenRootClose = true;
                }
                continue;
            }
            if (rawTag.endsWith("/")) {
                rawTag = rawTag.substring(0, rawTag.length() - 1).trim();
            }
            int sp = findFirstWhitespace(rawTag);
            String tagName = (sp < 0) ? rawTag : rawTag.substring(0, sp);
            if (expectedRoot.equalsIgnoreCase(tagName)) {
                seenRootOpen = true;
            }
            Map<String, String> attrs = (sp < 0) ? Collections.emptyMap() : parseAttributes(rawTag, sp + 1);
            if (!visitor.onOpenTag(tagName, attrs)) {
                stoppedEarly = true;
                break;
            }
        }
        if (!stoppedEarly && (!seenRootOpen || !seenRootClose)) {
            throw new IOException("Incomplete or truncated MiniPro XML (missing <" + expectedRoot + "> closure)");
        }
    }

    private static int findFirstWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }

    private static Map<String, String> parseAttributes(String tag, int start) {
        Map<String, String> map = new HashMap<>();
        int i = start;
        int n = tag.length();
        while (i < n) {
            while (i < n && Character.isWhitespace(tag.charAt(i))) i++;
            if (i >= n) break;
            int nameStart = i;
            while (i < n && tag.charAt(i) != '=' && !Character.isWhitespace(tag.charAt(i))) i++;
            String name = tag.substring(nameStart, i).trim();
            while (i < n && Character.isWhitespace(tag.charAt(i))) i++;
            if (i >= n || tag.charAt(i) != '=') continue;
            i++; // '='
            while (i < n && Character.isWhitespace(tag.charAt(i))) i++;
            if (i >= n) break;
            char q = tag.charAt(i);
            String val;
            if (q == '"' || q == '\'') {
                i++;
                int valStart = i;
                while (i < n && tag.charAt(i) != q) i++;
                val = unescapeXml(tag.substring(valStart, i));
                if (i < n) i++;
            } else {
                int valStart = i;
                while (i < n && !Character.isWhitespace(tag.charAt(i))) i++;
                val = tag.substring(valStart, i);
            }
            if (!name.isEmpty()) {
                map.put(name, val);
            }
        }
        return map;
    }

    private static String unescapeXml(String v) {
        if (v.indexOf('&') < 0) return v;
        return v.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'");
    }

    private static String safeAttr(Map<String, String> attrs, String name) {
        String v = attrs.get(name);
        return v != null ? v.trim() : "";
    }

    private static int parseIntHexOrDec(String raw, int fallback) {
        return (int) parseLongHexOrDec(raw, fallback);
    }

    private static long parseLongHexOrDec(String raw, long fallback) {
        if (raw == null || raw.isEmpty()) return fallback;
        try {
            if (raw.startsWith("0x") || raw.startsWith("0X")) {
                return Long.parseLong(raw.substring(2), 16);
            }
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String extractPackageFromName(String chipName, int pins) {
        int at = chipName.indexOf('@');
        if (at >= 0 && at + 1 < chipName.length()) {
            return chipName.substring(at + 1);
        }
        return pins > 0 ? "DIP" + pins : "ZIF";
    }

    private static String inferAdapterHint(String pkg, int pins) {
        String upper = pkg.toUpperCase(Locale.US);
        if (upper.startsWith("DIP")) {
            return "Direct ZIF socket (" + pkg + ")";
        }
        if (upper.contains("SOIC") || upper.contains("SOP")) {
            return pkg + " to DIP adapter";
        }
        if (upper.contains("WSON") || upper.contains("QFN") || upper.contains("TSSOP")
                || upper.contains("TSOP") || upper.contains("PLCC") || upper.contains("BGA")) {
            return pkg + " adapter required";
        }
        return pins > 0 ? "ZIF / " + pins + "-pin adapter" : "Check datasheet socket/adapter";
    }

    public static String chipTypeLabel(int typeCode) {
        switch (typeCode) {
            case 1: return "EEPROM/Flash";
            case 2: return "MCU/MPU";
            case 3: return "PLD/CPLD";
            case 4: return "SRAM";
            case 5: return "Logic IC";
            case 6: return "NAND";
            case 7: return "eMMC";
            case 8: return "VGA/HDMI";
            default: return "IC";
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L) return (bytes / (1024L * 1024L)) + " MiB";
        if (bytes >= 1024L) return (bytes / 1024L) + " KiB";
        return bytes + " B";
    }
}
