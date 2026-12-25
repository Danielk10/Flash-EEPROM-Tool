package com.diamon.curso.utils;

import com.diamon.curso.core.EepromTool;
import android.content.Context;
import android.content.res.AssetManager;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import android.content.SharedPreferences;
import java.util.Set;

public class AssetHelper {
    private static final String TAG = "AssetHelper";
    private static final String PREFS_NAME = "AssetHelperPrefs";
    private static final String KEY_EXTRACTED = "assets_extracted_v2";
    private static final String KEY_MINIPRO_CATALOG_VER = "minipro_catalog_ver";
    private static final String KEY_PYTHON_RUNTIME_VER = "python_runtime_ver";
    private static final String MINIPRO_CATALOG_VERSION = "0.7.4-3e2f491";
    private static final String PYTHON_RUNTIME_VERSION = "3.14.11-ftdi1.6rc1";
    public static final String MINIPRO_INFOIC_SHA256 =
            "9bb35ee9821cd60d43a709c0534888ab6ac29445370d81fb87d2ba7f3a3f179e";
    public static final String MINIPRO_LOGICIC_SHA256 =
            "139938ae704a4b9efcd63e1038213b30c8af0c4a002f84ee57210cbf772dce14";
    private static final long MINIPRO_REQUIRED_FREE_BYTES = 28L * 1024L * 1024L;
    private static final int BUFFER_SIZE = 16384;
    private static volatile String cachedAssetRuntimeRoot;
    private static final String COMPILED_RUNTIME_ROOT = "data/data/com.diamon.curso/files/usr";

    /**
     * Prepara runtime de assets una sola vez. Si ya existen, no vuelve a recorrer
     * todo el árbol;
     * solamente repara archivos críticos faltantes.
     */
    public static synchronized boolean ensureRuntimeReady(Context context) {
        long start = System.currentTimeMillis();
        String runtimeRoot = resolveAssetRuntimeRoot(context);
        if (runtimeRoot == null) {
            Log.e(TAG, "No se encontró ruta runtime en assets (data/data/*/files/usr).");
            return false;
        }

        File usrDir = new File(context.getFilesDir(), "usr");
        boolean alreadyExtracted = areAssetsExtracted(context);

        if (!alreadyExtracted) {
            if (!extractAssets(context, runtimeRoot, usrDir)) {
                return false;
            }
            // Marcamos como extraído exitosamente
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putBoolean(KEY_EXTRACTED, true).apply();

            boolean linked = ensureNativeToolLinks(context);
            long duration = System.currentTimeMillis() - start;
            Log.i(TAG, "ensureRuntimeReady (extracción) completado en " + duration + "ms. Resultado: " + linked);
            return linked;
        }

        // Reparación mínima de recursos críticos del runtime compilado (no
        // ejecutables).
        AssetManager assetManager = context.getAssets();
        File pciIdsTarget = new File(usrDir, "share/pci.ids.gz");
        if (!pciIdsTarget.exists() && !copyCriticalPciIds(assetManager, runtimeRoot, pciIdsTarget)) {
            Log.e(TAG, "Fallo al reparar pci.ids.gz");
            return false;
        }

        boolean ok = ensureNativeToolLinks(context);
        long duration = System.currentTimeMillis() - start;
        Log.i(TAG, "ensureRuntimeReady (reparación) completado en " + duration + "ms. Resultado: " + ok);
        return ok;
    }

    public static String getResolvedRuntimeRoot(Context context) {
        return resolveAssetRuntimeRoot(context);
    }

