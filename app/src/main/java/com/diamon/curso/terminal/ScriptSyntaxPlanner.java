package com.diamon.curso.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lógica pura (sin dependencias Android) para el editor compacto de scripts
 * integrado en la terminal (inspirado en C-PIC + modo mini nano).
 *
 * <p>Calcula la ventana visible alineada a líneas completas y acota el número
 * de spans por categoría para evitar bloqueos de layout/selección en archivos
 * largos.</p>
 */
public final class ScriptSyntaxPlanner {

    public enum Language {
        PYTHON,
        SHELL,
        CONFIG,
        PLAIN
    }

    public static final int COLOR_KEYWORD = 0xFF80CBC4;
    public static final int COLOR_BUILTIN = 0xFFBA68C8;
    public static final int COLOR_FUNCTION = 0xFF64B5F6;
    public static final int COLOR_NUMBER = 0xFFFFB74D;
    public static final int COLOR_STRING = 0xFFE6EE9C;
    public static final int COLOR_COMMENT = 0xFF7F8C8D;

    private static final int MAX_KEYWORD_SPANS = 300;
    private static final int MAX_BUILTIN_SPANS = 200;
    private static final int MAX_FUNCTION_SPANS = 200;
    private static final int MAX_NUMBER_SPANS = 250;
    private static final int MAX_STRING_SPANS = 200;
    private static final int MAX_COMMENT_SPANS = 200;

    private static final Pattern PY_KEYWORD_PATTERN = Pattern.compile(
            "\\b(?:False|None|True|and|as|assert|async|await|break|class|continue|def|del|"
                    + "elif|else|except|finally|for|from|global|if|import|in|is|lambda|nonlocal|"
                    + "not|or|pass|raise|return|try|while|with|yield|match|case)\\b");

    private static final Pattern PY_BUILTIN_PATTERN = Pattern.compile(
            "\\b(?:abs|all|any|bin|bool|bytearray|bytes|chr|dict|dir|divmod|enumerate|"
                    + "filter|float|format|getattr|hasattr|hex|id|int|isinstance|len|list|map|"
                    + "max|min|oct|open|ord|pow|print|range|repr|reversed|round|set|setattr|"
                    + "slice|sorted|str|sum|super|tuple|type|zip|ftdi1|os|sys|struct|time|ctypes)\\b"
                    + "|@[A-Za-z_][A-Za-z0-9_.]*");

    private static final Pattern PY_FUNCTION_PATTERN = Pattern.compile(
            "\\b([A-Za-z_][A-Za-z0-9_]*)\\s*(?=\\()");

    private static final Pattern NUMBER_PATTERN = Pattern.compile(
            "\\b(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|0[oO][0-7_]+|\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)\\b");

    private static final Pattern STRING_PATTERN = Pattern.compile(
            "\"\"\"[\\s\\S]*?\"\"\"|'''[\\s\\S]*?'''|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'");

    private static final Pattern HASH_COMMENT_PATTERN = Pattern.compile("#[^\\n]*");

    private static final Pattern SH_KEYWORD_PATTERN = Pattern.compile(
            "\\b(?:if|then|else|elif|fi|for|in|do|done|while|until|case|esac|function|return|"
                    + "export|local|readonly|set|unset|shift|exit|echo|printf|read|test)\\b");

    private static final Pattern SH_VAR_PATTERN = Pattern.compile(
            "\\$(?:\\{[A-Za-z0-9_@#?*!-]+\\}|[A-Za-z_][A-Za-z0-9_]*|[0-9@#?*!-])");

    private static final Pattern CONFIG_KEY_PATTERN = Pattern.compile(
            "(?m)^\\s*[A-Za-z_][A-Za-z0-9_.-]*(?=\\s*=)");

    private static final Pattern CONFIG_SECTION_PATTERN = Pattern.compile(
            "(?m)^\\s*\\[[^\\]\\n]+\\]");

    private ScriptSyntaxPlanner() {
    }

