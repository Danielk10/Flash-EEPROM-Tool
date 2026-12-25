package com.diamon.curso.utils;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Reglas compartidas para distinguir archivos/carpetas del usuario o de
 * flashrom de los directorios internos del sistema de la app (runtime usr,
 * Crashlytics, AppCenter, DataStore, Phenotype, etc.).
 */
public final class WorkspaceFiles {

    private static final Set<String> SYSTEM_NAMES = new HashSet<>(Arrays.asList(
            "usr",
            "vault",
            "fake_root",
            "lib",
            "include",
            "share",
            "bin",
            "sbin",
            "cache",
            "code_cache",
            "app_webview",
            "databases",
            "shared_prefs",
            "system",
            "appcenter",
            "datastore",
            "error",
            "phenotype",
            "phenotype_storage_info",
            "generatefid.lock",
            "profileinstalled",
            "firebase",
            "google",
            ".crashlytics.v3",
            ".flash_spi_pro_pass.dat"
    ));

    private static final String[] SYSTEM_PREFIXES = new String[] {
            "profileinstaller",
            ".crashlytics",
            ".firebase",
            ".google",
            ".play",
            ".admob",
            ".flash_spi"
    };

    private WorkspaceFiles() {
    }

    /** Entradas internas del sistema que nunca deben mostrarse al usuario. */
    public static boolean isSystemEntry(File rootDir, File file) {
        if (file == null) {
            return true;
        }
        if (isSystemPath(rootDir, file)) {
            return true;
        }
        String name = file.getName();
        if (name == null || name.isEmpty()) {
            return true;
        }
        String lower = name.toLowerCase(Locale.US);
        if (SYSTEM_NAMES.contains(lower)) {
            return true;
        }
        for (String prefix : SYSTEM_PREFIXES) {
            if (lower.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** También protege los descendientes y los nombres internos que empiezan por punto. */
    public static boolean isSystemPath(File rootDir, File file) {
        String path = relative(rootDir, file);
        if (path == null) return true;
        if (path.isEmpty()) return false;
        int slash = path.indexOf('/');
        String first = (slash < 0 ? path : path.substring(0, slash)).toLowerCase(Locale.ROOT);
        if (SYSTEM_NAMES.contains(first)) return true;
        for (String prefix : SYSTEM_PREFIXES) {
            if (first.startsWith(prefix)) return true;
        }
        return false;
    }

    /** Rechaza enlaces simbólicos tanto al listar como al confirmar una eliminación. */
    public static boolean isWorkspaceEntry(File root, File file) {
        if (file == null || isSystemEntry(root, file)) return false;
        try {
            String relative = relative(root, file);
            return relative != null && !relative.isEmpty()
                    && new File(root, relative).equals(file.getAbsoluteFile());
        } catch (SecurityException denied) {
            return false;
        }
    }

    public static final Comparator<File> ORDER = Comparator
            .comparing((File f) -> !f.isDirectory())
            .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(File::getName);

    public static List<File> visibleEntries(File root, File directory) {
        List<File> entries = new ArrayList<>();
        if (isSystemPath(root, directory)) return entries;
        File[] children = directory.listFiles();
        if (children != null) {
            for (File file : children) {
                if (!file.isHidden() && isWorkspaceEntry(root, file)
                        && (file.isDirectory() || file.isFile())) entries.add(file);
            }
        }
        entries.sort(ORDER);
        return entries;
    }

    private static final Set<String> IMAGE_EXTENSIONS = new HashSet<>(Arrays.asList(
            "bin", "rom", "img", "hex", "ihex", "ihx", "eep", "eeprom", "flash", "dump",
            "raw", "bios", "cap", "fw", "s19", "s28", "s37", "srec", "uf2", "jed", "bit",
            "mcs", "spi", "nor", "nand", "fd", "fwu"));

    public static boolean hasImageExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot >= 0 && IMAGE_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /** Reconoce volcados sin extensión y conserva los scripts incluso si contienen bytes nulos. */
    private static boolean isImage(File file) throws IOException {
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (hasImageExtension(name)) return true;
        if (name.contains(".") && !name.endsWith(".dat")) return false;
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] sample = new byte[4096];
            int n = input.read(sample);
            if (n >= 2 && sample[0] == '#' && sample[1] == '!') return false;
            for (int i = 0; i < n; i++) {
                if (sample[i] == 0 || sample[i] == (byte) 0xff) return true;
            }
        }
        return false;
    }

    /** Instantánea de los archivos que se presentan al usuario antes de borrar. */
    public static List<File> binaryFiles(File root) throws IOException {
        List<File> files = new ArrayList<>();
        ArrayDeque<File> directories = new ArrayDeque<>();
        directories.add(root);
        while (!directories.isEmpty()) {
            File directory = directories.remove();
            if (!root.equals(directory) && !isWorkspaceEntry(root, directory)) continue;
            File[] children = directory.listFiles();
            if (children == null) throw new IOException(directory.getName());
            for (File file : children) {
                if (file.isHidden() || !isWorkspaceEntry(root, file)) continue;
                if (file.isDirectory()) directories.add(file);
                else if (file.isFile() && isImage(file)) files.add(file);
            }
        }
        files.sort(ORDER);
        return files;
    }

    /** Nunca borra una carpeta ni sigue un enlace colocado después de abrir la lista. */
    public static boolean deleteFile(File root, File file) {
        try {
            return isWorkspaceEntry(root, file) && file.isFile() && file.delete();
        } catch (SecurityException denied) {
            return false;
        }
    }

    public static File resolve(File filesDir, File baseDir, String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        String p = path.trim();
        File f;
        if (p.equals("~")) {
            f = new File(filesDir.getAbsolutePath());
        } else if (p.startsWith("~/")) {
            f = new File(filesDir, p.substring(2));
        } else if (p.equals("/")) {
            f = new File(filesDir.getAbsolutePath());
        } else if (p.equals(filesDir.getAbsolutePath())
                || p.startsWith(filesDir.getAbsolutePath() + File.separator)) {
            f = new File(p);
        } else if (p.startsWith("/")) {
            f = new File(filesDir, p.substring(1));
        } else {
            f = new File(baseDir != null ? baseDir : filesDir, p);
        }
        try {
            String root = filesDir.getCanonicalPath();
            String target = f.getCanonicalPath();
            if (!target.equals(root) && !target.startsWith(root + File.separator)) {
                return null;
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    public static String relative(File filesDir, File file) {
        if (file == null) return null;
        try {
            String root = filesDir.getCanonicalPath();
            String target = file.getCanonicalPath();
            if (target.equals(root)) {
                return "";
            }
            if (target.startsWith(root + File.separator)) {
                return target.substring(root.length() + 1).replace(File.separatorChar, '/');
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isHiddenOrSystem(File root, File f) {
        String name = f.getName();
        if (name.startsWith(".")) {
            return true;
        }
        return WorkspaceFiles.isSystemEntry(root, f);
    }
}
