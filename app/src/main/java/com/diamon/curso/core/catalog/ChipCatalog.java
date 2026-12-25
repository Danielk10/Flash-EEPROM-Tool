package com.diamon.curso.core.catalog;

import com.diamon.curso.core.MemoryFamily;
import com.diamon.curso.core.SupportLevel;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Catálogo unificado de componentes versionado en {@code assets/catalog/chips_catalog.json}.
 *
 * <p>Permite buscar sin distinguir mayúsculas, aceptar alias verificados,
 * filtrar por familia, fabricante, capacidad y encapsulado, y consultar
 * geometría, tensiones, notas de pin 1, regiones AVR/ESP/NAND y el motor
 * correspondiente para cada operación.</p>
 */
public final class ChipCatalog {

    public static final String ASSET_PATH = "catalog/chips_catalog.json";
    private static final String PREFS_NAME = "chip_catalog_prefs";
    private static final String KEY_RECENTS_PREFIX = "recents_";
    private static final int MAX_RECENTS = 12;

    public static final class EngineBinding {
        public final String engineId;
        public final String nativeId;
        public final Set<String> enabledOperations;
        public final SupportLevel supportLevel;

        public EngineBinding(String engineId, String nativeId, Set<String> enabledOperations, SupportLevel supportLevel) {
            this.engineId = engineId;
            this.nativeId = nativeId;
            this.enabledOperations = Collections.unmodifiableSet(new LinkedHashSet<>(enabledOperations));
            this.supportLevel = supportLevel;
        }
    }

    public static final class NandGeometry {
        public final int oobBytes;
        public final int pagesPerBlock;
        public final int blocksCount;
        public final String eccMode;
        public final String badBlockPolicy;

        public NandGeometry(int oobBytes, int pagesPerBlock, int blocksCount, String eccMode, String badBlockPolicy) {
            this.oobBytes = oobBytes;
            this.pagesPerBlock = pagesPerBlock;
            this.blocksCount = blocksCount;
            this.eccMode = eccMode;
            this.badBlockPolicy = badBlockPolicy;
        }
    }

    public static final class AvrMetadata {
        public final String avrdudePart;
        public final String signatureHex;
        public final long flashBytes;
        public final long eepromBytes;
        public final List<String> regions;

        public AvrMetadata(String avrdudePart, String signatureHex, long flashBytes, long eepromBytes, List<String> regions) {
            this.avrdudePart = avrdudePart;
            this.signatureHex = signatureHex;
            this.flashBytes = flashBytes;
            this.eepromBytes = eepromBytes;
            this.regions = Collections.unmodifiableList(new ArrayList<>(regions));
        }
    }

    public static final class EspMetadata {
        public final String espChip;
        public final int defaultBaud;
        public final int flashAlignment;
        public final String defaultOffsetHex;

        public EspMetadata(String espChip, int defaultBaud, int flashAlignment, String defaultOffsetHex) {
            this.espChip = espChip;
            this.defaultBaud = defaultBaud;
            this.flashAlignment = flashAlignment;
            this.defaultOffsetHex = defaultOffsetHex;
        }
    }

    public static final class ChipProfile {
        public final String id;
        public final String manufacturer;
        public final String model;
        public final String revision;
        public final List<String> aliases;
        public final MemoryFamily family;
        public final String datasheet;
        public final String reviewedDate;
        public final long capacityBytes;
        public final long altCapacityBytes;
        public final int wordWidthBits;
        public final int pageBytes;
        public final int altPageBytes;
        public final long eraseBlockBytes;
        public final int addressBytes;
        public final long bankBytes;
        public final int bankBitInAddress7;
        public final int baseAddress7;
        public final List<String> selectablePins;
        public final List<String> writeProtectPins;
        public final int writeCycleMs;
        public final int minVoltageMv;
        public final int maxVoltageMv;
        public final int maxFreqKhz;
        public final String packageType;
        public final String adapterRequired;
        public final String pin1Note;
        public final int erasedValue;
        public final NandGeometry nand;
        public final AvrMetadata avr;
        public final EspMetadata esp;
        public final Map<String, EngineBinding> engines;