    public static Language detectLanguage(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return Language.PYTHON;
        }
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".py") || lower.endsWith(".pyw")) {
            return Language.PYTHON;
        }
        if (lower.endsWith(".sh") || lower.endsWith(".bash")) {
            return Language.SHELL;
        }
        if (lower.endsWith(".conf") || lower.endsWith(".cfg") || lower.endsWith(".ini")
                || lower.endsWith(".layout")) {
            return Language.CONFIG;
        }
        return Language.PLAIN;
    }

    public static boolean isLikelyTextScript(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return false;
        }
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        return lower.endsWith(".py") || lower.endsWith(".pyw") || lower.endsWith(".txt")
                || lower.endsWith(".conf") || lower.endsWith(".cfg") || lower.endsWith(".ini")
                || lower.endsWith(".layout") || lower.endsWith(".sh") || lower.endsWith(".json")
                || lower.endsWith(".xml") || lower.endsWith(".csv") || lower.endsWith(".md")
                || lower.endsWith(".log");
    }

    public static int[] visibleWindow(int textLength, int layoutStart, int layoutEnd, int charMargin) {
        int length = Math.max(0, textLength);
        int start = Math.max(0, Math.min(layoutStart, length));
        int end = Math.max(start, Math.min(layoutEnd, length));
        int margin = Math.max(0, charMargin);

        start = Math.max(0, start - margin);
        end = Math.min(length, end + margin);
        return new int[]{start, end};
    }

    public static int[] alignToWholeLines(CharSequence text, int start, int end) {
        if (text == null) {
            return new int[]{0, 0};
        }
        int length = text.length();
        int safeStart = Math.max(0, Math.min(start, length));
        int safeEnd = Math.max(safeStart, Math.min(end, length));

        while (safeStart > 0 && text.charAt(safeStart - 1) != '\n') {
            safeStart--;
        }
        while (safeEnd < length && safeEnd > 0 && text.charAt(safeEnd - 1) != '\n') {
            safeEnd++;
        }
        return new int[]{safeStart, safeEnd};
    }

    public static List<int[]> collectRanges(String source, Pattern pattern, int color, int maxRanges) {
        if (source == null || source.isEmpty() || pattern == null || maxRanges <= 0) {
            return Collections.emptyList();
        }
        List<int[]> ranges = new ArrayList<>(Math.min(maxRanges, 128));
        Matcher matcher = pattern.matcher(source);
        while (matcher.find() && ranges.size() < maxRanges) {
            int s = matcher.start();
            int e = matcher.end();
            if (s < e) {
                ranges.add(new int[]{s, e, color});
            }
        }
        return ranges;
    }

    public static List<int[]> collectScriptRanges(String source, Language language) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }
        List<int[]> ranges = new ArrayList<>();
        if (language == Language.PYTHON) {
            ranges.addAll(collectRanges(source, PY_FUNCTION_PATTERN, COLOR_FUNCTION, MAX_FUNCTION_SPANS));
            ranges.addAll(collectRanges(source, PY_KEYWORD_PATTERN, COLOR_KEYWORD, MAX_KEYWORD_SPANS));
            ranges.addAll(collectRanges(source, PY_BUILTIN_PATTERN, COLOR_BUILTIN, MAX_BUILTIN_SPANS));
            ranges.addAll(collectRanges(source, NUMBER_PATTERN, COLOR_NUMBER, MAX_NUMBER_SPANS));
            ranges.addAll(collectRanges(source, STRING_PATTERN, COLOR_STRING, MAX_STRING_SPANS));
            ranges.addAll(collectRanges(source, HASH_COMMENT_PATTERN, COLOR_COMMENT, MAX_COMMENT_SPANS));
        } else if (language == Language.SHELL) {
            ranges.addAll(collectRanges(source, SH_KEYWORD_PATTERN, COLOR_KEYWORD, MAX_KEYWORD_SPANS));
            ranges.addAll(collectRanges(source, SH_VAR_PATTERN, COLOR_BUILTIN, MAX_BUILTIN_SPANS));
            ranges.addAll(collectRanges(source, NUMBER_PATTERN, COLOR_NUMBER, MAX_NUMBER_SPANS));
            ranges.addAll(collectRanges(source, STRING_PATTERN, COLOR_STRING, MAX_STRING_SPANS));
            ranges.addAll(collectRanges(source, HASH_COMMENT_PATTERN, COLOR_COMMENT, MAX_COMMENT_SPANS));
        } else if (language == Language.CONFIG) {
            ranges.addAll(collectRanges(source, CONFIG_SECTION_PATTERN, COLOR_BUILTIN, MAX_BUILTIN_SPANS));
            ranges.addAll(collectRanges(source, CONFIG_KEY_PATTERN, COLOR_KEYWORD, MAX_KEYWORD_SPANS));
            ranges.addAll(collectRanges(source, NUMBER_PATTERN, COLOR_NUMBER, MAX_NUMBER_SPANS));
            ranges.addAll(collectRanges(source, STRING_PATTERN, COLOR_STRING, MAX_STRING_SPANS));
            ranges.addAll(collectRanges(source, HASH_COMMENT_PATTERN, COLOR_COMMENT, MAX_COMMENT_SPANS));
        } else {
            ranges.addAll(collectRanges(source, NUMBER_PATTERN, COLOR_NUMBER, MAX_NUMBER_SPANS));
            ranges.addAll(collectRanges(source, STRING_PATTERN, COLOR_STRING, MAX_STRING_SPANS));
            ranges.addAll(collectRanges(source, HASH_COMMENT_PATTERN, COLOR_COMMENT, MAX_COMMENT_SPANS));
        }
        return ranges;
    }

    public static int countLines(CharSequence text) {
        if (text == null || text.length() == 0) {
            return 1;
        }
        int lines = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines++;
            }
        }
        return lines;
    }

    public static String buildLineNumbers(int lineCount) {
        int lines = Math.max(1, lineCount);
        StringBuilder sb = new StringBuilder(lines * 4);
        for (int i = 1; i <= lines; i++) {
            sb.append(i);
            if (i < lines) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    public static String defaultFtdiTemplate() {
        return "#!/usr/bin/env python3\n"
                + "import os\n"
                + "import sys\n"
                + "import ftdi1\n\n"
                + "ver = ftdi1.get_library_version()\n"
                + "print(f\"Python {sys.version.split()[0]} · libftdi {ver.version_str}\")\n"
                + "print(\"ANDROID_USB_FD =\", os.environ.get(\"ANDROID_USB_FD\", \"none\"))\n\n"
                + "ctx = ftdi1.new()\n"
                + "if ctx is None:\n"
                + "    raise SystemExit(\"ftdi1.new() failed\")\n\n"
                + "try:\n"
                + "    if os.environ.get(\"ANDROID_USB_FD\"):\n"
                + "        rc = ftdi1.usb_open(ctx, 0x0403, 0x6014)\n"
                + "        if rc == 0:\n"
                + "            rc_id, chipid = ftdi1.read_chipid(ctx)\n"
                + "            print(f\"FTDI open OK · chipid=0x{chipid:08X} (rc={rc_id})\")\n"
                + "            ftdi1.usb_close(ctx)\n"
                + "        else:\n"
                + "            print(\"usb_open(0x0403, 0x6014):\", rc, ftdi1.get_error_string(ctx))\n"
                + "    else:\n"
                + "        print(\"No USB FTDI connected (offline check OK)\")\n"
                + "finally:\n"
                + "    ftdi1.free(ctx)\n";
    }
}
