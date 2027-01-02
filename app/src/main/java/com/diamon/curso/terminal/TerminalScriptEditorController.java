package com.diamon.curso.terminal;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ScrollView;
import android.widget.TextView;

import com.diamon.curso.R;
import com.diamon.curso.utils.WorkspaceFiles;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Controlador del editor compacto de scripts integrado en la terminal
 * (estilo C-PIC con numeración de líneas y resaltado de sintaxis acotado +
 * barra de accesos directos estilo mini nano).
 */
public class TerminalScriptEditorController {

    private static final String TAG = "TerminalScriptEditor";
    private static final long MAX_EDITOR_BYTES = 512L * 1024L;
    private static final long HIGHLIGHT_DEBOUNCE_MS = 120L;
    private static final int HIGHLIGHT_EXTRA_LINES = 25;
    private static final int HIGHLIGHT_CHAR_MARGIN = 512;
    private static final int MAX_HIGHLIGHT_WINDOW_CHARS = 24000;

    public interface Host {
        File getWorkspaceRoot();
        File getTerminalCurrentDir();
        void logTerminal(String message);
        void runTerminalCommand(String commandLine);
        void requestImportScriptFromPhone();
        void onEditorVisibilityChanged(boolean visible);
        default void onActiveBufferChanged(String fileName, boolean dirty) {}
    }

    private final Context context;
    private final Host host;
    private final View terminalPane;
    private final View cardEditor;
    private final TextView tvFileName;
    private final TextView tvLineNumbers;
    private final EditText etEditor;
    private final ScrollView scrollEditor;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<ForegroundColorSpan> activeHighlightSpans = new ArrayList<>();
    private final Runnable highlightTask = this::applySyntaxHighlighting;

    private File activeFile;
    private boolean nanoMode = false;
    private boolean dirty = false;
    private boolean suppressWatcher = false;
    private boolean isApplyingHighlight = false;
    private int lastLineCount = -1;

