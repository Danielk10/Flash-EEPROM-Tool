package com.diamon.curso.terminal;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.diamon.curso.R;
import com.diamon.curso.utils.WorkspaceFiles;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Intérprete ligero para la terminal interactiva de la app.
 *
 * <p>Resuelve los comandos básicos tipo shell (ls, cd, pwd, cat, touch, mkdir,
 * rm, cp, mv, echo, clear, history, help) dentro del espacio de trabajo interno
 * de la aplicación y delega en {@code MainActivity} cualquier comando de
 * flashrom ({@code flashrom ...} o los atajos {@code read}, {@code write},
 * {@code verify}, {@code probe}, {@code erase} y {@code chip}) o de
 * {@code ch341eeprom} (EEPROM I2C 24Cxx), ya que esos procesos necesitan el FD
 * USB inyectado por JNI y el puente PTY cuando corresponde.</p>
 */
public class TerminalExecutor {

    private static final String TAG = "TerminalExecutor";
    private static final long MAX_CAT_BYTES = 2L * 1024L * 1024L;
    private static final int MAX_HISTORY = 200;
    private static final String ANDROID_SHELL = "/system/bin/sh";

    /** Comandos de pantalla completa o que esperan entrada del usuario y bloquearían la terminal. */
    private static final Set<String> INTERACTIVE_COMMANDS = new HashSet<>(Arrays.asList(
            "vi", "vim", "nvim", "view", "nano", "pico", "joe", "micro", "emacs",
            "ed", "ex", "less", "more", "most", "man", "top", "htop", "watch",
            "screen", "tmux", "mc", "ranger", "whiptail", "dialog", "alsamixer",
            "nmtui", "w3m", "lynx", "links", "elinks", "mutt", "irssi", "su", "passwd", "login"
    ));

    private static final Set<String> INTERACTIVE_SHELLS = new HashSet<>(Arrays.asList(
            "sh", "bash", "ash", "mksh", "zsh", "fish", "ksh"
    ));

    public interface Callback {
        void onOutput(String text);
        void onClearRequested();
        void onWorkingDirectoryChanged(File dir);
        void onFlashromCommand(String[] tokens, File workingDir);
        void onCommandFinished(int exitCode);
        default void onShellCommandStarted() {}
        default void onShellCommandFinished() {}
    }

    private final File rootDir;
    private final String rootPath;
    private final Callback callback;
    private final Handler mainHandler;
    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Object historyLock = new Object();
    private final List<String> history = new ArrayList<>();
    private volatile File currentDir;
    private volatile Process currentShellProcess;
    private volatile boolean currentShellAborted = false;
    private volatile boolean destroyed = false;

    public TerminalExecutor(Context context, Callback callback) {
        this(context.getFilesDir(), callback, new Handler(Looper.getMainLooper()),
                context.getApplicationContext());
    }

    /** Constructor sin dependencias de Android para pruebas unitarias. */
    public TerminalExecutor(File rootDir, Callback callback) {
        this(rootDir, callback, null, null);
    }

    private TerminalExecutor(File rootDir, Callback callback, Handler mainHandler, Context context) {
        File root = rootDir != null ? rootDir : new File("/");
        if (!root.exists()) {
            //noinspection ResultOfMethodCallIgnored
            root.mkdirs();
        }
        this.rootDir = canonical(root);
        this.rootPath = this.rootDir.getAbsolutePath();
        this.callback = callback;
        this.mainHandler = mainHandler;
        this.context = context;
        this.currentDir = this.rootDir;
    }

    public File getRootDir() {
        return rootDir;
    }

    public File getCurrentDir() {
        return currentDir;
    }

    public boolean setCurrentDir(File dir) {
        if (dir == null) {
            return false;
        }
        File canonical = canonical(dir);
        if (!isInsideRoot(canonical) || !canonical.exists() || !canonical.isDirectory()) {
            return false;
        }
        currentDir = canonical;
        return true;
    }

    public List<String> getHistory() {
        synchronized (historyLock) {
            return new ArrayList<>(history);
        }
    }

    public void execute(String commandLine) {
        if (destroyed) {
            return;
        }
        final String trimmed = commandLine == null ? "" : commandLine.trim();
        if (trimmed.isEmpty()) {
            postFinished(0);
            return;
        }
        synchronized (historyLock) {
            if (history.isEmpty() || !history.get(history.size() - 1).equals(trimmed)) {
                history.add(trimmed);
                while (history.size() > MAX_HISTORY) {
                    history.remove(0);
                }
            }
        }
        executor.execute(() -> {
            int exitCode;
            try {
                exitCode = runCommand(trimmed);
            } catch (Exception e) {
                Log.e(TAG, "Error ejecutando comando de terminal: " + trimmed, e);
                postOutput("Error: " + e.getMessage() + "\n");
                exitCode = 1;
            }
            postFinished(exitCode);
        });
    }

    /**
     * Detiene el comando de shell en ejecución (si lo hay) para que una
     * herramienta bloqueada no deje la terminal colgada.
     */
    public void abortCurrentCommand() {
        Process process = currentShellProcess;
        if (process == null) {
            return;
        }
        currentShellAborted = true;
        try {
            process.destroy();
        } catch (Exception ignored) {
        }
        try {
            java.lang.reflect.Method destroyForcibly =
                    Process.class.getMethod("destroyForcibly");
            destroyForcibly.invoke(process);
        } catch (Throwable ignored) {
        }
    }

    public void destroy() {
        destroyed = true;
        abortCurrentCommand();
        executor.shutdownNow();
    }

