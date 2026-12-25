package com.diamon.curso.ui.workbench;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.diamon.curso.R;
import com.diamon.curso.terminal.TerminalExecutor;
import com.diamon.curso.utils.WorkspaceFiles;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** El selector y la limpieza manual operan solo en el espacio de trabajo del usuario. */
public final class WorkspaceBrowser {
    private final Activity activity;
    private final File root;
    private final Executor worker;
    private final BooleanSupplier canRemove;
    private final Consumer<String> log;
    private final Runnable onChange;
    private final Consumer<String> onSelect;
    private final Runnable read, importFiles;

    public WorkspaceBrowser(Activity activity, Executor worker, BooleanSupplier canRemove, Consumer<String> log,
                            Runnable onChange, Consumer<String> onSelect, Runnable read, Runnable importFiles) {
        this.activity = activity;
        this.root = activity.getFilesDir();
        this.worker = worker;
        this.canRemove = canRemove;
        this.log = log;
        this.onChange = onChange;
        this.onSelect = onSelect;
        this.read = read;
        this.importFiles = importFiles;
    }

    public void show() {
        ListView list = new ListView(activity);
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.str_workspace_files_title)
                .setView(list)
                .setPositiveButton(R.string.str_btn_read_to_file, (d, w) -> read.run())
                .setNeutralButton(R.string.str_import_files, (d, w) -> importFiles.run())
                .setNegativeButton(R.string.str_close, null)
                .create();
        Entries entries = new Entries(dialog);
        list.setAdapter(entries);
        list.setOnItemClickListener((parent, row, position, id) -> entries.open(position));
        entries.navigate(root);
        dialog.show();
    }

    private boolean ready() {
        if (activity.isFinishing() || activity.isDestroyed()) return false;
        if (canRemove.getAsBoolean()) return true;
        Toast.makeText(activity, R.string.v2_operation_locked, Toast.LENGTH_SHORT).show();
        return false;
    }

    public void confirmClear() {
        if (!ready()) return;
        worker.execute(() -> {
            try {
                List<File> snapshot = WorkspaceFiles.binaryFiles(root);
                activity.runOnUiThread(() -> {
                    if (!ready()) return;
                    if (snapshot.isEmpty()) {
                        log.accept(activity.getString(R.string.workspace_no_binaries));
                        return;
                    }
                    StringBuilder preview = new StringBuilder(activity.getString(
                            R.string.workspace_clear_confirm, snapshot.size()));
                    for (int i = 0; i < Math.min(5, snapshot.size()); i++) {
                        preview.append("\n• ").append(WorkspaceFiles.relative(root, snapshot.get(i)));
                    }
                    if (snapshot.size() > 5) preview.append("\n…");
                    new MaterialAlertDialogBuilder(activity).setTitle(R.string.str_borrar_rom)
                            .setMessage(preview)
                            .setNegativeButton(R.string.str_cancelar, null)
                            .setPositiveButton(R.string.workspace_delete, (d, w) -> clear(snapshot))
                            .show();
                });
            } catch (IOException error) {
                activity.runOnUiThread(() -> log.accept(activity.getString(R.string.workspace_scan_error)));
            }
        });
    }

    private void clear(List<File> snapshot) {
        if (!ready()) return;
        AlertDialog progress = new MaterialAlertDialogBuilder(activity)
                .setMessage(R.string.workspace_deleting).setCancelable(false).show();
        worker.execute(() -> {
            int removed = 0;
            for (File file : snapshot) {
                if (WorkspaceFiles.deleteFile(root, file)) removed++;
            }
            int count = removed;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || activity.isFinishing()) return;
                progress.dismiss();
                log.accept(activity.getString(R.string.workspace_deleted_count, count, snapshot.size()));
                onChange.run();
            });
        });
    }

    private final class Entries extends BaseAdapter {
        private final AlertDialog dialog;
        private final DateFormat modified = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        private List<File> files;
        private File directory;

        Entries(AlertDialog dialog) {
            this.dialog = dialog;
        }

        void navigate(File target) {
            directory = target.isDirectory() && (target.equals(root) || WorkspaceFiles.isWorkspaceEntry(root, target))
                    ? target : root;
            files = WorkspaceFiles.visibleEntries(root, directory);
            if (!directory.equals(root)) files.add(0, directory.getParentFile());
            dialog.setTitle(directory.equals(root) ? activity.getString(R.string.str_workspace_files_title)
                    : "~/" + WorkspaceFiles.relative(root, directory));
            notifyDataSetChanged();
        }

        void open(int position) {
            File file = getItem(position);
            if (file == null) return;
            if (file.isDirectory()) {
                navigate(file);
            } else if (file.isFile() && WorkspaceFiles.isWorkspaceEntry(root, file)) {
                dialog.dismiss();
                onSelect.accept(WorkspaceFiles.relative(root, file));
            } else {
                navigate(directory);
            }
        }

        private void confirmDelete(File file) {
            if (!ready()) return;
            String name = WorkspaceFiles.relative(root, file);
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.workspace_delete)
                    .setMessage(activity.getString(R.string.workspace_delete_confirm, name))
                    .setNegativeButton(R.string.str_cancelar, null)
                    .setPositiveButton(R.string.workspace_delete, (d, w) -> {
                        if (!ready()) return;
                        boolean deleted = WorkspaceFiles.deleteFile(root, file);
                        String result = activity.getString(deleted ? R.string.workspace_deleted
                                : R.string.workspace_delete_failed, name);
                        log.accept(result);
                        Toast.makeText(activity, result, Toast.LENGTH_SHORT).show();
                        navigate(directory);
                        onChange.run();
                    }).show();
        }

        @Override public int getCount() { return files == null ? 0 : Math.max(1, files.size()); }
        @Override public File getItem(int position) { return files.isEmpty() ? null : files.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean isEnabled(int position) { return !files.isEmpty(); }
        @Override public boolean areAllItemsEnabled() { return false; }

        @Override public View getView(int position, View row, ViewGroup parent) {
            if (row == null) row = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_workspace_file, parent, false);
            TextView name = row.findViewById(R.id.workspaceName);
            TextView info = row.findViewById(R.id.workspaceInfo);
            ImageView icon = row.findViewById(R.id.workspaceIcon);
            View delete = row.findViewById(R.id.workspaceDelete);
            File file = getItem(position);
            boolean folder = file != null && file.isDirectory();
            boolean up = folder && file.equals(directory.getParentFile());
            icon.setImageResource(folder ? R.drawable.ic_folder_open : R.drawable.ic_workspace_file);
            icon.setVisibility(file == null ? View.GONE : View.VISIBLE);
            name.setText(file == null ? activity.getString(R.string.workspace_empty)
                    : up ? activity.getString(R.string.workspace_up) : file.getName());
            info.setVisibility(file == null || up ? View.GONE : View.VISIBLE);
            if (file != null) {
                info.setText(folder ? activity.getString(R.string.workspace_folder)
                        : TerminalExecutor.formatFileSize(file.length()) + " · " + modified.format(new Date(file.lastModified())));
            }
            delete.setVisibility(file != null && !folder ? View.VISIBLE : View.GONE);
            if (file != null && !folder) {
                delete.setContentDescription(activity.getString(R.string.workspace_delete_named, file.getName()));
                delete.setOnClickListener(v -> confirmDelete(file));
            }
            return row;
        }
    }
}
