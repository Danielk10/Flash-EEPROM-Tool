package com.diamon.curso.utils;

import java.io.File;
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

    /** Rutas internas protegidas (subárbol usr y carpetas internas conocidas). */
    public static boolean isSystemPath(File rootDir, File file) {
        if (rootDir == null || file == null) {
            return false;
        }
        try {
            String rootPath = rootDir.getCanonicalPath();
            String path = file.getCanonicalPath();
            if (!path.equals(rootPath) && !path.startsWith(rootPath + File.separator)) {
                return false;
            }
            for (String name : SYSTEM_NAMES) {
                if (name.startsWith(".")) {
                    continue;
                }
                String sys = new File(rootDir, name).getCanonicalPath();
                if (path.equals(sys) || path.startsWith(sys + File.separator)) {
                    return true;
                }
            }
            for (String prefix : SYSTEM_PREFIXES) {
                if (prefix.startsWith(".")) {
                    continue;
                }
                // prefijo de archivo interno en la raíz
                File parent = file.getParentFile();
                if (parent != null && parent.getCanonicalPath().equals(rootPath)) {
                    String lower = file.getName().toLowerCase(Locale.US);
                    if (lower.startsWith(prefix)) {
                        return true;
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return false;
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