        ChipProfile(Map<String, Object> obj) throws IOException {
            this.id = reqStr(obj, "id");
            this.manufacturer = optStr(obj, "manufacturer", "");
            this.model = reqStr(obj, "model");
            this.revision = optStr(obj, "revision", "");
            this.aliases = Collections.unmodifiableList(readStringList(obj.get("aliases")));
            this.family = MemoryFamily.fromId(reqStr(obj, "family"));
            this.datasheet = optStr(obj, "datasheet", "");
            this.reviewedDate = optStr(obj, "reviewedDate", "");
            this.capacityBytes = optLong(obj, "capacityBytes", 0L);
            this.altCapacityBytes = optLong(obj, "altCapacityBytes", 0L);
            this.wordWidthBits = optInt(obj, "wordWidthBits", 8);
            this.pageBytes = optInt(obj, "pageBytes", 1);
            this.altPageBytes = optInt(obj, "altPageBytes", 0);
            this.eraseBlockBytes = optLong(obj, "eraseBlockBytes", capacityBytes);
            this.addressBytes = optInt(obj, "addressBytes", 1);
            this.bankBytes = optLong(obj, "bankBytes", capacityBytes);
            this.bankBitInAddress7 = optInt(obj, "bankBitInAddress7", -1);
            this.baseAddress7 = optInt(obj, "baseAddress7", 0x50);
            this.selectablePins = Collections.unmodifiableList(readStringList(obj.get("selectablePins")));
            this.writeProtectPins = Collections.unmodifiableList(readStringList(obj.get("writeProtectPins")));
            this.writeCycleMs = optInt(obj, "writeCycleMs", 5);
            this.minVoltageMv = optInt(obj, "minVoltageMv", 0);
            this.maxVoltageMv = optInt(obj, "maxVoltageMv", 0);
            this.maxFreqKhz = optInt(obj, "maxFreqKhz", 0);
            this.packageType = optStr(obj, "packageType", "");
            this.adapterRequired = optStr(obj, "adapterRequired", "");
            this.pin1Note = optStr(obj, "pin1Note", "");
            this.erasedValue = optInt(obj, "erasedValue", 0xFF);

            Map<String, Object> nandObj = optMap(obj, "nand");
            if (nandObj != null) {
                this.nand = new NandGeometry(
                        optInt(nandObj, "oobBytes", 64),
                        optInt(nandObj, "pagesPerBlock", 64),
                        optInt(nandObj, "blocksCount", 1024),
                        optStr(nandObj, "eccMode", ""),
                        optStr(nandObj, "badBlockPolicy", ""));
            } else {
                this.nand = null;
            }

            Map<String, Object> avrObj = optMap(obj, "avr");
            if (avrObj != null) {
                this.avr = new AvrMetadata(
                        optStr(avrObj, "avrdudePart", ""),
                        optStr(avrObj, "signatureHex", ""),
                        optLong(avrObj, "flashBytes", capacityBytes),
                        optLong(avrObj, "eepromBytes", 0L),
                        readStringList(avrObj.get("regions")));
            } else {
                this.avr = null;
            }

            Map<String, Object> espObj = optMap(obj, "esp");
            if (espObj != null) {
                this.esp = new EspMetadata(
                        optStr(espObj, "espChip", ""),
                        optInt(espObj, "defaultBaud", 115200),
                        optInt(espObj, "flashAlignment", 4096),
                        optStr(espObj, "defaultOffsetHex", "0x0000"));
            } else {
                this.esp = null;
            }

            Map<String, EngineBinding> engMap = new LinkedHashMap<>();
            Map<String, Object> engObj = optMap(obj, "engines");
            if (engObj != null) {
                for (Map.Entry<String, Object> entry : engObj.entrySet()) {
                    if (!(entry.getValue() instanceof Map)) continue;
                    @SuppressWarnings("unchecked")
                    Map<String, Object> binding = (Map<String, Object>) entry.getValue();
                    String nativeId = reqStr(binding, "nativeId");
                    Set<String> ops = new LinkedHashSet<>(readStringList(binding.get("enabledOperations")));
                    SupportLevel level = parseSupportLevel(optStr(binding, "supportLevel", "experimental"));
                    engMap.put(entry.getKey(), new EngineBinding(entry.getKey(), nativeId, ops, level));
                }
            }
            this.engines = Collections.unmodifiableMap(engMap);
        }

        public EngineBinding getEngine(String engineId) {
            return engineId == null ? null : engines.get(engineId);
        }