    private int runCommand(String commandLine) {
        String[] tokens = splitCommandLine(commandLine);
        if (tokens.length == 0) {
            return 0;
        }
        String interactive = findInteractiveCommand(commandLine);
        if (interactive != null) {
            postOutput(getInteractiveNotSupportedMessage(interactive));
            return 126;
        }
        String cmd = tokens[0].toLowerCase(Locale.US);
        if (isSystemShellAvailable() && hasShellOperators(commandLine)
                && !"echo".equals(cmd) && !"flashrom".equals(cmd)
                && !"./flashrom".equals(cmd) && !"flashrom_bin".equals(cmd)
                && !isFlashromShortcut(cmd) && !isCh341EepromCommand(tokens[0])) {
            return runSystemShell(commandLine);
        }
        if (isCh341EepromCommand(tokens[0])) {
            post(() -> callback.onFlashromCommand(tokens, currentDir));
            return 0;
        }
        switch (cmd) {
            case "clear":
            case "cls":
                post(() -> callback.onClearRequested());
                return 0;
            case "help":
            case "?":
                postOutput(buildHelpText());
                return 0;
            case "history":
                return printHistory();
            case "pwd":
                postOutput(getDisplayPath(currentDir) + "\n");
                return 0;
            case "cd":
                return changeDirectory(tokens);
            case "ls":
                return listFiles(tokens);
            case "cat":
                return concatenateFiles(tokens);
            case "touch":
                return touchFiles(tokens);
            case "mkdir":
                return makeDirectories(tokens);
            case "rm":
            case "del":
                return removePaths(tokens);
            case "cp":
                return copyPaths(tokens);
            case "mv":
                return movePaths(tokens);
            case "echo":
                return executeEcho(commandLine);
            case "flashrom":
            case "./flashrom":
            case "flashrom_bin":
            case "read":
            case "write":
            case "verify":
            case "erase":
            case "probe":
            case "chip":
            case "programmer":
                post(() -> callback.onFlashromCommand(tokens, currentDir));
                return 0;
            default:
                if (isSystemShellAvailable()) {
                    return runSystemShell(commandLine);
                }
                postOutput("Command not found: " + tokens[0] + ". Type 'help' to list commands.\n");
                return 127;
        }
    }

    private static boolean isFlashromShortcut(String cmd) {
        return "read".equals(cmd) || "write".equals(cmd) || "verify".equals(cmd)
                || "erase".equals(cmd) || "probe".equals(cmd) || "chip".equals(cmd)
                || "programmer".equals(cmd);
    }

    /**
     * Reconoce el binario nativo ch341eeprom por su nombre o ruta, incluyendo
     * los alias empaquetados en jniLibs ({@code ch341eeprom_bin},
     * {@code libch341eeprom.so}).
     */
    public static boolean isCh341EepromCommand(String token) {
        if (token == null || token.trim().isEmpty()) {
            return false;
        }
        String base = new File(token).getName().toLowerCase(Locale.US);
        return "ch341eeprom".equals(base) || "ch341eeprom_bin".equals(base)
                || "libch341eeprom.so".equals(base);
    }

    private boolean isSystemShellAvailable() {
        return new File(ANDROID_SHELL).canExecute();
    }