    public TerminalScriptEditorController(Context context, View rootView, Host host) {
        this.context = context;
        this.host = host;
        this.terminalPane = rootView.findViewById(R.id.layoutTerminalPane);
        this.cardEditor = rootView.findViewById(R.id.cardScriptEditor);
        this.tvFileName = rootView.findViewById(R.id.tvEditorFileName);
        this.tvLineNumbers = rootView.findViewById(R.id.tvEditorLineNumbers);
        this.etEditor = rootView.findViewById(R.id.etScriptEditor);
        this.scrollEditor = rootView.findViewById(R.id.scrollScriptEditor);

        ImageButton btnNew = rootView.findViewById(R.id.btnEditorNew);
        ImageButton btnImport = rootView.findViewById(R.id.btnEditorImport);
        ImageButton btnSave = rootView.findViewById(R.id.btnEditorSave);
        ImageButton btnRun = rootView.findViewById(R.id.btnEditorRun);
        ImageButton btnClose = rootView.findViewById(R.id.btnEditorClose);

        TextView btnNanoSave = rootView.findViewById(R.id.btnNanoSave);
        TextView btnNanoOpen = rootView.findViewById(R.id.btnNanoOpen);
        TextView btnNanoRun = rootView.findViewById(R.id.btnNanoRun);
        TextView btnNanoNew = rootView.findViewById(R.id.btnNanoNew);
        TextView btnNanoExit = rootView.findViewById(R.id.btnNanoExit);

        if (tvFileName != null) tvFileName.setOnClickListener(v -> showWorkspaceScriptPicker());
        if (btnNew != null) btnNew.setOnClickListener(v -> showNewScriptDialog());
        if (btnImport != null) btnImport.setOnClickListener(v -> host.requestImportScriptFromPhone());
        if (btnSave != null) btnSave.setOnClickListener(v -> saveActiveFile(true));
        if (btnRun != null) btnRun.setOnClickListener(v -> saveAndRunActiveFile());
        if (btnClose != null) btnClose.setOnClickListener(v -> requestClose());

        if (btnNanoSave != null) btnNanoSave.setOnClickListener(v -> saveActiveFile(true));
        if (btnNanoOpen != null) btnNanoOpen.setOnClickListener(v -> host.requestImportScriptFromPhone());
        if (btnNanoRun != null) btnNanoRun.setOnClickListener(v -> saveAndRunActiveFile());
        if (btnNanoNew != null) btnNanoNew.setOnClickListener(v -> showNewScriptDialog());
        if (btnNanoExit != null) btnNanoExit.setOnClickListener(v -> requestClose());

        if (etEditor != null) {
            // #115: un script puede ocupar cientos de KiB; nunca debe ir en el
            // Bundle de estado de instancia (límite de transacción Binder).
            etEditor.setSaveEnabled(false);
            etEditor.setFreezesText(false);
            etEditor.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable s) {
                    if (isApplyingHighlight) return;
                    if (!suppressWatcher && !dirty) {
                        dirty = true;
                        updateTitle();
                    }
                    updateLineNumbers();
                    scheduleSyntaxHighlighting();
                }
            });

            etEditor.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_TAB && !event.isCtrlPressed()) {
                    insertSpaces(4);
                    return true;
                }
                if (event.isCtrlPressed()) {
                    if (keyCode == KeyEvent.KEYCODE_O || keyCode == KeyEvent.KEYCODE_S) {
                        saveActiveFile(true);
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_X) {
                        requestClose();
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_R) {
                        host.requestImportScriptFromPhone();
                        return true;
                    }
                }
                return false;
            });
        }

        if (tvLineNumbers != null) {
            tvLineNumbers.setSaveEnabled(false);
            tvLineNumbers.setFreezesText(false);
        }

        if (scrollEditor != null) {
            scrollEditor.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) ->
                    scheduleSyntaxHighlighting());
        }
    }

    public boolean isVisible() {
        return cardEditor != null && cardEditor.getVisibility() == View.VISIBLE;
    }

    public File getActiveFile() {
        return activeFile;
    }

    /** Muestra la pestaña del editor (sin cerrar ni perder el buffer actual). */
    public void showEditorTab() {
        if (activeFile == null) {
            File defaultFile = new File(getSafeWorkingDir(), "script.py");
            if (defaultFile.isFile()) {
                openFile(defaultFile, false);
            } else {
                openInMemoryBuffer(defaultFile, ScriptSyntaxPlanner.defaultFtdiTemplate(), false, true);
            }
        } else {
            showPanel();
        }
    }

    /** Vuelve a la pestaña de la terminal conservando el buffer abierto en el editor. */
    public void showTerminalTab() {
        closeImmediately();
    }

    public void toggle() {
        if (isVisible()) {
            showTerminalTab();
        } else {
            showEditorTab();
        }
    }

    /** Abre un archivo desde el comando {@code nano} / {@code edit} / {@code pico} de la terminal. */
    public void openFromTerminal(String fileArg, File workingDir) {
        File baseDir = (workingDir != null && workingDir.isDirectory()) ? workingDir : getSafeWorkingDir();
        if (fileArg == null || fileArg.trim().isEmpty()) {
            File target = activeFile != null ? activeFile : new File(baseDir, "script.py");
            if (target.isFile()) {
                openFile(target, true);
            } else {
                openInMemoryBuffer(target, ScriptSyntaxPlanner.defaultFtdiTemplate(), true, true);
            }
            return;
        }
        File resolved = WorkspaceFiles.resolve(host.getWorkspaceRoot(), baseDir, fileArg);
        if (resolved == null || WorkspaceFiles.isSystemPath(host.getWorkspaceRoot(), resolved)) {
            host.logTerminal(context.getString(R.string.editor_err_protected_path, fileArg));
            return;
        }
        if (resolved.isDirectory()) {
            host.logTerminal(context.getString(R.string.editor_err_is_directory, fileArg));
            return;
        }
        openFile(resolved, true);
    }

    /** Abre un archivo existente o prepara un buffer nuevo para ese archivo. */
    public void openFile(File file, boolean fromNano) {
        if (file == null || WorkspaceFiles.isSystemPath(host.getWorkspaceRoot(), file)) {
            host.logTerminal(context.getString(R.string.editor_err_protected_path,
                    file != null ? file.getName() : ""));
            return;
        }
        if (file.exists()) {
            if (file.length() > MAX_EDITOR_BYTES) {
                host.logTerminal(context.getString(R.string.editor_err_too_large, file.getName()));
                return;
            }
            try {
                byte[] bytes = readAllBytes(file);
                String content = new String(bytes, StandardCharsets.UTF_8);
                openInMemoryBuffer(file, content, fromNano, false);
                if (fromNano) {
                    host.logTerminal(context.getString(R.string.editor_nano_opened,
                            displayRelativePath(file), ScriptSyntaxPlanner.countLines(content)));
                }
            } catch (IOException e) {
                host.logTerminal(context.getString(R.string.editor_err_read, e.getMessage()));
            }
        } else {
            String initial = file.getName().toLowerCase(Locale.ROOT).endsWith(".py")
                    ? "#!/usr/bin/env python3\n"
                    : "";
            openInMemoryBuffer(file, initial, fromNano, true);
            if (fromNano) {
                host.logTerminal(context.getString(R.string.editor_nano_new_file,
                        displayRelativePath(file)));
            }
        }
    }

    /** Carga un script recién importado desde el almacenamiento del teléfono. */
    public void loadImportedScript(File savedWorkspaceFile) {
        openFile(savedWorkspaceFile, nanoMode);
        if (savedWorkspaceFile != null) {
            host.logTerminal(context.getString(R.string.editor_imported_ok,
                    displayRelativePath(savedWorkspaceFile)));
        }
    }

    private void openInMemoryBuffer(File file, String content, boolean fromNano, boolean markDirty) {
        activeFile = file;
        nanoMode = fromNano;
        suppressWatcher = true;
        try {
            if (etEditor != null) {
                etEditor.setText(content);
                etEditor.setSelection(Math.min(content.length(), etEditor.length()));
            }
            dirty = markDirty;
        } finally {
            suppressWatcher = false;
        }
        lastLineCount = -1;
        updateTitle();
        updateLineNumbers();
        showPanel();
        refreshHighlighting();
        if (etEditor != null) {
            etEditor.requestFocus();
        }
    }

    private void showPanel() {
        if (terminalPane != null) {
            terminalPane.setVisibility(View.GONE);
        }
        if (cardEditor != null && cardEditor.getVisibility() != View.VISIBLE) {
            cardEditor.setVisibility(View.VISIBLE);
            host.onEditorVisibilityChanged(true);
        }
    }

    public void closeImmediately() {
        handler.removeCallbacks(highlightTask);
        if (cardEditor != null && cardEditor.getVisibility() == View.VISIBLE) {
            cardEditor.setVisibility(View.GONE);
            if (terminalPane != null) {
                terminalPane.setVisibility(View.VISIBLE);
            }
            host.onEditorVisibilityChanged(false);
        } else if (terminalPane != null && terminalPane.getVisibility() != View.VISIBLE) {
            terminalPane.setVisibility(View.VISIBLE);
        }
    }

    public void requestClose() {
        if (!isVisible()) return;
        if (!dirty || activeFile == null) {
            closeImmediately();
            return;
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.editor_unsaved_title)
                .setMessage(context.getString(R.string.editor_unsaved_message,
                        displayRelativePath(activeFile)))
                .setPositiveButton(R.string.editor_action_save_close, (d, w) -> {
                    if (saveActiveFile(true)) {
                        closeImmediately();
                    }
                })
                .setNeutralButton(R.string.editor_action_discard, (d, w) -> {
                    dirty = false;
                    closeImmediately();
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    public boolean saveActiveFile(boolean logToTerminal) {
        if (etEditor == null) return false;
        if (activeFile == null) {
            activeFile = new File(getSafeWorkingDir(), "script.py");
        }
        if (WorkspaceFiles.isSystemPath(host.getWorkspaceRoot(), activeFile)) {
            host.logTerminal(context.getString(R.string.editor_err_protected_path, activeFile.getName()));
            return false;
        }
        File parent = activeFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            host.logTerminal(context.getString(R.string.editor_err_write, parent.getAbsolutePath()));
            return false;
        }
        String text = etEditor.getText() == null ? "" : etEditor.getText().toString();
        try (FileOutputStream fos = new FileOutputStream(activeFile)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            dirty = false;
            updateTitle();
            if (logToTerminal) {
                host.logTerminal(context.getString(R.string.editor_saved_ok,
                        displayRelativePath(activeFile), ScriptSyntaxPlanner.countLines(text)));
            }
            return true;
        } catch (IOException e) {
            host.logTerminal(context.getString(R.string.editor_err_write, e.getMessage()));
            return false;
        }
    }

    private void saveAndRunActiveFile() {
        if (!saveActiveFile(true) || activeFile == null) {
            return;
        }
        showTerminalTab();
        String rel = WorkspaceFiles.relative(host.getWorkspaceRoot(), activeFile);
        String arg = rel != null && !rel.isEmpty() ? "~/" + rel : activeFile.getName();
        String quoted = arg.contains(" ") ? ("\"" + arg + "\"") : arg;
        String lower = activeFile.getName().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".sh")) {
            host.runTerminalCommand("sh " + quoted);
        } else if (lower.endsWith(".conf")) {
            host.runTerminalCommand("ftdi_eeprom --read-eeprom " + quoted);
        } else {
            host.runTerminalCommand("python3 " + quoted);
        }
    }

    private void showNewScriptDialog() {
        final EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setText(R.string.editor_default_filename);
        input.setSelection(0, input.length());
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.editor_new_title)
                .setMessage(R.string.editor_new_message)
                .setView(input)
                .setPositiveButton(R.string.editor_btn_create_empty, (d, w) ->
                        createOrOpenNamedScript(input.getText() != null ? input.getText().toString() : "", false))
                .setNeutralButton(R.string.editor_btn_create_ftdi_template, (d, w) ->
                        createOrOpenNamedScript(input.getText() != null ? input.getText().toString() : "", true))
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void createOrOpenNamedScript(String rawName, boolean useFtdiTemplate) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            name = "script.py";
        }
        File target = WorkspaceFiles.resolve(host.getWorkspaceRoot(), getSafeWorkingDir(), name);
        if (target == null || WorkspaceFiles.isSystemPath(host.getWorkspaceRoot(), target) || target.isDirectory()) {
            host.logTerminal(context.getString(R.string.editor_err_protected_path, name));
            return;
        }
        String content = useFtdiTemplate
                ? ScriptSyntaxPlanner.defaultFtdiTemplate()
                : (name.toLowerCase(Locale.ROOT).endsWith(".py") ? "#!/usr/bin/env python3\n" : "");
        openInMemoryBuffer(target, content, nanoMode, true);
    }

    private void showWorkspaceScriptPicker() {
        List<File> scripts = collectWorkspaceScripts();
        List<String> labels = new ArrayList<>();
        for (File f : scripts) {
            labels.add(displayRelativePath(f));
        }
        labels.add(context.getString(R.string.editor_picker_load_phone));
        labels.add(context.getString(R.string.editor_picker_new_script));

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.editor_picker_title)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which < scripts.size()) {
                        openFile(scripts.get(which), nanoMode);
                    } else if (which == scripts.size()) {
                        host.requestImportScriptFromPhone();
                    } else {
                        showNewScriptDialog();
                    }
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private List<File> collectWorkspaceScripts() {
        List<File> out = new ArrayList<>();
        File root = host.getWorkspaceRoot();
        File cur = getSafeWorkingDir();
        collectScriptsFromDir(root, cur, out);
        if (!cur.equals(root)) {
            collectScriptsFromDir(root, root, out);
        }
        return out;
    }

    private void collectScriptsFromDir(File root, File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) return;
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : children) {
            if (WorkspaceFiles.isHiddenOrSystem(root, f)) continue;
            if (f.isFile() && f.length() <= MAX_EDITOR_BYTES
                    && ScriptSyntaxPlanner.isLikelyTextScript(f.getName()) && !out.contains(f)) {
                out.add(f);
            }
        }
    }

    private File getSafeWorkingDir() {
        File dir = host.getTerminalCurrentDir();
        return (dir != null && dir.isDirectory()) ? dir : host.getWorkspaceRoot();
    }

    private String displayRelativePath(File file) {
        if (file == null) return "script.py";
        String rel = WorkspaceFiles.relative(host.getWorkspaceRoot(), file);
        return (rel == null || rel.isEmpty()) ? file.getName() : rel;
    }

    private void updateTitle() {
        String path = displayRelativePath(activeFile);
        String suffix = dirty ? " *" : "";
        if (tvFileName != null) {
            tvFileName.setText(nanoMode
                    ? context.getString(R.string.editor_title_nano, path, suffix)
                    : context.getString(R.string.editor_title_normal, path, suffix));
        }
        host.onActiveBufferChanged(activeFile != null ? activeFile.getName() : null, dirty);
    }

    private void insertSpaces(int count) {
        if (etEditor == null || etEditor.getText() == null) return;
        int start = Math.max(0, etEditor.getSelectionStart());
        int end = Math.max(0, etEditor.getSelectionEnd());
        if (start > end) {
            int tmp = start;
            start = end;
            end = tmp;
        }
        StringBuilder spaces = new StringBuilder(count);
        for (int i = 0; i < count; i++) spaces.append(' ');
        etEditor.getText().replace(start, end, spaces.toString());
    }

    private void updateLineNumbers() {
        if (etEditor == null || tvLineNumbers == null) return;
        int textLines = ScriptSyntaxPlanner.countLines(etEditor.getText());
        int layoutLines = etEditor.getLineCount();
        int lines = Math.max(textLines, layoutLines);
        if (lines == lastLineCount) return;
        lastLineCount = lines;
        tvLineNumbers.setText(ScriptSyntaxPlanner.buildLineNumbers(lines));
    }

    private void scheduleSyntaxHighlighting() {
        handler.removeCallbacks(highlightTask);
        handler.postDelayed(highlightTask, HIGHLIGHT_DEBOUNCE_MS);
    }

    private void refreshHighlighting() {
        handler.removeCallbacks(highlightTask);
        applySyntaxHighlighting();
        if (etEditor != null) {
            etEditor.post(this::applySyntaxHighlighting);
        }
    }

    private void applySyntaxHighlighting() {
        handler.removeCallbacks(highlightTask);
        if (etEditor == null) return;
        Editable editable = etEditor.getText();
        if (editable == null) return;

        isApplyingHighlight = true;
        try {
            for (ForegroundColorSpan span : activeHighlightSpans) {
                editable.removeSpan(span);
            }
            activeHighlightSpans.clear();

            int length = editable.length();
            if (length == 0) return;

            int windowStart = 0;
            int windowEnd = Math.min(length, MAX_HIGHLIGHT_WINDOW_CHARS);
            Layout layout = etEditor.getLayout();
            if (layout != null && layout.getLineCount() > 0 && scrollEditor != null) {
                int scrollY = Math.max(0, scrollEditor.getScrollY());
                int viewHeight = scrollEditor.getHeight();
                if (viewHeight <= 0) {
                    viewHeight = Math.max(1, etEditor.getLineHeight()) * 24;
                }
                int firstLine = Math.max(0, layout.getLineForVertical(scrollY) - HIGHLIGHT_EXTRA_LINES);
                int lastLine = Math.min(layout.getLineCount() - 1,
                        layout.getLineForVertical(scrollY + viewHeight) + HIGHLIGHT_EXTRA_LINES);
                windowStart = layout.getLineStart(firstLine);
                windowEnd = layout.getLineEnd(lastLine);
            }

            int[] window = ScriptSyntaxPlanner.visibleWindow(length, windowStart, windowEnd, HIGHLIGHT_CHAR_MARGIN);
            window = ScriptSyntaxPlanner.alignToWholeLines(editable, window[0], window[1]);
            windowStart = window[0];
            windowEnd = window[1];
            if (windowStart >= windowEnd) return;
            if (windowEnd - windowStart > MAX_HIGHLIGHT_WINDOW_CHARS) {
                windowEnd = Math.min(length, windowStart + MAX_HIGHLIGHT_WINDOW_CHARS);
            }

            String source = editable.subSequence(windowStart, windowEnd).toString();
            ScriptSyntaxPlanner.Language lang = ScriptSyntaxPlanner.detectLanguage(
                    activeFile != null ? activeFile.getName() : "script.py");
            List<int[]> ranges = ScriptSyntaxPlanner.collectScriptRanges(source, lang);
            for (int[] range : ranges) {
                int s = windowStart + range[0];
                int e = windowStart + range[1];
                if (s < 0 || e > editable.length() || s >= e) continue;
                ForegroundColorSpan span = new ForegroundColorSpan(range[2]);
                editable.setSpan(span, s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                activeHighlightSpans.add(span);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Error aplicando resaltado de sintaxis", e);
        } finally {
            isApplyingHighlight = false;
        }
    }

    private static byte[] readAllBytes(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    public void destroy() {
        handler.removeCallbacks(highlightTask);
    }
}