        /** Calcula la dirección I2C de 7 bits para un desplazamiento dado. */
        public int computeI2cAddress7(long offset, int baseAddr7) {
            if (bankBitInAddress7 < 0 || bankBytes <= 0 || bankBytes >= capacityBytes) {
                return baseAddr7;
            }
            long bank = offset / bankBytes;
            return baseAddr7 | ((int) bank << bankBitInAddress7);
        }

        public String formatVoltageRange() {
            if (minVoltageMv <= 0 || maxVoltageMv <= 0) {
                return "";
            }
            return String.format(Locale.US, "%.2fV–%.2fV", minVoltageMv / 1000.0, maxVoltageMv / 1000.0);
        }

        public String formatCapacity() {
            if (capacityBytes >= 1024L * 1024L) {
                return String.format(Locale.US, "%d MiB", capacityBytes / (1024L * 1024L));
            }
            if (capacityBytes >= 1024L) {
                return String.format(Locale.US, "%d KiB", capacityBytes / 1024L);
            }
            return capacityBytes + " B";
        }

        public String summaryLine() {
            StringBuilder sb = new StringBuilder();
            sb.append(model).append(" · ").append(formatCapacity());
            if (family == MemoryFamily.I2C_EEPROM) {
                sb.append(String.format(Locale.US, " · 0x%02X", baseAddress7));
            } else if (wordWidthBits == 16 && family == MemoryFamily.MICROWIRE_EEPROM) {
                sb.append(" · x16");
            } else if (altPageBytes > 0) {
                sb.append(" · ").append(pageBytes).append("/").append(altPageBytes).append(" B");
            } else if (nand != null) {
                sb.append(" · +").append(nand.oobBytes).append("B OOB");
            }
            return sb.toString();
        }
    }

    private final int schemaVersion;
    private final String catalogVersion;
    private final List<ChipProfile> chips;
    private final Map<String, ChipProfile> byId;

    private static volatile ChipCatalog cachedInstance;

    private ChipCatalog(int schemaVersion, String catalogVersion, List<ChipProfile> chips) {
        this.schemaVersion = schemaVersion;
        this.catalogVersion = catalogVersion;
        this.chips = Collections.unmodifiableList(chips);
        Map<String, ChipProfile> map = new LinkedHashMap<>();
        for (ChipProfile chip : chips) {
            map.put(chip.id, chip);
        }
        this.byId = Collections.unmodifiableMap(map);
    }

    public static ChipCatalog loadFromAssets(Context context) throws IOException {
        if (cachedInstance != null) {
            return cachedInstance;
        }
        synchronized (ChipCatalog.class) {
            if (cachedInstance != null) {
                return cachedInstance;
            }
            try (InputStream in = context.getAssets().open(ASSET_PATH)) {
                cachedInstance = load(in);
                return cachedInstance;
            }
        }
    }

