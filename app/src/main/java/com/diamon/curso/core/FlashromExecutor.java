package com.diamon.curso.core;

import android.content.Context;
import android.util.Log;

import com.diamon.curso.R;
import java.io.File;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FlashromExecutor {
    private static final String TAG = "FlashromExecutor";

    // JNI: duplica el FD USB sin O_CLOEXEC para que sea heredable por procesos hijos
    private static native int dupFdForChild(int fd);
    // JNI: cierra el FD duplicado tras finalizar flashrom
    private static native void closeDupedFd(int fd);

    // Native process control to bypass ProcessBuilder FD closure
    private static native int[] startNativeProcess(String executable, String[] args, int usbFd,
                                                   String ldLibraryPath, String languageTag,
                                                   String workingDir, String[] extraEnv);
    private static native int waitForNativeProcess(int pid);
    private static native void terminateNativeProcess(int pid);

    private static boolean nativeLibraryLoaded = false;
    static {
        try {
            System.loadLibrary("curso");
            nativeLibraryLoaded = true;
        } catch (UnsatisfiedLinkError e) {
            Log.e(TAG, "Error cargando librería nativa: " + e.getMessage());
        }
    }

    public static boolean isNativeLibraryLoaded() {
        return nativeLibraryLoaded;
    }

    public interface Callback {
        void log(String message);
        void onProcessOutput(String chunk);
        void onProcessStarted();
        default void onProcessIdle() {}
        void onProcessFinished(int exitCode, String[] args);
        default void onProcessFinished(int exitCode, String[] args, String fullOutput) {
            onProcessFinished(exitCode, args);
        }
        void onAmbiguityDetected(String[] args, List<String> suggestedChips);
    }

    /** Lista cerrada de ejecutables nativos autorizados por la aplicación. */
    private static final java.util.Set<String> ALLOWED_EXECUTABLES = java.util.Collections.unmodifiableSet(
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "flashrom", "libflashrom_bin.so",
                    "ch341eeprom", "libch341eeprom.so",
                    "ch347eeprom", "libch347eeprom.so",
                    "ft232heeprom", "libft232heeprom.so",
                    "memtool", "libmemtool.so",
                    "minipro", "libminipro_bin.so",
                    "avrdude", "libavrdude_bin.so",
                    "espflasher", "libespflasher_bin.so",
                    "ftdi_eeprom", "libftdi_eeprom.so",
                    "python", "python3", "libpython3_bin.so",
                    "lspci", "liblspci.so",
                    "setpci", "libsetpci.so",
                    "pcilmr", "libpcilmr.so"
            )));

    public static boolean isAllowedExecutable(File binary) {
        return binary != null && ALLOWED_EXECUTABLES.contains(binary.getName());
    }

    private final Context context;
    private final Callback callback;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean running;
    private volatile boolean cancelled;
    private volatile int currentPid = -1;

    public FlashromExecutor(Context context, Callback callback) {
        this.context = context;
        this.callback = callback;
    }

    public static class AmbiguityInfo {
        public final boolean multipleChipsFound;
        public final List<String> suggestedChips;
        public final List<String> detectedChips;

        public AmbiguityInfo(boolean multipleChipsFound, List<String> suggestedChips) {
            this(multipleChipsFound, suggestedChips, java.util.Collections.emptyList());
        }

        private AmbiguityInfo(boolean multipleChipsFound, List<String> suggestedChips, List<String> detectedChips) {
            this.detectedChips = detectedChips;
            this.multipleChipsFound = multipleChipsFound;
            this.suggestedChips = suggestedChips != null ? suggestedChips : new ArrayList<>();
        }
    }

    /**
     * Aplica la preferencia "Verificar escritura": si está desactivada y los
     * argumentos contienen una escritura (-w/--write), añade -n (--noverify)
     * salvo que el usuario ya haya indicado -n/--noverify explícitamente.
     * Si está activada deja los argumentos intactos para que flashrom verifique.
     */
    public static String[] applyVerifyWritePreference(String[] args, boolean verifyWrite) {
        if (args == null) {
            return new String[0];
        }
        if (verifyWrite) {
            return args;
        }
        List<String> list = new ArrayList<>(java.util.Arrays.asList(args));
        boolean hasWrite = false;
        boolean hasNoVerify = false;
        for (String arg : list) {
            if ("-w".equals(arg) || "--write".equals(arg) || (arg != null && arg.startsWith("--write="))) {
                hasWrite = true;
            }
            if ("-n".equals(arg) || "--noverify".equals(arg)) {
                hasNoVerify = true;
            }
        }
        if (hasWrite && !hasNoVerify) {
            list.add("-n");
        }
        return list.toArray(new String[0]);
    }

    /** Comprueba si el comando ya incluye una selección explícita de chip (-c). */
    public static boolean hasChipArgument(String[] args) {
        if (args == null) return false;
        for (String arg : args) {
            if ("-c".equals(arg)) return true;
        }
        return false;
    }

    /**
     * Devuelve una copia del comando con {@code -c <chip>}.
     *
     * Si ya existe un {@code -c}, reemplaza su valor. Si no existe, inserta la
     * selección justo después del par {@code -p <programador>} para que
     * flashrom reciba el argumento en una posición válida.
     */
    public static String[] withChipArgument(String[] args, String chip) {
        if (args == null || args.length == 0 || chip == null || chip.trim().isEmpty()) {
            return args;
        }

        String chipName = chip.trim();
        List<String> result = new ArrayList<>();
        boolean replaced = false;

        for (int i = 0; i < args.length; i++) {
            if ("-c".equals(args[i])) {
                result.add("-c");
                result.add(chipName);
                if (i + 1 < args.length) i++; // omitir el valor anterior
                replaced = true;
            } else {
                result.add(args[i]);
            }
        }

        if (!replaced) {
            int insertAt = -1;
            for (int i = 0; i < result.size(); i++) {
                if ("-p".equals(result.get(i)) && i + 1 < result.size()) {
                    insertAt = i + 2;
                    break;
                }
            }
            if (insertAt >= 0) {
                result.add(insertAt, "-c");
                result.add(insertAt + 1, chipName);
            } else {
                result.add(0, "-c");
                result.add(1, chipName);
            }
        }

        return result.toArray(new String[0]);
    }

    public static AmbiguityInfo parseOutputForAmbiguity(String fullOutput) {
        boolean multipleChipsFound = false;
        List<String> suggestedChips = new ArrayList<>();
        List<String> allDetectedChips = new ArrayList<>();

        if (fullOutput == null || fullOutput.isEmpty()) {
            return new AmbiguityInfo(false, suggestedChips);
        }

        String[] lines = fullOutput.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            if (line.contains("Found ") && line.contains("flash chip")) {
                int startQuote = line.indexOf('"');
                int endQuote = line.indexOf('"', startQuote + 1);
                if (startQuote != -1 && endQuote != -1) {
                    String chip = line.substring(startQuote + 1, endQuote).trim();
                    if (!chip.isEmpty() && !allDetectedChips.contains(chip)) {
                        allDetectedChips.add(chip);
                    }
                }
            }

            if (line.contains("Multiple flash chip definitions match") ||
                line.contains("Please specify which chip definition to use with the -c")) {
                multipleChipsFound = true;
                int startQuote = -1;
                while ((startQuote = line.indexOf('"', startQuote + 1)) != -1) {
                    int endQuote = line.indexOf('"', startQuote + 1);
                    if (endQuote == -1) break;
                    String chip = line.substring(startQuote + 1, endQuote).trim();
                    if (!chip.isEmpty() && !suggestedChips.contains(chip)) {
                        suggestedChips.add(chip);
                    }
                    startQuote = endQuote;
                }
            }
        }

        if (multipleChipsFound) {
            for (String chip : allDetectedChips) {
                if (!suggestedChips.contains(chip)) {
                    suggestedChips.add(chip);
                }
            }
        }

        return new AmbiguityInfo(multipleChipsFound, suggestedChips, allDetectedChips);
    }

    public synchronized void abort() {
        cancelled = true;
        if (!nativeLibraryLoaded) return;
        int pid = currentPid;
        if (pid > 0) {
            try {
                terminateNativeProcess(pid);
                callback.log(context.getString(R.string.str_log_process_aborted));
            } catch (Exception e) {
                callback.log(context.getString(R.string.str_log_err_stop_native_process, e.getMessage()));
            }
            currentPid = -1;
        }
    }

    public synchronized boolean isRunning() {
        return running;
    }

    /** Ejecuta la herramienta en el directorio activo de la terminal. */
    public void execute(File binary, String[] args, int currentFd, boolean needsPty, File workingDir) {
        execute(binary, args, currentFd, needsPty, workingDir, false, null);
    }

    public void execute(File binary, String[] args, int currentFd, boolean needsPty,
                        File workingDir, boolean verifyRead) {
        execute(binary, args, currentFd, needsPty, workingDir, verifyRead, null);
    }

    public synchronized void execute(File binary, String[] args, int currentFd, boolean needsPty,
                                     File workingDir, boolean verifyRead, String[] extraEnv) {
        if (!nativeLibraryLoaded) {
            callback.log(context.getString(R.string.str_err_native_unavailable));
            callback.onProcessFinished(-1, args);
            return;
        }
        if (!binary.isFile()) {
            callback.log(context.getString(R.string.str_err_native_missing, binary.getName()));
            callback.onProcessFinished(-1, args, "");
            return;
        }
        if (!isAllowedExecutable(binary)) {
            callback.log("Executable not in approved allowlist: " + binary.getName());
            callback.onProcessFinished(-1, args, "");
            return;
        }

        File workDir = workingDir != null && workingDir.isDirectory()
                ? workingDir : context.getFilesDir();
        if (running) {
            callback.log(context.getString(R.string.v2_operation_locked));
            return;
        }
        cancelled = false;
        running = true;
        try {
            executor.execute(() -> {
                try {
                    runProcess(binary, args, currentFd, needsPty, workDir, verifyRead, extraEnv);
                } finally {
                    running = false;
                    callback.onProcessIdle();
                }
            });
        } catch (RuntimeException error) {
            running = false;
            throw error;
        }
    }

    /** Solo los atajos de lectura simple de Flashrom solicitan esta segunda pasada. */
    public static String[] verifyReadArgs(String[] args) {
        String[] check = args.clone();
        for (int i = 0; i + 1 < args.length; i++) {
            if ("-r".equals(args[i]) || "--read".equals(args[i])) {
                if ("-".equals(args[i + 1]) || args[i + 1].startsWith("-")) return null;
                check[i] = "-v";
                return check;
            }
        }
        return null;
    }

    private void runProcess(File binary, String[] args, int currentFd, boolean needsPty,
                            File workingDir, boolean verifyRead, String[] extraEnv) {
        int inheritableFd = -1;

        try {
            String jniLibs = context.getApplicationInfo().nativeLibraryDir;
            String ldPath = jniLibs + ":" + new File(context.getFilesDir(), "usr/lib").getAbsolutePath();

            if (!needsPty && currentFd >= 0) {
                inheritableFd = dupFdForChild(currentFd);
            }

            int fdToPass = inheritableFd >= 0 ? inheritableFd : (needsPty ? -1 : currentFd);

            callback.onProcessStarted();

            StringBuilder fullOutputCollector = new StringBuilder();
            int exitCode = runChild(binary, args, fdToPass, ldPath, workingDir, extraEnv, fullOutputCollector);
            String fullOutput = fullOutputCollector.toString();
            if ("libflashrom_bin.so".equals(binary.getName()) || "flashrom".equals(binary.getName())) {
                AmbiguityInfo ambiguity = parseOutputForAmbiguity(fullOutput);
                if (ambiguity.multipleChipsFound) {
                    callback.onAmbiguityDetected(args, ambiguity.suggestedChips);
                    return;
                }
                String[] check = verifyRead && exitCode == 0 && !cancelled ? verifyReadArgs(args) : null;
                if (check != null) {
                    callback.log(context.getString(R.string.flashrom_notification_verifying));
                    exitCode = runChild(binary, check, fdToPass, ldPath, workingDir, extraEnv, fullOutputCollector);
                    fullOutput = fullOutputCollector.toString();
                }
            }

            callback.onProcessFinished(cancelled ? -1 : exitCode, args, fullOutput);

        } catch (Exception e) {
            Log.e(TAG, "Error fatal ejecutando flashrom", e);
            callback.log(context.getString(R.string.str_err_native_process, e.getMessage()));
            callback.log(stackTrace(e));
            synchronized (this) {
                currentPid = -1;
            }
            callback.onProcessFinished(-1, args, "");
        } finally {
            if (inheritableFd >= 0) {
                closeDupedFd(inheritableFd);
                Log.i(TAG, "FD duplicado " + inheritableFd + " cerrado");
            }
        }
    }

    private int runChild(File binary, String[] args, int fdToPass, String ldPath, File workingDir,
                         String[] extraEnv, StringBuilder fullOutputCollector) throws java.io.IOException {
        try {
            // Start process natively to prevent ProcessBuilder from closing the file descriptor
            String languageTag = context.getResources().getConfiguration().getLocales().get(0).toLanguageTag();
            int[] processInfo;
            synchronized (this) {
                if (cancelled) return -1;
                processInfo = startNativeProcess(binary.getAbsolutePath(), args, fdToPass, ldPath,
                    languageTag, workingDir.getAbsolutePath(), extraEnv);
                if (processInfo != null && processInfo[0] > 0) currentPid = processInfo[0];
            }
            if (processInfo == null || processInfo[0] <= 0) {
                callback.log(context.getString(R.string.str_log_err_start_native_process));
                return -1;
            }

            int childPid = processInfo[0];
            int readFd = processInfo[1];

            try (android.os.ParcelFileDescriptor pfd = android.os.ParcelFileDescriptor.adoptFd(readFd);
                 java.io.FileInputStream fis = new java.io.FileInputStream(pfd.getFileDescriptor());
                 InputStreamReader reader = new InputStreamReader(fis, "UTF-8")) {

                char[] buffer = new char[512];
                int charsRead;

                while ((charsRead = reader.read(buffer)) != -1) {
                    String chunk = new String(buffer, 0, charsRead);
                    callback.onProcessOutput(chunk);
                    fullOutputCollector.append(chunk);
                }
            }

            return waitForNativeProcess(childPid);
        } finally {
            synchronized (this) {
                currentPid = -1;
            }
        }
    }

    private String stackTrace(Throwable error) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        error.printStackTrace(pw);
        return sw.toString();
    }
}