    /** Detecta operadores de shell (|, ;, <, >, &&) fuera de comillas. */
    private boolean hasShellOperators(String line) {
        boolean inDouble = false;
        boolean inSingle = false;
        boolean escape = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escape) {
                escape = false;
                continue;
            }
            if (c == '\\' && !inSingle) {
                escape = true;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }
            if (inDouble || inSingle) {
                continue;
            }
            if (c == '|' || c == ';' || c == '<' || c == '>' || c == '&') {
                return true;
            }
        }
        return false;
    }

    private int runSystemShell(String commandLine) {
        Process process = null;
        currentShellAborted = false;
        post(() -> callback.onShellCommandStarted());
        try {
            ProcessBuilder pb = new ProcessBuilder(ANDROID_SHELL, "-c", commandLine);
            pb.directory(currentDir);
            pb.redirectErrorStream(true);
            java.util.Map<String, String> env = pb.environment();
            if (env.get("PATH") == null || env.get("PATH").isEmpty()) {
                env.put("PATH", "/system/bin:/system/xbin:/vendor/bin");
            }
            env.put("HOME", rootDir.getAbsolutePath());
            process = pb.start();
            currentShellProcess = process;
            // Cerrar la entrada estándar: si el comando intenta leer de stdin
            // (menús, editores, pagers) recibe EOF en lugar de bloquear la app.
            try {
                process.getOutputStream().close();
            } catch (IOException ignored) {
            }
            try (java.io.InputStream in = process.getInputStream()) {
                byte[] buffer = new byte[2048];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    postOutput(new String(buffer, 0, n, StandardCharsets.UTF_8));
                }
            }
            int exitCode = process.waitFor();
            if (currentShellAborted) {
                postOutput(getShellAbortedMessage());
            }
            return exitCode;
        } catch (Exception e) {
            postOutput("sh: " + e.getMessage() + "\n");
            return 1;
        } finally {
            currentShellProcess = null;
            if (process != null) {
                try {
                    process.destroy();
                } catch (Exception ignored) {
                }
            }
            post(() -> callback.onShellCommandFinished());
        }
    }

    private String getInteractiveNotSupportedMessage(String command) {
        if (context != null) {
            try {
                return context.getString(R.string.terminal_interactive_not_supported, command) + "\n";
            } catch (Exception ignored) {
            }
        }
        return "Interactive command '" + command
                + "' is not supported in this embedded terminal. Use a non-interactive option or redirect its input.\n";
    }

    private String getShellAbortedMessage() {
        if (context != null) {
            try {
                return context.getString(R.string.terminal_shell_aborted) + "\n";
            } catch (Exception ignored) {
            }
        }
        return "Command aborted by user.\n";
    }

    /**
     * Devuelve el nombre del primer comando interactivo/TUI encontrado en la
     * línea (incluidos segmentos con pipes, listas y subshells simples), o null.
     */
    static String findInteractiveCommand(String commandLine) {
        if (commandLine == null || commandLine.trim().isEmpty()) {
            return null;
        }
        List<String> segments = splitShellSegments(commandLine);
        for (String segment : segments) {
            String[] tokens = splitCommandLine(segment);
            if (tokens.length == 0) continue;
            int idx = 0;
            while (idx < tokens.length && tokens[idx].contains("=")
                    && !tokens[idx].startsWith("-")) {
                idx++;
            }
            while (idx < tokens.length && ("env".equals(tokens[idx])
                    || "exec".equals(tokens[idx]) || "command".equals(tokens[idx])
                    || "nohup".equals(tokens[idx]) || "time".equals(tokens[idx]))) {
                idx++;
                while (idx < tokens.length && tokens[idx].startsWith("-")) idx++;
            }
            if (idx >= tokens.length) continue;
            String base = new File(tokens[idx]).getName().toLowerCase(Locale.US);
            if ("toybox".equals(base) || "busybox".equals(base)) {
                idx++;
                if (idx >= tokens.length) continue;
                base = tokens[idx].toLowerCase(Locale.US);
            }
            if (INTERACTIVE_COMMANDS.contains(base)) {
                return base;
            }
            if (INTERACTIVE_SHELLS.contains(base)) {
                boolean hasCommandFlag = false;
                for (int i = idx + 1; i < tokens.length; i++) {
                    if ("-c".equals(tokens[i])) {
                        hasCommandFlag = true;
                        break;
                    }
                }
                if (!hasCommandFlag) {
                    return base;
                }
            }
            if ("logcat".equals(base)) {
                boolean finite = false;
                for (int i = idx + 1; i < tokens.length; i++) {
                    String arg = tokens[i];
                    if ("-d".equals(arg) || "-c".equals(arg) || "-g".equals(arg)
                            || arg.startsWith("-t")) {
                        finite = true;
                        break;
                    }
                }
                if (!finite) {
                    return base;
                }
            }
        }
        return null;
    }

    private static List<String> splitShellSegments(String line) {
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inDouble = false;
        boolean inSingle = false;
        boolean escape = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escape) {
                current.append(c);
                escape = false;
                continue;
            }
            if (c == '\\' && !inSingle) {
                current.append(c);
                escape = true;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                current.append(c);
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                current.append(c);
                continue;
            }
            if (!inDouble && !inSingle
                    && (c == ';' || c == '|' || c == '&' || c == '\n')) {
                segments.add(current.toString());
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        segments.add(current.toString());
        return segments;
    }

    private int printHistory() {
        List<String> snapshot;
        synchronized (historyLock) {
            snapshot = new ArrayList<>(history);
        }
        if (snapshot.isEmpty()) {
            postOutput("(no history)\n");
            return 0;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < snapshot.size(); i++) {
            sb.append(String.format(Locale.US, "%4d  %s\n", i + 1, snapshot.get(i)));
        }
        postOutput(sb.toString());
        return 0;
    }

    private int changeDirectory(String[] tokens) {
        String raw = tokens.length < 2 ? "~" : tokens[1];
        File target;
        if (raw.equals("~")) {
            target = rootDir;
        } else {
            target = resolveFile(raw);
        }
        if (target == null || isSystemPath(target) || !target.exists() || !target.isDirectory()) {
            postOutput("Error: Invalid directory: " + raw + "\n");
            return 1;
        }
        currentDir = target;
        post(() -> callback.onWorkingDirectoryChanged(currentDir));
        postOutput(getDisplayPath(currentDir) + "\n");
        return 0;
    }

    private int listFiles(String[] tokens) {
        boolean showHidden = false;
        List<String> targets = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.startsWith("-") && token.length() > 1) {
                if (token.contains("a")) {
                    showHidden = true;
                }
            } else {
                targets.add(token);
            }
        }
        if (targets.isEmpty()) {
            targets.add(".");
        }

        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        boolean multiple = targets.size() > 1;
        for (int t = 0; t < targets.size(); t++) {
            String targetName = targets.get(t);
            File dir = resolveFile(targetName);
            if (dir == null || isSystemPath(dir) || !dir.exists() || !dir.isDirectory()) {
                out.append("ls: cannot access '").append(targetName)
                        .append("': No such file or directory\n");
                exitCode = 1;
                continue;
            }
            if (multiple) {
                out.append(targetName).append(":\n");
            }
            File[] files = dir.listFiles();
            if (files == null) {
                out.append("(empty)\n");
                continue;
            }
            Arrays.sort(files, (a, b) -> {
                if (a.isDirectory() && !b.isDirectory()) return -1;
                if (!a.isDirectory() && b.isDirectory()) return 1;
                return a.getName().compareToIgnoreCase(b.getName());
            });
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            boolean any = false;
            StringBuilder listing = new StringBuilder();
            for (File f : files) {
                if (shouldHideFromListing(dir, f, showHidden)) {
                    continue;
                }
                any = true;
                String perms = (f.isDirectory() ? "d" : "-")
                        + (f.canRead() ? "r" : "-")
                        + (f.canWrite() ? "w" : "-")
                        + (f.canExecute() ? "x" : "-");
                String size = f.isDirectory() ? "<DIR>" : formatFileSize(f.length());
                String date = sdf.format(new Date(f.lastModified()));
                listing.append(String.format(Locale.US, "%s %8s  %s  %s\n",
                        perms, size, date, f.getName()));
            }
            if (!any) {
                out.append("(empty)\n");
            } else {
                out.append(listing);
            }
            if (multiple && t + 1 < targets.size()) {
                out.append("\n");
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int concatenateFiles(String[] tokens) {
        if (tokens.length < 2) {
            postOutput("Usage: cat <file> [file...]\n");
            return 1;
        }
        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (int i = 1; i < tokens.length; i++) {
            String name = tokens[i];
            File f = resolveFile(name);
            if (f == null || !f.exists() || !f.isFile()) {
                out.append("cat: ").append(name).append(": No such file or directory\n");
                exitCode = 1;
                continue;
            }
            if (f.length() > MAX_CAT_BYTES) {
                out.append("cat: ").append(name).append(": File too large (max 2 MB)\n");
                exitCode = 1;
                continue;
            }
            try {
                byte[] bytes = readAllBytes(f, MAX_CAT_BYTES);
                String text = new String(bytes, StandardCharsets.UTF_8);
                out.append(text);
                if (!text.endsWith("\n")) {
                    out.append("\n");
                }
            } catch (IOException e) {
                out.append("cat: ").append(name).append(": ").append(e.getMessage()).append("\n");
                exitCode = 1;
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int touchFiles(String[] tokens) {
        if (tokens.length < 2) {
            postOutput("Usage: touch <file> [file...]\n");
            return 1;
        }
        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (int i = 1; i < tokens.length; i++) {
            String name = tokens[i];
            File f = resolveFile(name);
            if (f == null || isSystemPath(f)) {
                out.append("touch: '").append(name).append("': Permission denied\n");
                exitCode = 1;
                continue;
            }
            try {
                if (f.exists()) {
                    if (f.setLastModified(System.currentTimeMillis())) {
                        out.append("Updated timestamp: ").append(f.getName()).append("\n");
                    } else {
                        out.append("touch: could not update ").append(name).append("\n");
                        exitCode = 1;
                    }
                } else {
                    File parent = f.getParentFile();
                    if (parent != null && !parent.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    }
                    if (f.createNewFile()) {
                        out.append("Created file: ").append(f.getName()).append("\n");
                    } else {
                        out.append("Error creating file: ").append(name).append("\n");
                        exitCode = 1;
                    }
                }
            } catch (IOException e) {
                out.append("Error: ").append(e.getMessage()).append("\n");
                exitCode = 1;
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int makeDirectories(String[] tokens) {
        boolean parents = false;
        List<String> dirs = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            if ("-p".equals(tokens[i]) || "-pv".equals(tokens[i])) {
                parents = true;
            } else {
                dirs.add(tokens[i]);
            }
        }
        if (dirs.isEmpty()) {
            postOutput("Usage: mkdir [-p] <dir> [dir...]\n");
            return 1;
        }
        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (String name : dirs) {
            File d = resolveFile(name);
            if (d == null || isSystemPath(d)) {
                out.append("mkdir: '").append(name).append("': Permission denied\n");
                exitCode = 1;
                continue;
            }
            if (d.exists()) {
                if (parents && d.isDirectory()) {
                    continue;
                }
                out.append("Error: Already exists: ").append(name).append("\n");
                exitCode = 1;
                continue;
            }
            boolean ok = parents ? d.mkdirs() : d.mkdir();
            if (ok) {
                out.append("Directory created: ").append(d.getName()).append("\n");
            } else {
                out.append("Error creating directory: ").append(name).append("\n");
                exitCode = 1;
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int removePaths(String[] tokens) {
        if (tokens.length < 2) {
            postOutput("Usage: rm [-r|-rf] <path> [path...]\n");
            return 1;
        }
        boolean recursive = false;
        List<String> targets = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            String tok = tokens[i];
            if (tok.startsWith("-") && tok.length() > 1) {
                if (tok.contains("r") || tok.contains("R")) {
                    recursive = true;
                }
            } else {
                targets.add(tok);
            }
        }
        if (targets.isEmpty()) {
            postOutput("Usage: rm [-r|-rf] <path> [path...]\n");
            return 1;
        }
        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (String name : targets) {
            File f = resolveFile(name);
            if (f == null) {
                out.append("Error: Path escapes workspace: ").append(name).append("\n");
                exitCode = 1;
                continue;
            }
            if (!f.exists()) {
                out.append("Error: Not found: ").append(name).append("\n");
                exitCode = 1;
                continue;
            }
            if (isProtected(f)) {
                out.append("Error: Protected path: ").append(name).append("\n");
                exitCode = 1;
                continue;
            }
            if (f.isDirectory() && !recursive) {
                out.append("Error: Is a directory (use rm -rf): ").append(name).append("\n");
                exitCode = 1;
                continue;
            }
            boolean wasDirectory = f.isDirectory();
            boolean ok = recursive ? deleteRecursively(f) : f.delete();
            if (ok) {
                out.append(wasDirectory ? "Deleted recursively: " : "Deleted: ")
                        .append(name).append("\n");
            } else {
                out.append("Error deleting: ").append(name).append("\n");
                exitCode = 1;
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int copyPaths(String[] tokens) {
        boolean recursive = false;
        List<String> operands = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            String tok = tokens[i];
            if (tok.startsWith("-") && tok.length() > 1) {
                if (tok.contains("r") || tok.contains("R")) {
                    recursive = true;
                }
            } else {
                operands.add(tok);
            }
        }
        if (operands.size() < 2) {
            postOutput("Usage: cp [-r] <source> [source...] <destination>\n");
            return 1;
        }
        String dstName = operands.remove(operands.size() - 1);
        File dst = resolveFile(dstName);
        if (dst == null || isSystemPath(dst)) {
            postOutput("Error: Invalid destination: " + dstName + "\n");
            return 1;
        }
        if (dst.isFile()) {
            if (operands.size() > 1) {
                postOutput("Error: Target is not a directory: " + dstName + "\n");
                return 1;
            }
            if (dstName.endsWith("/")) {
                postOutput("Error: Invalid destination: " + dstName + "\n");
                return 1;
            }
        } else if (!dst.exists()) {
            // Si el destino termina en /, debe ser directorio
            if (dstName.endsWith("/") || operands.size() > 1) {
                if (!dst.mkdirs()) {
                    postOutput("Error: Cannot create directory: " + dstName + "\n");
                    return 1;
                }
            }
        }

        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (String srcName : operands) {
            File src = resolveFile(srcName);
            if (src == null || !src.exists()) {
                out.append("Error: Source not found: ").append(srcName).append("\n");
                exitCode = 1;
                continue;
            }
            if (isProtected(src)) {
                out.append("Error: Protected path: ").append(srcName).append("\n");
                exitCode = 1;
                continue;
            }
            File target;
            if (dst.exists() && dst.isDirectory()) {
                target = new File(dst, src.getName());
            } else {
                target = dst;
            }
            if (target == dst && operands.size() > 1) {
                out.append("Error: Target is not a directory: ").append(dstName).append("\n");
                exitCode = 1;
                continue;
            }
            if (src.isDirectory() && !recursive) {
                out.append("Error: Cannot copy directories (use cp -r): ").append(srcName).append("\n");
                exitCode = 1;
                continue;
            }
            try {
                String srcPath = src.getCanonicalPath();
                String targetPath = target.getCanonicalPath();
                if (srcPath.equals(targetPath) || targetPath.startsWith(srcPath + File.separator)) {
                    out.append("Error: Cannot copy '").append(srcName).append("' into itself\n");
                    exitCode = 1;
                    continue;
                }
            } catch (IOException ignored) {
            }
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            boolean ok = src.isDirectory() ? copyRecursively(src, target) : copySingleFile(src, target);
            if (ok) {
                out.append("Copied: ").append(src.getName()).append(" -> ").append(target.getName()).append("\n");
            } else {
                out.append("Error copying file: ").append(srcName).append("\n");
                exitCode = 1;
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int movePaths(String[] tokens) {
        List<String> operands = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            String tok = tokens[i];
            if (tok.startsWith("-") && tok.length() > 1) {
                continue;
            }
            operands.add(tok);
        }
        if (operands.size() < 2) {
            postOutput("Usage: mv <source> [source...] <destination>\n");
            return 1;
        }
        String dstName = operands.remove(operands.size() - 1);
        File dst = resolveFile(dstName);
        if (dst == null || isSystemPath(dst)) {
            postOutput("Error: Invalid destination: " + dstName + "\n");
            return 1;
        }
        if (operands.size() > 1 && (!dst.exists() || !dst.isDirectory())) {
            postOutput("Error: Target is not a directory: " + dstName + "\n");
            return 1;
        }
        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (String srcName : operands) {
            File src = resolveFile(srcName);
            if (src == null || !src.exists()) {
                out.append("Error: Source not found: ").append(srcName).append("\n");
                exitCode = 1;
                continue;
            }
            if (isProtected(src)) {
                out.append("Error: Protected path: ").append(srcName).append("\n");
                exitCode = 1;
                continue;
            }
            File target = (dst.exists() && dst.isDirectory()) ? new File(dst, src.getName()) : dst;
            if (isSystemPath(target)) {
                out.append("Error: Protected path: ").append(target.getName()).append("\n");
                exitCode = 1;
                continue;
            }
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            boolean ok = src.renameTo(target);
            if (!ok) {
                // Fallback copiar y borrar (mismo sandbox, por si cambia el sistema de archivos)
                ok = src.isDirectory() ? copyRecursively(src, target) : copySingleFile(src, target);
                if (ok) {
                    deleteRecursively(src);
                }
            }
            if (ok) {
                out.append("Moved: ").append(src.getName()).append(" -> ").append(target.getName()).append("\n");
            } else {
                out.append("Error moving: ").append(srcName).append("\n");
                exitCode = 1;
            }
        }
        postOutput(out.toString());
        return exitCode;
    }

    private int executeEcho(String commandLine) {
        String trimmed = commandLine.trim();
        String afterEcho = trimmed.length() > 4 ? trimmed.substring(4).trim() : "";
        if (afterEcho.isEmpty()) {
            postOutput("\n");
            return 0;
        }
        int[] redirect = findRedirect(afterEcho);
        String contentPart = afterEcho;
        String targetPart = null;
        boolean append = false;
        if (redirect != null) {
            contentPart = afterEcho.substring(0, redirect[0]).trim();
            append = redirect[1] == 2;
            targetPart = afterEcho.substring(redirect[0] + redirect[1]).trim();
        }
        String content = decodeEscapes(stripOuterQuotes(contentPart));
        if (targetPart == null) {
            postOutput(content + "\n");
            return 0;
        }
        String targetName = stripOuterQuotes(targetPart);
        if (targetName.isEmpty()) {
            postOutput("Usage: echo <text> [> file | >> file]\n");
            return 1;
        }
        File target = resolveFile(targetName);
        if (target == null || isSystemPath(target)) {
            postOutput("Error: Path escapes workspace or is protected: " + targetName + "\n");
            return 1;
        }
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        try (FileOutputStream fos = new FileOutputStream(target, append)) {
            fos.write((content + "\n").getBytes(StandardCharsets.UTF_8));
            postOutput((append ? "Appended to " : "Written to ") + target.getName() + "\n");
            return 0;
        } catch (IOException e) {
            postOutput("Error writing file: " + e.getMessage() + "\n");
            return 1;
        }
    }

    private int[] findRedirect(String text) {
        boolean inDouble = false;
        boolean inSingle = false;
        boolean escape = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escape) {
                escape = false;
                continue;
            }
            if (c == '\\' && !inSingle) {
                escape = true;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }
            if (!inDouble && !inSingle && c == '>') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '>') {
                    return new int[] { i, 2 };
                }
                return new int[] { i, 1 };
            }
        }
        return null;
    }

    private static String stripOuterQuotes(String text) {
        String t = text.trim();
        if (t.length() >= 2) {
            char first = t.charAt(0);
            char last = t.charAt(t.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return t.substring(1, t.length() - 1);
            }
        }
        return t;
    }

    private static String decodeEscapes(String text) {
        return text.replace("\\n", "\n").replace("\\t", "\t");
    }

    private boolean copySingleFile(File src, File dst) {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Error copiando " + src, e);
            return false;
        }
    }

    private boolean copyRecursively(File src, File dst) {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) {
                return false;
            }
            File[] children = src.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!copyRecursively(child, new File(dst, child.getName()))) {
                        return false;
                    }
                }
            }
            return true;
        }
        return copySingleFile(src, dst);
    }

    private boolean deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return true;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        return file.delete();
    }

    public String getDisplayPath(File dir) {
        if (dir == null) {
            return "~";
        }
        String path = canonical(dir).getAbsolutePath();
        if (path.equals(rootPath)) {
            return "~";
        }
        if (path.startsWith(rootPath + File.separator)) {
            return "~" + path.substring(rootPath.length());
        }
        return path;
    }

    public static String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private File resolveFile(String path) {
        if (path == null || path.isEmpty()) {
            return currentDir;
        }
        File candidate;
        if (path.equals("~")) {
            candidate = rootDir;
        } else if (path.startsWith("~/")) {
            candidate = new File(rootDir, path.substring(2));
        } else if (path.equals("/")) {
            candidate = rootDir;
        } else if (path.equals(rootPath) || path.startsWith(rootPath + File.separator)) {
            candidate = new File(path);
        } else if (path.startsWith("/")) {
            // Rutas absolutas dentro del sandbox: /foo = ~/foo
            candidate = new File(rootDir, path.substring(1));
        } else {
            candidate = new File(currentDir, path);
        }
        File canonical = canonical(candidate);
        return isInsideRoot(canonical) ? canonical : null;
    }

    private boolean isInsideRoot(File file) {
        String path = canonical(file).getAbsolutePath();
        return path.equals(rootPath) || path.startsWith(rootPath + File.separator);
    }

    /** No se puede borrar ni mover la raíz del sandbox ni las rutas del sistema. */
    private boolean isProtected(File file) {
        String path = canonical(file).getAbsolutePath();
        return path.equals(rootPath) || isSystemPath(file);
    }

    /** Las rutas internas de la app/runtime no se pueden modificar ni listar. */
    private boolean isSystemPath(File file) {
        return WorkspaceFiles.isSystemPath(rootDir, file);
    }

    private boolean shouldHideFromListing(File dir, File f, boolean showHidden) {
        // Las carpetas/archivos internos del sistema nunca se listan, ni con -a.
        if (WorkspaceFiles.isSystemEntry(rootDir, f)) {
            return true;
        }
        String name = f.getName();
        if (name.startsWith(".") && !showHidden) {
            return true;
        }
        return false;
    }

    private static File canonical(File file) {
        try {
            return file.getCanonicalFile();
        } catch (IOException e) {
            return file.getAbsoluteFile();
        }
    }

    private static byte[] readAllBytes(File file, long maxBytes) throws IOException {
        long len = file.length();
        if (len > maxBytes) {
            throw new IOException("File too large");
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) len];
            int offset = 0;
            while (offset < data.length) {
                int n = in.read(data, offset, data.length - offset);
                if (n < 0) {
                    break;
                }
                offset += n;
            }
            return offset == data.length ? data : Arrays.copyOf(data, offset);
        }
    }

    private void post(Runnable runnable) {
        if (mainHandler != null) {
            mainHandler.post(runnable);
        } else {
            runnable.run();
        }
    }

    private void postOutput(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        post(() -> callback.onOutput(text));
    }

    private void postFinished(int exitCode) {
        post(() -> callback.onCommandFinished(exitCode));
    }

    private String buildHelpText() {
        Locale locale = Locale.getDefault();
        String lang = locale.getLanguage();
        String country = locale.getCountry();
        boolean zh = lang != null && lang.toLowerCase(Locale.US).startsWith("zh");
        if (zh) {
            boolean traditional = "TW".equalsIgnoreCase(country) || "HK".equalsIgnoreCase(country)
                    || "MO".equalsIgnoreCase(country);
            if (traditional) {
                return "======================================================\n"
                        + "  Flash SPI Tool 終端機 - 可用指令\n"
                        + "======================================================\n\n"
                        + "檔案指令（沙箱 ~ = 應用程式工作區）：\n"
                        + "  pwd                          顯示目前目錄\n"
                        + "  ls [-a] [路徑...]            列出檔案與目錄\n"
                        + "  cd [路徑]                    切換目錄（~ 回到根目錄）\n"
                        + "  cat <檔案...>                顯示文字檔案內容\n"
                        + "  touch <檔案...>              建立空檔案或更新時間\n"
                        + "  mkdir [-p] <目錄...>         建立目錄\n"
                        + "  cp [-r] <來源...> <目標>     複製檔案或目錄\n"
                        + "  mv <來源...> <目標>          移動或重新命名\n"
                        + "  rm / del [-r|-rf] <路徑...> 刪除檔案或目錄\n"
                        + "  echo <文字> [> 檔案]         輸出文字或寫入檔案（>> 附加）\n"
                        + "  clear / cls                  清除終端機畫面\n"
                        + "  history                      顯示先前指令\n"
                        + "  help / ?                     顯示此說明\n\n"
                        + "FLASHROM 指令：\n"
                        + "  flashrom <參數>              以指定參數執行 flashrom\n"
                        + "  read <檔案>                  讀取晶片至指定檔案\n"
                        + "  write <檔案>                 將檔案寫入晶片\n"
                        + "  verify <檔案>                驗證檔案與晶片內容\n"
                        + "  probe                        識別連接的晶片\n"
                        + "  erase                        擦除晶片\n"
                        + "  chip [型號]                  檢視或設定晶片型號 (-c)\n"
                        + "  programmer [id]              檢視或設定目前燒錄器\n"
                        + "  可使用 flashrom 所有原生參數：-h、-L、-R、--flash-name、--flash-size、\n"
                        + "  -c、-l、-i、-x、-E、-n、-f、--ifd、--fmap-file、--read-repeated、\n"
                        + "  --progress、--wp-status、--wp-list 等。\n"
                        + "  Pro 寫保護參數（--wp-disable、--wp-enable、--wp-range、\n"
                        + "  --wp-region）需要 Pro（永久購買或影片通行證）。\n"
                        + "\n"
                        + "MULTI-FILE / REGIONS (flashrom):\n"
                        + "  flashrom -p <prog> -l layout.txt -i r1:f1.bin -i r2:f2.bin -r|-w|-v\n"
                        + "  flashrom -p <prog> -l layout.txt -x     (extraer regiones)\n"
                        + "  También: --ifd, --fmap-file <f> y --read-repeated=3 <file>\n\n"
                        + "CH341EEPROM 指令（24Cxx I2C EEPROM，僅 arm64-v8a）：\n"
                        + "  ch341eeprom -h                          顯示說明與支援的晶片\n"
                        + "  ch341eeprom -s <型號> -r|-w|-V|-e <檔案>\n"
                        + "                                  讀取、寫入、驗證或抹除 24C EEPROM\n"
                        + "  型號：24c01, 24c02, 24c04, 24c08, 24c16, 24c32, 24c64,\n"
                        + "        24c128, 24c256, 24c512, 24c1024\n"
                        + "  其他參數：-v（詳細輸出）、-d（除錯）、-p low|fast|high（速度）、\n"
                        + "            -c <0-7>（晶片選擇腳）\n"
                        + "  注意：ch341eeprom 僅封裝於 arm64-v8a；armeabi-v7a（32 位元）尚未支援。\n\n"
                        + "其他原生指令：\n"
                        + "  也可使用 Android shell 工具（grep、wc、sha256sum…）\n"
                        + "  以及管線與重定向（|、>、;、&&）。\n"
                        + "  不接受互動式/TUI 指令（vi、top、less、互動式 sh、未加 -d 的 logcat），\n"
                        + "  且 stdin 會從 /dev/null 讀取以避免卡死。\n\n"
                        + "範例：\n"
                        + "  ls\n"
                        + "  mkdir backups\n"
                        + "  cp bios.bin backups/bios_original.bin\n"
                        + "  read dump1.bin\n"
                        + "  flashrom -p ch341a_spi -r dump2.bin\n"
                        + "  flashrom -p dummy:emulate=W25Q128FV -r test.bin\n"
                        + "  ch341eeprom -s 24c256 -r eeprom.bin\n"
                        + "  ch341eeprom -s 24c256 -w eeprom.bin\n"
                        + "  write dump1.bin\n"
                        + "  echo \"hello\" > notes.txt\n"
                        + "  help\n"
                        + "  clear\n"
                        + "======================================================\n";
            }
            return "======================================================\n"
                    + "  Flash SPI Tool 终端 - 可用命令\n"
                    + "======================================================\n\n"
                    + "文件命令（沙箱 ~ = 应用工作区）：\n"
                    + "  pwd                          显示当前目录\n"
                    + "  ls [-a] [路径...]            列出文件和目录\n"
                    + "  cd [路径]                    切换目录（~ 回到根目录）\n"
                    + "  cat <文件...>                显示文本文件内容\n"
                    + "  touch <文件...>              创建空文件或更新时间\n"
                    + "  mkdir [-p] <目录...>         创建目录\n"
                    + "  cp [-r] <源...> <目标>       复制文件或目录\n"
                    + "  mv <源...> <目标>            移动或重命名\n"
                    + "  rm / del [-r|-rf] <路径...> 删除文件或目录\n"
                    + "  echo <文本> [> 文件]         输出文本或写入文件（>> 追加）\n"
                    + "  clear / cls                  清空终端屏幕\n"
                    + "  history                      显示之前的命令\n"
                    + "  help / ?                     显示此帮助\n\n"
                    + "FLASHROM 命令：\n"
                    + "  flashrom <参数>              使用指定参数运行 flashrom\n"
                    + "  read <文件>                  读取芯片到指定文件\n"
                    + "  write <文件>                 将文件写入芯片\n"
                    + "  verify <文件>                校验文件与芯片内容\n"
                    + "  probe                        识别连接的芯片\n"
                    + "  erase                        擦除芯片\n"
                    + "  chip [型号]                  查看或设置芯片型号 (-c)\n"
                    + "  programmer [id]              查看或设置当前编程器\n"
                    + "  支持 flashrom 所有原生参数：-h、-L、-R、--flash-name、--flash-size、\n"
                    + "  -c、-l、-i、-x、-E、-n、-f、--ifd、--fmap-file、--read-repeated、\n"
                    + "  --progress、--wp-status、--wp-list 等。\n"
                    + "  Pro 写保护参数（--wp-disable、--wp-enable、--wp-range、\n"
                    + "  --wp-region）需要 Pro（永久购买或视频通行证）。\n"
                    + "\n"
                    + "MULTI-FILE / REGIONS (flashrom):\n"
                    + "  flashrom -p <prog> -l layout.txt -i r1:f1.bin -i r2:f2.bin -r|-w|-v\n"
                    + "  flashrom -p <prog> -l layout.txt -x     (提取分区)\n"
                    + "  也支持：--ifd、--fmap-file <f> 和 --read-repeated=3 <file>\n\n"
                    + "CH341EEPROM 命令（24Cxx I2C EEPROM，仅 arm64-v8a）：\n"
                    + "  ch341eeprom -h                  显示帮助与支持的芯片\n"
                    + "  ch341eeprom -s <型号> -r|-w|-V|-e <文件>\n"
                    + "                                  读取、写入、校验或擦除 24C EEPROM\n"
                    + "  型号：24c01, 24c02, 24c04, 24c08, 24c16, 24c32, 24c64,\n"
                    + "        24c128, 24c256, 24c512, 24c1024\n"
                    + "  其他参数：-v（详细输出）、-d（调试）、-p low|fast|high（速度）、\n"
                    + "            -c <0-7>（片选）\n"
                    + "  注意：ch341eeprom 仅在 arm64-v8a 中打包；armeabi-v7a（32 位）暂不支持。\n\n"
                    + "其他原生命令：\n"
                    + "  也可使用 Android shell 工具（grep、wc、sha256sum…）\n"
                    + "  以及管道与重定向（|、>、;、&&）。\n"
                    + "  不接受交互式/TUI 命令（vi、top、less、交互式 sh、未加 -d 的 logcat），\n"
                    + "  且 stdin 从 /dev/null 读取以避免卡死。\n\n"
                    + "示例：\n"
                    + "  ls\n"
                    + "  mkdir backups\n"
                    + "  cp bios.bin backups/bios_original.bin\n"
                    + "  read dump1.bin\n"
                    + "  flashrom -p ch341a_spi -r dump2.bin\n"
                    + "  flashrom -p dummy:emulate=W25Q128FV -r test.bin\n"
                    + "  ch341eeprom -s 24c256 -r eeprom.bin\n"
                    + "  ch341eeprom -s 24c256 -w eeprom.bin\n"
                    + "  write dump1.bin\n"
                    + "  echo \"hello\" > notes.txt\n"
                    + "  help\n"
                    + "  clear\n"
                    + "======================================================\n";
        }
        boolean es = lang != null && lang.toLowerCase(Locale.US).startsWith("es");
        if (es) {
            return "======================================================\n"
                    + "  Terminal Flash SPI Tool - Comandos disponibles\n"
                    + "======================================================\n\n"
                    + "COMANDOS DE ARCHIVOS (sandbox ~ = espacio de trabajo):\n"
                    + "  pwd                          Mostrar directorio actual\n"
                    + "  ls [-a] [ruta...]            Listar archivos y directorios\n"
                    + "  cd [ruta]                    Cambiar de directorio (~ para inicio)\n"
                    + "  cat <archivo...>             Mostrar contenido de archivos de texto\n"
                    + "  touch <archivo...>           Crear archivo vacío o actualizar fecha\n"
                    + "  mkdir [-p] <dir...>          Crear directorio(s)\n"
                    + "  cp [-r] <origen...> <dest>   Copiar archivo(s) o directorio(s)\n"
                    + "  mv <origen...> <dest>        Mover o renombrar\n"
                    + "  rm / del [-r|-rf] <ruta...> Eliminar archivo(s) o directorio(s)\n"
                    + "  echo <texto> [> archivo]     Imprimir o escribir texto (>> para añadir)\n"
                    + "  clear / cls                  Limpiar la pantalla\n"
                    + "  history                      Ver comandos anteriores\n"
                    + "  help / ?                     Mostrar esta ayuda\n\n"
                    + "COMANDOS DE FLASHROM:\n"
                    + "  flashrom <argumentos>        Ejecuta flashrom con los argumentos dados\n"
                    + "  read <archivo>               Leer chip al archivo indicado\n"
                    + "  write <archivo>              Escribir archivo en el chip\n"
                    + "  verify <archivo>             Verificar archivo contra el chip\n"
                    + "  probe                        Identificar chip conectado\n"
                    + "  erase                        Borrar chip\n"
                    + "  chip [modelo]                Ver o fijar el modelo de chip (-c)\n"
                    + "  programmer [id]              Ver o fijar el programador actual\n"
                    + "  Se aceptan todos los parámetros nativos de flashrom: -h, -L, -R,\n"
                    + "  --flash-name, --flash-size, -c, -l, -i, -x, -E, -n, -f, --ifd,\n"
                    + "  --fmap-file, --read-repeated, --progress, --wp-status, --wp-list...\n"
                    + "  Las banderas Pro de protección de escritura (--wp-disable, --wp-enable,\n"
                    + "  --wp-range, --wp-region) requieren Pro (compra o pase de video).\n"
                    + "\n"
                    + "MULTIARCHIVO / REGIONES (flashrom):\n"
                    + "  flashrom -p <prog> -l layout.txt -i r1:f1.bin -i r2:f2.bin -r|-w|-v\n"
                    + "  flashrom -p <prog> -l layout.txt -x     (extraer regiones)\n"
                    + "  También: --ifd, --fmap-file <f> y --read-repeated=3 <file>\n\n"
                    + "COMANDOS CH341EEPROM (EEPROM I2C 24Cxx, solo arm64-v8a):\n"
                    + "  ch341eeprom -h                  Mostrar ayuda y chips soportados\n"
                    + "  ch341eeprom -s <modelo> -r|-w|-V|-e <archivo>\n"
                    + "                                  Leer, escribir, verificar o borrar una EEPROM 24C\n"
                    + "  Modelos: 24c01, 24c02, 24c04, 24c08, 24c16, 24c32, 24c64,\n"
                    + "           24c128, 24c256, 24c512, 24c1024\n"
                    + "  Otras opciones: -v (detallado), -d (depuración), -p low|fast|high (velocidad),\n"
                    + "                  -c <0-7> (chip select)\n"
                    + "  Nota: ch341eeprom solo se empaqueta para arm64-v8a; armeabi-v7a (32 bits)\n"
                    + "  aún no está soportado.\n\n"
                    + "OTROS COMANDOS NATIVOS:\n"
                    + "  También funcionan las herramientas del shell de Android (grep, wc,\n"
                    + "  sha256sum...) y las tuberías/redirecciones (|, >, ;, &&).\n"
                    + "  Los comandos interactivos/TUI (vi, top, less, sh interactivo, logcat\n"
                    + "  sin -d) se rechazan y stdin se redirige a /dev/null.\n\n"
                    + "EJEMPLOS:\n"
                    + "  ls\n"
                    + "  mkdir backups\n"
                    + "  cp bios.bin backups/bios_original.bin\n"
                    + "  read dump1.bin\n"
                    + "  flashrom -p ch341a_spi -r dump2.bin\n"
                    + "  flashrom -p dummy:emulate=W25Q128FV -r test.bin\n"
                    + "  ch341eeprom -s 24c256 -r eeprom.bin\n"
                    + "  ch341eeprom -s 24c256 -w eeprom.bin\n"
                    + "  write dump1.bin\n"
                    + "  echo \"hola\" > notas.txt\n"
                    + "  help\n"
                    + "  clear\n"
                    + "======================================================\n";
        }
        return "======================================================\n"
                + "  Flash SPI Tool Terminal - Available commands\n"
                + "======================================================\n\n"
                + "FILE COMMANDS (sandbox ~ = app workspace):\n"
                + "  pwd                          Print current directory\n"
                + "  ls [-a] [path...]            List files and directories\n"
                + "  cd [path]                    Change directory (~ for home)\n"
                + "  cat <file...>                Display text file contents\n"
                + "  touch <file...>              Create empty file or update timestamp\n"
                + "  mkdir [-p] <dir...>          Create directory(ies)\n"
                + "  cp [-r] <src...> <dst>       Copy file(s) or directory(ies)\n"
                + "  mv <src...> <dst>            Move or rename\n"
                + "  rm / del [-r|-rf] <path...> Remove file(s) or directory(ies)\n"
                + "  echo <text> [> file]         Print text or write to file (>> append)\n"
                + "  clear / cls                  Clear terminal screen\n"
                + "  history                      Show previous commands\n"
                + "  help / ?                     Display this help\n\n"
                + "FLASHROM COMMANDS:\n"
                + "  flashrom <args>              Run flashrom with the given arguments\n"
                + "  read <file>                  Read chip into the specified file\n"
                + "  write <file>                 Write file into the chip\n"
                + "  verify <file>                Verify file against the chip\n"
                + "  probe                        Identify connected flash chip\n"
                + "  erase                        Erase chip\n"
                + "  chip [model]                 Show or set chip model (-c)\n"
                + "  programmer [id]              Show or set active programmer\n"
                + "  All native flashrom flags are accepted: -h, -L, -R, --flash-name,\n"
                + "  --flash-size, -c, -l, -i, -x, -E, -n, -f, --ifd, --fmap-file,\n"
                + "  --read-repeated, --progress, --wp-status, --wp-list...\n"
                + "  Pro write-protection flags (--wp-disable, --wp-enable, --wp-range,\n"
                + "  --wp-region) require Pro (lifetime purchase or video pass).\n"
                + "\n"
                + "MULTI-FILE / REGIONS (flashrom):\n"
                + "  flashrom -p <prog> -l layout.txt -i r1:f1.bin -i r2:f2.bin -r|-w|-v\n"
                + "  flashrom -p <prog> -l layout.txt -x     (extract regions)\n"
                + "  Also: --ifd, --fmap-file <f> and --read-repeated=3 <file>\n\n"
                + "CH341EEPROM COMMANDS (24Cxx I2C EEPROM, arm64-v8a only):\n"
                + "  ch341eeprom -h                  Show help and supported chips\n"
                + "  ch341eeprom -s <model> -r|-w|-V|-e <file>\n"
                + "                                  Read, write, verify or erase a 24C EEPROM\n"
                + "  Models: 24c01, 24c02, 24c04, 24c08, 24c16, 24c32, 24c64,\n"
                + "          24c128, 24c256, 24c512, 24c1024\n"
                + "  Other flags: -v (verbose), -d (debug), -p low|fast|high (speed),\n"
                + "               -c <0-7> (chip select)\n"
                + "  Note: ch341eeprom is packaged for arm64-v8a only; armeabi-v7a (32-bit)\n"
                + "  is not supported yet.\n\n"
                + "OTHER NATIVE COMMANDS:\n"
                + "  Android shell tools (grep, wc, sha256sum...) and pipes/redirection\n"
                + "  (|, >, ;, &&) are also available.\n"
                + "  Interactive/TUI commands (vi, top, less, interactive sh, logcat\n"
                + "  without -d) are rejected and stdin is redirected from /dev/null.\n\n"
                + "EXAMPLES:\n"
                + "  ls\n"
                + "  mkdir backups\n"
                + "  cp bios.bin backups/bios_original.bin\n"
                + "  read dump1.bin\n"
                + "  flashrom -p ch341a_spi -r dump2.bin\n"
                + "  flashrom -p dummy:emulate=W25Q128FV -r test.bin\n"
                + "  ch341eeprom -s 24c256 -r eeprom.bin\n"
                + "  ch341eeprom -s 24c256 -w eeprom.bin\n"
                + "  write dump1.bin\n"
                + "  echo \"hello\" > notes.txt\n"
                + "  help\n"
                + "  clear\n"
                + "======================================================\n";
    }

    public static String[] splitCommandLine(String commandLine) {
        if (commandLine == null || commandLine.trim().isEmpty()) {
            return new String[0];
        }
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inDoubleQuotes = false;
        boolean inSingleQuotes = false;
        boolean escapeNext = false;

        for (int i = 0; i < commandLine.length(); i++) {
            char c = commandLine.charAt(i);
            if (escapeNext) {
                currentToken.append(c);
                escapeNext = false;
                continue;
            }
            if (c == '\\' && !inSingleQuotes) {
                escapeNext = true;
                continue;
            }
            if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                continue;
            }
            if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                continue;
            }
            if (Character.isWhitespace(c) && !inDoubleQuotes && !inSingleQuotes) {
                if (currentToken.length() > 0) {
                    tokens.add(currentToken.toString());
                    currentToken.setLength(0);
                }
            } else {
                currentToken.append(c);
            }
        }
        if (currentToken.length() > 0) {
            tokens.add(currentToken.toString());
        }
        return tokens.toArray(new String[0]);
    }
}