    private static String resolveAssetRuntimeRoot(Context context) {
        if (cachedAssetRuntimeRoot != null) {
            return cachedAssetRuntimeRoot;
        }

        AssetManager assetManager = context.getAssets();
        try {
            // 1) Prioridad absoluta: ruta exacta de compilación documentada.
            String[] exactChildren = assetManager.list(COMPILED_RUNTIME_ROOT);
            if (exactChildren != null && exactChildren.length > 0) {
                cachedAssetRuntimeRoot = COMPILED_RUNTIME_ROOT;
                Log.i(TAG, "Runtime root de assets detectado (exacto): " + cachedAssetRuntimeRoot);
                return cachedAssetRuntimeRoot;
            }

            String[] pkgCandidates = assetManager.list("data/data");
            if (pkgCandidates == null || pkgCandidates.length == 0) {
                return null;
            }

            String expectedPkg = context.getPackageName();
            List<String> ordered = new ArrayList<>();
            // Priorizamos el package real de la app
            ordered.add(expectedPkg);
            for (String candidate : pkgCandidates) {
                if (candidate != null && !candidate.equals(expectedPkg)) {
                    ordered.add(candidate);
                }
            }

            for (String pkg : ordered) {
                if (pkg == null || pkg.isEmpty()) {
                    continue;
                }
                String candidateRoot = "data/data/" + pkg + "/files/usr";
                String[] children = assetManager.list(candidateRoot);
                if (children != null && children.length > 0) {
                    cachedAssetRuntimeRoot = candidateRoot;
                    Log.i(TAG, "Runtime root de assets detectado: " + candidateRoot);
                    return cachedAssetRuntimeRoot;
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "No se pudo resolver runtime root de assets: " + e.getMessage());
        }
        return null;
    }

    public static boolean extractAssets(Context context, String assetPath, File destDir) {
        AssetManager assetManager = context.getAssets();

        try {
            String[] files = assetManager.list(assetPath);

            if (files == null || files.length == 0) {
                // Es un archivo, copiarlo
                return copyAssetFile(assetManager, assetPath, destDir);
            } else {
                // Es un directorio, crearlo y procesar recursivamente
                if (!destDir.exists() && !destDir.mkdirs()) {
                    Log.e(TAG, "No se pudo crear directorio: " + destDir.getAbsolutePath());
                    return false;
                }

                for (String fileName : files) {
                    if (fileName == null || fileName.isEmpty())
                        continue;

                    String childAssetPath = assetPath + "/" + fileName;
                    File childDestDir = new File(destDir, fileName);

                    // Verificar si es un directorio o archivo
                    String[] subFiles = assetManager.list(childAssetPath);
                    if (subFiles != null && subFiles.length > 0) {
                        // Es un subdirectorio
                        if (!extractAssets(context, childAssetPath, childDestDir)) {
                            return false;
                        }
                    } else {
                        // Es un archivo
                        if (!copyAssetFile(assetManager, childAssetPath, destDir)) {
                            return false;
                        }
                    }
                }
                return true;
            }
        } catch (IOException e) {
            Log.e(TAG, "Error extrayendo assets: " + e.getMessage());
            return false;
        }
    }

    private static boolean copyAssetFile(AssetManager assetManager, String assetPath, File destDir) {
        String fileName = assetPath.substring(assetPath.lastIndexOf('/') + 1);
        if (assetPath.endsWith("/share/pci.ids")) {
            // En algunos empaquetados Android, pci.ids.gz puede quedar listado como
            // pci.ids.
            // Conservamos el nombre runtime esperado por pciutils/flashrom.
            fileName = "pci.ids.gz";
        }
        File destFile = new File(destDir, fileName);

        // Si el archivo ya existe, omitir
        if (destFile.exists()) {
            return true;
        }

        // Asegurar que el directorio padre existe de forma robusta
        if (!destDir.exists()) {
            if (!destDir.mkdirs() && !destDir.exists()) {
                Log.e(TAG, "No se pudo crear directorio (y no existe): " + destDir.getAbsolutePath());
                return false;
            }
        } else if (!destDir.isDirectory()) {
            Log.e(TAG, "Existe un archivo con el mismo nombre que el directorio: " + destDir.getAbsolutePath());
            return false;
        }

        try (InputStream in = assetManager.open(assetPath);
                OutputStream out = new FileOutputStream(destFile)) {

            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            if (assetPath.contains("/bin/") || assetPath.contains("/sbin/")) {
                // noinspection ResultOfMethodCallIgnored
                destFile.setExecutable(true, true);
            }
            Log.d(TAG, "Copiado: " + destFile.getAbsolutePath());
            return true;

        } catch (IOException e) {
            Log.e(TAG, "Error copiando " + assetPath + ": " + e.getMessage());
            return false;
        }
    }

    public static boolean areAssetsExtracted(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean flagged = prefs.getBoolean(KEY_EXTRACTED, false);

        // Verificamos de forma dura que la estructura fundamental exista.
        // Android Auto-Backup puede restaurar SharedPreferences sin restaurar los
        // archivos crudos (getFilesDir).
        File shareDir = new File(context.getFilesDir(), "usr/share");
        boolean shareExists = shareDir.exists() && shareDir.isDirectory();

        if (flagged && shareExists) {
            // Un check suave de que hay archivos extraídos internamente
            String[] list = shareDir.list();
            if (list != null && list.length > 0) {
                return true; // OK!
            }
        }

        Log.w(TAG,
                "areAssetsExtracted: Hubo una inconsistencia de caché (posible reinstalación). Forzando re-extracción.");
        return false;
    }

    private static boolean copyCriticalPciIds(AssetManager assetManager, String runtimeRoot, File target) {
        String[] candidates = new String[] {
                runtimeRoot + "/share/pci.ids.gz",
                runtimeRoot + "/share/pci.ids"
        };

        File parent = target.getParentFile();
        if (parent == null) {
            return false;
        }

        for (String candidate : candidates) {
            try (InputStream ignored = assetManager.open(candidate)) {
                Log.i(TAG, "Copiando pci.ids crítico desde asset: " + candidate);
                return copyAssetFile(assetManager, candidate, parent);
            } catch (IOException ignored) {
                // Intentar siguiente candidato
            }
        }

        Log.e(TAG, "No se encontró pci.ids(.gz) en assets para reconstruir runtime crítico.");
        return false;
    }

    private static boolean ensureNativeToolLinks(Context context) {
        File filesDir = context.getFilesDir();
        File nativeLibDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File usrBin = new File(filesDir, "usr/bin");
        File usrSbin = new File(filesDir, "usr/sbin");
        File usrLib = new File(filesDir, "usr/lib");

        if (!usrBin.exists())
            usrBin.mkdirs();
        if (!usrSbin.exists())
            usrSbin.mkdirs();
        if (!usrLib.exists())
            usrLib.mkdirs();

        // Ejecutables/librerías principales se resuelven desde jniLibs con nombres
        // clásicos vía symlink.
        boolean ok = true;
        ok &= linkTool(new File(usrSbin, "flashrom"), new File(nativeLibDir, "libflashrom_bin.so"));
        ok &= linkTool(new File(usrBin, "lspci"), new File(nativeLibDir, "liblspci.so"));
        ok &= linkTool(new File(usrSbin, "setpci"), new File(nativeLibDir, "libsetpci.so"));
        ok &= linkTool(new File(usrSbin, "pcilmr"), new File(nativeLibDir, "libpcilmr.so"));
        ok &= linkTool(new File(usrBin, "ftdi_eeprom"), new File(nativeLibDir, "libftdi_eeprom.so"));
        ok &= linkTool(new File(usrBin, "python3"), new File(nativeLibDir, "libpython3_bin.so"));
        ok &= linkTool(new File(usrBin, "python"), new File(nativeLibDir, "libpython3_bin.so"));
        // update-pciids is a bash script in assets, no symlink needed from jniLibs
        for (EepromTool tool : EepromTool.values()) {
            ok &= linkTool(new File(usrBin, tool.command), new File(nativeLibDir, tool.library));
        }
        for (String engine : new String[]{"minipro", "avrdude", "espflasher", "memtool"}) {
            String library = "lib" + engine + ("memtool".equals(engine) ? ".so" : "_bin.so");
            ok &= linkTool(new File(usrBin, engine), new File(nativeLibDir, library));
        }
        for (String soname : new String[]{"libflashrom.so.1", "libpci.so.3", "libftdi1.so.2",
                "libftdipp1.so.3", "libusb-1.0.so", "libjaylink.so"}) {
            ok &= linkRuntimeSoname(usrLib, nativeLibDir, soname);
        }
        File libPython = new File(nativeLibDir, "libpython3_14.so");
        if (libPython.exists()) {
            ok &= linkTool(new File(usrLib, "libpython3_14.so"), libPython);
            ok &= linkTool(new File(usrLib, "libpython3.14.so"), libPython);
            ok &= linkTool(new File(usrLib, "libpython3.14.so.1.0"), libPython);
        }
        File pySite = new File(usrLib, "python3.14/site-packages");
        if (!pySite.exists()) {
            // noinspection ResultOfMethodCallIgnored
            pySite.mkdirs();
        }
        File libPyFtdi = new File(nativeLibDir, "libpyftdi1.so");
        if (libPyFtdi.exists()) {
            ok &= linkTool(new File(pySite, "_ftdi1.so"), libPyFtdi);
        }
        return ok;
    }

    private static boolean linkRuntimeSoname(File usrLib, File nativeLibDir, String runtimeSoname) {
        File linkPath = new File(usrLib, runtimeSoname);
        File source = resolveNativeLibrary(nativeLibDir, runtimeSoname);
        if (source == null) {
            Log.w(TAG, "No se encontró librería para soname runtime: " + runtimeSoname);
            return false;
        }
        boolean result = linkTool(linkPath, source);
        if (!result) {
            Log.e(TAG, "Fallo al enlazar soname runtime: " + runtimeSoname);
        }
        return result;
    }

    /** Ejecutar únicamente el ELF empaquetado para la ABI seleccionada por Android. */
    public static File resolveEepromBinary(Context context, EepromTool tool) {
        File binary = new File(context.getApplicationInfo().nativeLibraryDir, tool.library);
        return binary.isFile() ? binary : null;
    }

    /** Resuelve un ejecutable nativo opcional desde nativeLibraryDir. */
    public static File resolveNativeBinary(Context context, String libFileName) {
        if (context == null || libFileName == null || libFileName.isEmpty()) return null;
        File binary = new File(context.getApplicationInfo().nativeLibraryDir, libFileName);
        return binary.isFile() ? binary : null;
    }

    public static File getMiniproShareDir(Context context) {
        return new File(context.getFilesDir(), "usr/share/minipro");
    }

    /**
     * Prepara bajo demanda los catálogos XML de MiniPro ({@code infoic.xml} y
     * {@code logicic.xml}) en {@code getFilesDir()/usr/share/minipro} mediante
     * descompresión GZIP, archivo temporal, verificación SHA-256 y reemplazo
     * atómico. No afecta al resto de motores si falla (p. ej. falta de espacio).
     */
    public static synchronized boolean ensureMiniproCatalogsReady(Context context) {
        if (context == null) return false;
        File shareDir = getMiniproShareDir(context);
        File infoic = new File(shareDir, "infoic.xml");
        File logicic = new File(shareDir, "logicic.xml");

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedVer = prefs.getString(KEY_MINIPRO_CATALOG_VER, "");
        boolean versionMatches = MINIPRO_CATALOG_VERSION.equals(savedVer);

        try {
            boolean infoicValid = versionMatches && verifyFileSha256(infoic, MINIPRO_INFOIC_SHA256);
            boolean logicicValid = versionMatches && verifyFileSha256(logicic, MINIPRO_LOGICIC_SHA256);
            if (infoicValid && logicicValid) {
                return true;
            }
            if (!shareDir.exists() && !shareDir.mkdirs()) {
                Log.e(TAG, "No se pudo crear directorio minipro: " + shareDir);
                return false;
            }
            long usable = shareDir.getUsableSpace();
            if (usable > 0L && usable < MINIPRO_REQUIRED_FREE_BYTES) {
                Log.e(TAG, "Espacio insuficiente para descomprimir catálogos de MiniPro: " + usable + " B");
                return false;
            }
            AssetManager assets = context.getAssets();
            if (!infoicValid) {
                try (InputStream in = openAssetWithGzFallback(assets, "minipro/infoic.xml.gz", "minipro/infoic.xml")) {
                    if (!extractGzipVerified(in, infoic, MINIPRO_INFOIC_SHA256)) {
                        return false;
                    }
                }
            }
            if (!logicicValid) {
                try (InputStream in = openAssetWithGzFallback(assets, "minipro/logicic.xml.gz", "minipro/logicic.xml")) {
                    if (!extractGzipVerified(in, logicic, MINIPRO_LOGICIC_SHA256)) {
                        return false;
                    }
                }
            }
            prefs.edit().putString(KEY_MINIPRO_CATALOG_VER, MINIPRO_CATALOG_VERSION).apply();
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Error preparando catálogos MiniPro: " + e.getMessage());
            return false;
        }
    }

    private static InputStream openAssetWithGzFallback(AssetManager assets, String gzPath, String plainPath) throws IOException {
        try {
            return assets.open(gzPath);
        } catch (IOException first) {
            return assets.open(plainPath);
        }
    }

    /**
     * Extrae un flujo (GZIP o texto plano si AAPT2 ya descomprimió el asset
     * {@code .gz} durante el empaquetado del APK/AAB) a un archivo temporal,
     * valida su SHA-256 y lo sustituye de forma atómica. Pure-Java para tests JVM.
     */
    public static boolean extractGzipVerified(InputStream rawInput, File destFile, String expectedSha256) throws IOException {
        if (rawInput == null || destFile == null) return false;
        File parent = destFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        File temp = new File(parent, destFile.getName() + ".tmp." + System.nanoTime());
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
        java.io.BufferedInputStream bis = new java.io.BufferedInputStream(rawInput, BUFFER_SIZE);
        bis.mark(2);
        int b0 = bis.read();
        int b1 = bis.read();
        bis.reset();
        boolean isGzip = (b0 == 0x1F && b1 == 0x8B);
        try (InputStream src = isGzip ? new GZIPInputStream(bis, BUFFER_SIZE) : bis;
             FileOutputStream fos = new FileOutputStream(temp)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int n;
            while ((n = src.read(buf)) != -1) {
                if (n > 0) {
                    digest.update(buf, 0, n);
                    fos.write(buf, 0, n);
                }
            }
            fos.flush();
            try {
                fos.getFD().sync();
            } catch (IOException ignored) {
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw e;
        }

        String actualSha = toHex(digest.digest());
        if (expectedSha256 != null && !expectedSha256.isEmpty()
                && !expectedSha256.equalsIgnoreCase(actualSha)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return false;
        }

        if (destFile.exists() && !destFile.delete()) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return false;
        }
        if (!temp.renameTo(destFile)) {
            boolean copied = copyFile(temp, destFile);
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return copied;
        }
        return true;
    }

    public static boolean verifyFileSha256(File file, String expectedSha256) throws IOException {
        if (file == null || !file.isFile() || file.length() <= 0L) return false;
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (n > 0) digest.update(buf, 0, n);
            }
        }
        return expectedSha256 != null && expectedSha256.equalsIgnoreCase(toHex(digest.digest()));
    }

    /** Extrae bajo demanda la biblioteca estándar de Python 3.14 y ftdi1.py en {@code usr/lib}. */
    public static synchronized boolean ensurePythonRuntimeReady(Context context) {
        if (context == null) return false;
        File usrLib = new File(context.getFilesDir(), "usr/lib");
        File pyLibDir = new File(usrLib, "python3.14");
        File dynloadDir = new File(pyLibDir, "lib-dynload");
        File siteDir = new File(pyLibDir, "site-packages");
        File stdlibZip = new File(usrLib, "python314.zip");
        File ftdiPy = new File(siteDir, "ftdi1.py");
        File nativeLibDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File pyftdiSo = new File(nativeLibDir, "libpyftdi1.so");

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean versionMatches = PYTHON_RUNTIME_VERSION.equals(prefs.getString(KEY_PYTHON_RUNTIME_VER, ""));

        if (!siteDir.exists() && !siteDir.mkdirs()) {
            Log.e(TAG, "No se pudo crear directorio Python site-packages: " + siteDir);
            return false;
        }
        if (!dynloadDir.exists()) {
            // noinspection ResultOfMethodCallIgnored
            dynloadDir.mkdirs();
        }
        if (pyftdiSo.exists()) {
            linkTool(new File(siteDir, "_ftdi1.so"), pyftdiSo);
        }
        if (versionMatches && stdlibZip.isFile() && stdlibZip.length() > 100_000L
                && ftdiPy.isFile() && ftdiPy.length() > 1_000L) {
            return true;
        }
        AssetManager assets = context.getAssets();
        if (!copyAssetOverwrite(assets, "python/python314.zip", stdlibZip)) {
            return false;
        }
        if (!copyAssetOverwrite(assets, "python/site-packages/ftdi1.py", ftdiPy)) {
            return false;
        }
        prefs.edit().putString(KEY_PYTHON_RUNTIME_VER, PYTHON_RUNTIME_VERSION).apply();
        return true;
    }

    /** Variables de entorno estándar para el intérprete Python 3.14 embebido y pyftdi1. */
    public static String[] buildPythonEnvironment(Context context) {
        File filesDir = context.getFilesDir();
        File usrDir = new File(filesDir, "usr");
        File usrLib = new File(usrDir, "lib");
        File stdlibZip = new File(usrLib, "python314.zip");
        File siteDir = new File(usrLib, "python3.14/site-packages");
        String path = new File(usrDir, "bin").getAbsolutePath()
                + ":" + new File(usrDir, "sbin").getAbsolutePath()
                + ":/system/bin:/vendor/bin";
        return new String[]{
                "PYTHONHOME=" + usrDir.getAbsolutePath(),
                "PYTHONPATH=" + stdlibZip.getAbsolutePath() + ":" + siteDir.getAbsolutePath() + ":.",
                "PYTHONDONTWRITEBYTECODE=1",
                "PYTHONUTF8=1",
                "PYTHONIOENCODING=utf-8",
                "HOME=" + filesDir.getAbsolutePath(),
                "TMPDIR=" + context.getCacheDir().getAbsolutePath(),
                "PATH=" + path
        };
    }

    private static boolean copyAssetOverwrite(AssetManager assets, String assetPath, File destFile) {
        File parent = destFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        File temp = new File(parent, destFile.getName() + ".tmp");
        try (InputStream in = assets.open(assetPath);
             FileOutputStream out = new FileOutputStream(temp)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (IOException e) {
            // noinspection ResultOfMethodCallIgnored
            temp.delete();
            Log.e(TAG, "Error extrayendo asset " + assetPath + ": " + e.getMessage());
            return false;
        }
        if (destFile.exists()) {
            // noinspection ResultOfMethodCallIgnored
            destFile.delete();
        }
        if (!temp.renameTo(destFile)) {
            boolean ok = copyFile(temp, destFile);
            // noinspection ResultOfMethodCallIgnored
            temp.delete();
            return ok;
        }
        return true;
    }

    /** Extrae bajo demanda {@code assets/avrdude/avrdude.conf} en {@code usr/etc/avrdude.conf}. */
    public static synchronized File ensureAvrdudeConfigReady(Context context) {
        if (context == null) return null;
        File etcDir = new File(context.getFilesDir(), "usr/etc");
        File target = new File(etcDir, "avrdude.conf");
        if (target.isFile() && target.length() > 10_000L) {
            return target;
        }
        if (!etcDir.exists() && !etcDir.mkdirs()) return null;
        File temp = new File(etcDir, "avrdude.conf.tmp");
        try (InputStream in = context.getAssets().open("avrdude/avrdude.conf");
             FileOutputStream out = new FileOutputStream(temp)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            Log.w(TAG, "avrdude.conf no disponible en assets: " + e.getMessage());
            return null;
        }
        if (target.exists()) target.delete();
        if (!temp.renameTo(target)) {
            boolean ok = copyFile(temp, target);
            temp.delete();
            return ok ? target : null;
        }
        return target;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        }
        return sb.toString();
    }

    private static File resolveNativeLibrary(File nativeLibDir, String runtimeSoname) {
        for (String candidate : getNativeCandidates(runtimeSoname)) {
            File file = new File(nativeLibDir, candidate);
            if (file.exists()) {
                return file;
            }
        }
        return null;
    }

    private static List<String> getNativeCandidates(String runtimeSoname) {
        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(runtimeSoname);

        if ("libusb-1.0.so".equals(runtimeSoname)) {
            candidates.add("libusb_1_0.so");
        }

        int soMarker = runtimeSoname.indexOf(".so.");
        if (soMarker > 0) {
            String base = runtimeSoname.substring(0, soMarker);
            String suffix = runtimeSoname.substring(soMarker + 4).replace('.', '_');
            candidates.add(base + "_" + suffix + ".so");
        }

        return new ArrayList<>(candidates);
    }

    private static boolean linkTool(File linkPath, File target) {
        if (!target.exists()) {
            Log.e(TAG, "Librería nativa faltante. Imposible enlazar: " + target.getAbsolutePath());
            return false;
        }

        try {
            // Validar si es un symlink correcto
            if (linkPath.exists() && linkPath.getCanonicalPath().equals(target.getCanonicalPath())) {
                return true; // Ya existe y apunta correctamente
            }
            // Eliminar si existe un enlace roto (al actualizar APK se desfasan las rutas
            // base de nativeLibraryDir)
            linkPath.delete();
            // Crear nuevo symlink
            Os.symlink(target.getAbsolutePath(), linkPath.getAbsolutePath());
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Symlink falló para " + linkPath.getName() + " -> " + target.getName()
                    + ": " + e.getMessage() + ". Intentando fallback por copia...");
            return copyFile(target, linkPath);
        }
    }

    private static boolean copyFile(File source, File dest) {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        try (InputStream in = new java.io.FileInputStream(source);
                OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            // Si es herramienta de ejecución, forzar permiso de ejecución.
            File binParent = dest.getParentFile();
            String parentName = binParent != null ? binParent.getName() : "";
            if ("bin".equals(parentName) || "sbin".equals(parentName)) {
                // noinspection ResultOfMethodCallIgnored
                dest.setExecutable(true, true);
            }
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Error copiando archivo de fallback: " + e.getMessage());
            return false;
        }
    }
}
