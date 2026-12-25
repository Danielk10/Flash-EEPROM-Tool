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
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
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
 * las herramientas EEPROM I2C 24Cxx, ya que esos procesos necesitan el FD
 * USB inyectado por JNI y el puente PTY cuando corresponde.</p>
 */
public class TerminalExecutor {

    private static final String TAG = "TerminalExecutor";
    private static final long MAX_CAT_BYTES = 2L * 1024L * 1024L;
    private static final int MAX_HISTORY = 200;
    private static final String ANDROID_SHELL = "/system/bin/sh";

    /** Comandos de pantalla completa o que esperan entrada del usuario y bloquearían la terminal. */
    private static final Set<String> INTERACTIVE_COMMANDS = new HashSet<>(Arrays.asList(
            "vi", "vim", "nvim", "view", "joe", "micro", "emacs",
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
        default void onEditorCommand(String editorCmd, String fileArg, File workingDir) {}
        void onCommandFinished(int exitCode);
        default boolean canRemoveFiles() { return true; }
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

    TerminalExecutor(File rootDir, Callback callback, Handler mainHandler, Context context) {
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

    public boolean isShellRunning() { return currentShellProcess != null; }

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
            postOutput(context.getString(R.string.terminal_interactive_not_supported, interactive) + "\n");
            return 126;
        }
        String cmd = tokens[0].toLowerCase(Locale.US);
        if (NativeCommand.engine(tokens[0]) != null) {
            post(() -> callback.onFlashromCommand(tokens, currentDir));
            return 0;
        }
        if (isSystemShellAvailable() && hasShellOperators(commandLine)
                && !"echo".equals(cmd)
                && !isFlashromShortcut(cmd)) {
            return runSystemShell(commandLine);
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
            case "nano":
            case "pico":
            case "edit":
                if (tokens.length > 1 && ("-h".equals(tokens[1]) || "--help".equals(tokens[1]))) {
                    postOutput("Usage: " + cmd + " [file]\n"
                            + "Opens the built-in terminal mini-editor (Ctrl+O save, Ctrl+R load from phone, Ctrl+G run, Ctrl+X exit).\n");
                    return 0;
                }
                final String targetFile = tokens.length > 1 ? tokens[1] : null;
                post(() -> callback.onEditorCommand(cmd, targetFile, currentDir));
                return 0;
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
                postOutput(context.getString(R.string.terminal_shell_aborted) + "\n");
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
        boolean detailed = false;
        List<String> targets = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.startsWith("-") && token.length() > 1) {
                if (token.contains("l")) detailed = true;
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
                out.append(context.getString(R.string.terminal_ls_missing, targetName)).append('\n');
                exitCode = 1;
                continue;
            }
            if (multiple) {
                out.append(targetName).append(":\n");
            }
            File[] files = dir.listFiles();
            if (files == null) {
                out.append(context.getString(R.string.terminal_ls_empty)).append('\n');
                continue;
            }
            Arrays.sort(files, WorkspaceFiles.ORDER);
            SimpleDateFormat date = detailed ? new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) : null;
            boolean any = false;
            for (File file : files) {
                if (!WorkspaceFiles.isWorkspaceEntry(rootDir, file) || (!showHidden && file.isHidden())) continue;
                any = true;
                boolean directory = file.isDirectory();
                String name = file.getName();
                String lower = name.toLowerCase(Locale.ROOT);
                String type = directory ? "DIR" : lower.endsWith(".py") || lower.endsWith(".pyw") ? "PY"
                        : WorkspaceFiles.hasImageExtension(name) ? "BIN" : "FILE";
                String label = "[" + type + "]";
                out.append(String.format(Locale.ROOT, "%-6s ", label));
                if (detailed) {
                    out.append(file.canRead() ? 'r' : '-').append(file.canWrite() ? 'w' : '-')
                            .append(file.canExecute() ? 'x' : '-').append("  ")
                            .append(date.format(new Date(file.lastModified()))).append("  ");
                }
                out.append(name.replace("\n", "\\n").replace("\r", "\\r"));
                if (directory) out.append('/');
                else out.append("  ").append(formatFileSize(file.length()));
                out.append('\n');
            }
            if (!any) out.append(context.getString(R.string.terminal_ls_empty)).append('\n');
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
        if (!callback.canRemoveFiles()) {
            postOutput(context.getString(R.string.v2_operation_locked) + "\n");
            return 1;
        }
        boolean recursive = false, force = false, options = true;
        List<String> targets = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            String tok = tokens[i];
            if (options && "--".equals(tok)) {
                options = false;
            } else if (options && tok.startsWith("-") && tok.length() > 1) {
                if (!tok.matches("-[rRf]+")) {
                    postOutput(context.getString(R.string.terminal_rm_usage) + "\n");
                    return 1;
                }
                if (tok.contains("f")) force = true;
                if (tok.contains("r") || tok.contains("R")) {
                    recursive = true;
                }
            } else {
                targets.add(tok);
            }
        }
        if (targets.isEmpty()) {
            postOutput(context.getString(R.string.terminal_rm_usage) + "\n");
            return 1;
        }
        StringBuilder out = new StringBuilder();
        int exitCode = 0;
        for (String name : targets) {
            File f = resolveFile(name);
            if (f == null) {
                out.append(context.getString(R.string.terminal_rm_escape, name)).append('\n');
                exitCode = 1;
                continue;
            }
            if (!f.exists()) {
                if (force) continue;
                out.append(context.getString(R.string.terminal_rm_missing, name)).append('\n');
                exitCode = 1;
                continue;
            }
            File original = WorkspaceFiles.resolve(rootDir, currentDir, name);
            if (original == null || !new File(original.toURI().normalize()).equals(f)
                    || isProtected(f) || f.equals(currentDir)
                    || currentDir.getPath().startsWith(f.getPath() + File.separator)) {
                out.append(context.getString(R.string.terminal_rm_protected, name)).append('\n');
                exitCode = 1;
                continue;
            }
            if (f.isDirectory() && !recursive) {
                out.append(context.getString(R.string.terminal_rm_folder, name)).append('\n');
                exitCode = 1;
                continue;
            }
            boolean wasDirectory = f.isDirectory();
            boolean ok = wasDirectory ? deleteRecursively(f) : WorkspaceFiles.deleteFile(rootDir, f);
            if (ok) {
                int message = wasDirectory ? R.string.terminal_rm_recursive : R.string.workspace_deleted;
                out.append(context.getString(message, name)).append('\n');
            } else {
                out.append(context.getString(R.string.workspace_delete_failed, name)).append('\n');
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
        if (!WorkspaceFiles.isWorkspaceEntry(rootDir, file)) return false;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!deleteRecursively(child)) return false;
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
        try (InputStream input = context.getResources().openRawResource(R.raw.terminal_help);
             InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            StringBuilder text = new StringBuilder();
            char[] chunk = new char[1024];
            int count;
            while ((count = reader.read(chunk)) != -1) {
                text.append(chunk, 0, count);
            }
            return text.toString();
        } catch (IOException e) {
            Log.e(TAG, "terminal_help", e);
            return context.getString(R.string.str_log_write_command_help);
        }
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