    public static ChipCatalog load(InputStream in) throws IOException {
        if (in == null) {
            throw new IOException("Catalog InputStream is null");
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        String json = new String(baos.toByteArray(), StandardCharsets.UTF_8);
        return parseJson(json);
    }

    @SuppressWarnings("unchecked")
    public static ChipCatalog parseJson(String json) throws IOException {
        Object parsed = new SimpleJsonParser(json).parse();
        if (!(parsed instanceof Map)) {
            throw new IOException("Chips catalog root must be a JSON object");
        }
        Map<String, Object> root = (Map<String, Object>) parsed;
        int schema = optInt(root, "schemaVersion", 1);
        String version = optStr(root, "catalogVersion", "2.0.0");
        Object chipsObj = root.get("chips");
        if (!(chipsObj instanceof List)) {
            throw new IOException("Missing 'chips' array in chips catalog JSON");
        }
        List<Object> arr = (List<Object>) chipsObj;
        List<ChipProfile> list = new ArrayList<>(arr.size());
        Set<String> seenIds = new LinkedHashSet<>();
        for (Object item : arr) {
            if (!(item instanceof Map)) continue;
            ChipProfile profile = new ChipProfile((Map<String, Object>) item);
            if (!seenIds.add(profile.id)) {
                throw new IOException("Duplicate chip catalog id: " + profile.id);
            }
            list.add(profile);
        }
        return new ChipCatalog(schema, version, list);
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public String getCatalogVersion() {
        return catalogVersion;
    }

    public List<ChipProfile> getAll() {
        return chips;
    }

    public ChipProfile findById(String id) {
        return id == null ? null : byId.get(id);
    }

    /** Busca coincidencia exacta por modelo o alias verificado (sin distinguir mayúsculas). */
    public ChipProfile findExact(String query, MemoryFamily familyFilter) {
        if (query == null || query.trim().isEmpty()) return null;
        String q = query.trim().toLowerCase(Locale.US);
        for (ChipProfile chip : chips) {
            if (familyFilter != null && chip.family != familyFilter) continue;
            if (chip.id.equalsIgnoreCase(q) || chip.model.equalsIgnoreCase(q)) {
                return chip;
            }
            for (String alias : chip.aliases) {
                if (alias.equalsIgnoreCase(q)) {
                    return chip;
                }
            }
            for (EngineBinding binding : chip.engines.values()) {
                if (binding.nativeId.equalsIgnoreCase(q)) {
                    return chip;
                }
            }
        }
        return null;
    }

    /** Búsqueda flexible por texto, familia, fabricante, capacidad exacta o encapsulado. */
    public List<ChipProfile> search(String query, MemoryFamily familyFilter,
                                    String manufacturerFilter, Long capacityFilterBytes,
                                    String packageFilter) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        String mfg = manufacturerFilter == null ? "" : manufacturerFilter.trim().toLowerCase(Locale.US);
        String pkg = packageFilter == null ? "" : packageFilter.trim().toLowerCase(Locale.US);
        List<ChipProfile> result = new ArrayList<>();
        for (ChipProfile chip : chips) {
            if (familyFilter != null && chip.family != familyFilter) continue;
            if (!mfg.isEmpty() && !chip.manufacturer.toLowerCase(Locale.US).contains(mfg)) continue;
            if (capacityFilterBytes != null && capacityFilterBytes > 0 && chip.capacityBytes != capacityFilterBytes) continue;
            if (!pkg.isEmpty() && !chip.packageType.toLowerCase(Locale.US).contains(pkg)) continue;
            if (q.isEmpty() || matchesQuery(chip, q)) {
                result.add(chip);
            }
        }
        return result;
    }

    public List<ChipProfile> getByFamily(MemoryFamily family) {
        return search(null, family, null, null, null);
    }

    public static void recordRecent(Context context, MemoryFamily family, String chipId) {
        if (context == null || family == null || chipId == null || chipId.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String key = KEY_RECENTS_PREFIX + family.id;
        List<String> current = getRecentIds(context, family);
        current.remove(chipId);
        current.add(0, chipId);
        while (current.size() > MAX_RECENTS) {
            current.remove(current.size() - 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < current.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(current.get(i));
        }
        prefs.edit().putString(key, sb.toString()).apply();
    }

    public static List<String> getRecentIds(Context context, MemoryFamily family) {
        List<String> out = new ArrayList<>();
        if (context == null || family == null) return out;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_RECENTS_PREFIX + family.id, "");
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String item : raw.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty() && !out.contains(trimmed)) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private static boolean matchesQuery(ChipProfile chip, String q) {
        if (chip.model.toLowerCase(Locale.US).contains(q)) return true;
        if (chip.manufacturer.toLowerCase(Locale.US).contains(q)) return true;
        if (chip.id.toLowerCase(Locale.US).contains(q)) return true;
        if (chip.datasheet.toLowerCase(Locale.US).contains(q)) return true;
        for (String alias : chip.aliases) {
            if (alias.toLowerCase(Locale.US).contains(q)) return true;
        }
        for (EngineBinding binding : chip.engines.values()) {
            if (binding.nativeId.toLowerCase(Locale.US).contains(q)) return true;
        }
        return false;
    }

    private static List<String> readStringList(Object raw) {
        List<String> list = new ArrayList<>();
        if (!(raw instanceof List)) return list;
        for (Object item : (List<?>) raw) {
            if (item != null) {
                String v = String.valueOf(item).trim();
                if (!v.isEmpty()) list.add(v);
            }
        }
        return list;
    }

    private static String reqStr(Map<String, Object> m, String k) throws IOException {
        Object v = m.get(k);
        if (v == null) throw new IOException("Missing required catalog field: " + k);
        return String.valueOf(v);
    }

    private static String optStr(Map<String, Object> m, String k, String def) {
        Object v = m.get(k);
        return v == null ? def : String.valueOf(v);
    }

    private static int optInt(Map<String, Object> m, String k, int def) {
        Object v = m.get(k);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) {
            try { return Integer.parseInt(((String) v).trim()); } catch (NumberFormatException ignored) {}
        }
        return def;
    }

    private static long optLong(Map<String, Object> m, String k, long def) {
        Object v = m.get(k);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) {
            try { return Long.parseLong(((String) v).trim()); } catch (NumberFormatException ignored) {}
        }
        return def;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> optMap(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return (v instanceof Map) ? (Map<String, Object>) v : null;
    }

    /** Parser JSON RFC 8259 puro Java sin dependencia de org.json (funciona en JVM y Android). */
    private static final class SimpleJsonParser {
        private final String s;
        private int pos;

        SimpleJsonParser(String s) {
            this.s = s != null ? s : "";
        }

        Object parse() throws IOException {
            skipWs();
            Object v = readValue();
            skipWs();
            if (pos != s.length()) throw new IOException("Trailing characters in JSON at " + pos);
            return v;
        }

        private Object readValue() throws IOException {
            skipWs();
            if (pos >= s.length()) throw new IOException("Unexpected EOF in JSON");
            char c = s.charAt(pos);
            if (c == '{') return readObject();
            if (c == '[') return readArray();
            if (c == '"') return readString();
            if (c == 't') { expect("true"); return Boolean.TRUE; }
            if (c == 'f') { expect("false"); return Boolean.FALSE; }
            if (c == 'n') { expect("null"); return null; }
            if (c == '-' || (c >= '0' && c <= '9')) return readNumber();
            throw new IOException("Unexpected JSON char '" + c + "' at " + pos);
        }

        private Map<String, Object> readObject() throws IOException {
            pos++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWs();
            if (pos < s.length() && s.charAt(pos) == '}') { pos++; return map; }
            while (true) {
                skipWs();
                if (pos >= s.length() || s.charAt(pos) != '"') throw new IOException("Expected string key at " + pos);
                String key = readString();
                skipWs();
                if (pos >= s.length() || s.charAt(pos) != ':') throw new IOException("Expected ':' at " + pos);
                pos++;
                Object val = readValue();
                map.put(key, val);
                skipWs();
                if (pos >= s.length()) throw new IOException("Unterminated JSON object");
                char sep = s.charAt(pos++);
                if (sep == '}') return map;
                if (sep != ',') throw new IOException("Expected ',' or '}' at " + (pos - 1));
            }
        }

        private List<Object> readArray() throws IOException {
            pos++; // '['
            List<Object> list = new ArrayList<>();
            skipWs();
            if (pos < s.length() && s.charAt(pos) == ']') { pos++; return list; }
            while (true) {
                list.add(readValue());
                skipWs();
                if (pos >= s.length()) throw new IOException("Unterminated JSON array");
                char sep = s.charAt(pos++);
                if (sep == ']') return list;
                if (sep != ',') throw new IOException("Expected ',' or ']' at " + (pos - 1));
            }
        }

        private String readString() throws IOException {
            pos++; // '"'
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= s.length()) throw new IOException("Unterminated escape in JSON string");
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 > s.length()) throw new IOException("Invalid unicode escape");
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default: sb.append(e); break;
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IOException("Unterminated JSON string");
        }

        private Number readNumber() throws IOException {
            int start = pos;
            if (s.charAt(pos) == '-') pos++;
            boolean isFloat = false;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c >= '0' && c <= '9') { pos++; }
                else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') { isFloat = true; pos++; }
                else break;
            }
            String token = s.substring(start, pos);
            try {
                return isFloat ? Double.valueOf(token) : Long.valueOf(token);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid JSON number: " + token);
            }
        }

        private void expect(String lit) throws IOException {
            if (!s.startsWith(lit, pos)) throw new IOException("Expected '" + lit + "' at " + pos);
            pos += lit.length();
        }

        private void skipWs() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
                else break;
            }
        }
    }

    private static SupportLevel parseSupportLevel(String raw) {
        if (raw == null) return SupportLevel.EXPERIMENTAL;
        switch (raw.trim().toLowerCase(Locale.US)) {
            case "validated": return SupportLevel.VALIDATED;
            case "simulated": return SupportLevel.SIMULATED;
            case "in_development": return SupportLevel.IN_DEVELOPMENT;
            case "experimental":
            default:
                return SupportLevel.EXPERIMENTAL;
        }
    }
}
