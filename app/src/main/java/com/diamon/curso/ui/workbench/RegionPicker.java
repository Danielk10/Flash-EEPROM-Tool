package com.diamon.curso.ui.workbench;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.diamon.curso.R;
import com.diamon.curso.core.FlashromLayout;
import com.diamon.curso.terminal.TerminalExecutor;
import com.diamon.curso.utils.WorkspaceFiles;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Selección de un layout flashrom y asignación de archivos a sus regiones. */
public final class RegionPicker {
    private static final int MULTI_OP_READ = 0;
    private static final int MULTI_OP_WRITE = 1;
    private static final int MULTI_OP_VERIFY = 2;
    private static final int MULTI_OP_EXTRACT = 3;
    private final Activity activity;
    private final String selectedProgrammer;
    private final Consumer<String> log;
    private final Consumer<String[]> execute;

    public RegionPicker(Activity activity, String programmer, Consumer<String> log, Consumer<String[]> execute) {
        this.activity = activity;
        this.selectedProgrammer = programmer;
        this.log = log;
        this.execute = execute;
    }

    public void show() {
        String[] ops = new String[] {
                activity.getString(R.string.multi_op_read),
                activity.getString(R.string.multi_op_write),
                activity.getString(R.string.multi_op_verify),
                activity.getString(R.string.multi_op_extract)
        };
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.dialog_multi_file_title)
                .setItems(ops, (dialog, which) -> showMultiLayoutPicker(which))
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void collectLayoutFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || out.size() >= 300) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) return;
        File root = activity.getFilesDir();
        Arrays.sort(files, (a, b) -> {
            if (a.isDirectory() && !b.isDirectory()) return -1;
            if (!a.isDirectory() && b.isDirectory()) return 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File f : files) {
            if (f.getName().startsWith(".")) continue;
            if (WorkspaceFiles.isHiddenOrSystem(root, f)) continue;
            if (f.isDirectory()) {
                collectLayoutFiles(f, out);
            } else {
                String lower = f.getName().toLowerCase(Locale.US);
                if (lower.endsWith(".txt") || lower.endsWith(".layout")
                        || lower.endsWith(".lay") || lower.endsWith(".romlayout")
                        || lower.endsWith(".conf")) {
                    out.add(f);
                }
            }
        }
    }

    private void showMultiLayoutPicker(int operation) {
        List<File> layouts = new ArrayList<>();
        collectLayoutFiles(activity.getFilesDir(), layouts);
        Collections.sort(layouts, (a, b) -> {
            String ra = WorkspaceFiles.relative(activity.getFilesDir(), a);
            String rb = WorkspaceFiles.relative(activity.getFilesDir(), b);
            return (ra != null ? ra : a.getName()).compareToIgnoreCase(rb != null ? rb : b.getName());
        });
        List<String> labels = new ArrayList<>();
        for (File f : layouts) {
            String rel = WorkspaceFiles.relative(activity.getFilesDir(), f);
            labels.add((rel != null ? rel : f.getName()) + "  ("
                    + TerminalExecutor.formatFileSize(f.length()) + ")");
        }
        labels.add(activity.getString(R.string.multi_layout_manual));
        String[] items = labels.toArray(new String[0]);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.multi_select_layout_title)
                .setItems(items, (dialog, which) -> {
                    if (which == layouts.size()) {
                        showMultiLayoutManualPrompt(operation);
                    } else {
                        File layout = layouts.get(which);
                        String rel = WorkspaceFiles.relative(activity.getFilesDir(), layout);
                        if (rel != null && !rel.isEmpty()) {
                            openMultiRegionDialog(operation, layout, rel);
                        }
                    }
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void showMultiLayoutManualPrompt(int operation) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * activity.getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, pad / 2);

        final EditText input = new EditText(activity);
        input.setHint(R.string.multi_layout_manual_hint);
        input.setText(R.string.str_default_layout_file);
        input.setTextColor(activity.getColor(R.color.text_primary));
        input.setHintTextColor(activity.getColor(R.color.text_secondary));
        input.setTextSize(14);
        input.setTypeface(Typeface.MONOSPACE);
        input.setBackgroundResource(R.drawable.bg_input_field);
        int padInner = (int) (12 * activity.getResources().getDisplayMetrics().density);
        input.setPadding(padInner, padInner, padInner, padInner);
        layout.addView(input);

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.multi_layout_manual_title)
                .setView(layout)
                .setPositiveButton(R.string.str_ok, (dialog, which) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.startsWith("~/")) name = name.substring(2);
                    if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                        Toast.makeText(activity, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File file = WorkspaceFiles.resolve(activity.getFilesDir(), activity.getFilesDir(), name);
                    if (file == null || !file.exists() || !file.isFile()) {
                        String msg = activity.getString(R.string.multi_layout_invalid, name);
                        log.accept(msg);
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                        return;
                    }
                    String rel = WorkspaceFiles.relative(activity.getFilesDir(), file);
                    if (rel != null && !rel.isEmpty()) {
                        openMultiRegionDialog(operation, file, rel);
                    }
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void openMultiRegionDialog(int operation, File layoutFile, String layoutRelative) {
        final List<FlashromLayout.Region> regions;
        try {
            regions = FlashromLayout.parse(layoutFile);
        } catch (Exception e) {
            String msg = activity.getString(R.string.multi_layout_invalid, e.getMessage());
            log.accept(msg);
            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
            return;
        }

        if (operation == MULTI_OP_EXTRACT) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < regions.size(); i++) {
                if (i > 0) names.append(", ");
                names.append(regions.get(i).name);
            }
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.multi_extract_confirm)
                    .setMessage(activity.getString(R.string.multi_extract_message,
                            regions.size(), names.toString()))
                    .setPositiveButton(R.string.multi_btn_run,
                            (d, w) -> runMultiRegionOperation(operation, layoutRelative, null))
                    .setNegativeButton(R.string.str_cancelar, null)
                    .show();
            return;
        }

        ScrollView scroll = new ScrollView(activity);
        LinearLayout rootLayout = new LinearLayout(activity);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        rootLayout.setPadding(pad, pad / 2, pad, pad / 2);
        rootLayout.setBackgroundColor(activity.getColor(R.color.surface_dark));

        TextView tvHelp = new TextView(activity);
        tvHelp.setText(R.string.multi_regions_help);
        tvHelp.setTextColor(activity.getColor(R.color.text_secondary));
        tvHelp.setTextSize(12);
        tvHelp.setLineSpacing(0, 1.15f);
        tvHelp.setPadding(0, 0, 0, (int) (10 * activity.getResources().getDisplayMetrics().density));
        rootLayout.addView(tvHelp);

        final List<android.widget.CheckBox> checks = new ArrayList<>();
        final List<EditText> edits = new ArrayList<>();
        int rowPad = (int) (4 * activity.getResources().getDisplayMetrics().density);
        for (FlashromLayout.Region region : regions) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, rowPad, 0, rowPad);

            android.widget.CheckBox cb = new android.widget.CheckBox(activity);
            cb.setText(region.name);
            cb.setTextColor(activity.getColor(R.color.text_primary));
            cb.setTextSize(12);
            cb.setTypeface(Typeface.MONOSPACE);
            cb.setSingleLine(true);
            cb.setButtonTintList(activity.getColorStateList(R.color.btn_tint_blue));

            EditText et = new EditText(activity);
            et.setHint(R.string.multi_region_file_hint);
            et.setTextSize(12);
            et.setTypeface(Typeface.MONOSPACE);
            et.setSingleLine(true);
            et.setTextColor(activity.getColor(R.color.secondary));
            et.setHintTextColor(activity.getColor(R.color.text_secondary));
            et.setBackgroundResource(R.drawable.bg_input_field);
            int inner = (int) (8 * activity.getResources().getDisplayMetrics().density);
            et.setPadding(inner, inner, inner, inner);

            String defaultFile = region.name + ".bin";
            if (operation == MULTI_OP_READ) {
                cb.setChecked(true);
                et.setText(defaultFile);
            } else {
                File existing = WorkspaceFiles.resolve(activity.getFilesDir(), null, defaultFile);
                cb.setChecked(existing != null && existing.isFile());
                et.setText(defaultFile);
            }

            row.addView(cb);
            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            etLp.setMargins((int) (8 * activity.getResources().getDisplayMetrics().density), 0, 0, 0);
            row.addView(et, etLp);
            rootLayout.addView(row);
            checks.add(cb);
            edits.add(et);
        }
        scroll.addView(rootLayout);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.multi_regions_title)
                .setView(scroll)
                .setPositiveButton(R.string.multi_btn_run, null)
                .setNegativeButton(R.string.str_cancelar, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button runButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (runButton == null) return;
            runButton.setOnClickListener(v -> {
                Map<String, String> regionFiles = new LinkedHashMap<>();
                for (int i = 0; i < regions.size(); i++) {
                    if (!checks.get(i).isChecked()) continue;
                    String regionName = regions.get(i).name;
                    String name = edits.get(i).getText() == null
                            ? "" : edits.get(i).getText().toString().trim();
                    if (name.startsWith("~/")) name = name.substring(2);
                    if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                        Toast.makeText(activity, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File file = WorkspaceFiles.resolve(activity.getFilesDir(), activity.getFilesDir(), name);
                    if (file == null || file.equals(activity.getFilesDir()) || file.isDirectory()
                            || WorkspaceFiles.isSystemPath(activity.getFilesDir(), file)) {
                        Toast.makeText(activity, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (operation == MULTI_OP_READ) {
                        File parent = file.getParentFile();
                        if (parent != null && !parent.exists() && !parent.mkdirs()) {
                            Toast.makeText(activity, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                            return;
                        }
                    } else if (!file.exists() || !file.isFile()) {
                        String msg = activity.getString(R.string.multi_file_missing, regionName, name);
                        log.accept(msg);
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                        return;
                    }
                    String rel = WorkspaceFiles.relative(activity.getFilesDir(), file);
                    if (rel == null || rel.isEmpty()) {
                        Toast.makeText(activity, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    regionFiles.put(regionName, rel);
                }
                if (regionFiles.isEmpty()) {
                    Toast.makeText(activity, R.string.multi_no_regions_selected, Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                runMultiRegionOperation(operation, layoutRelative, regionFiles);
            });
        });
        dialog.show();
    }

    private void runMultiRegionOperation(int operation, String layoutRelative,
                                         Map<String, String> regionFiles) {
        String opFlag;
        switch (operation) {
            case MULTI_OP_WRITE:
                opFlag = FlashromLayout.OP_WRITE;
                break;
            case MULTI_OP_VERIFY:
                opFlag = FlashromLayout.OP_VERIFY;
                break;
            case MULTI_OP_EXTRACT:
                opFlag = FlashromLayout.OP_EXTRACT;
                break;
            case MULTI_OP_READ:
            default:
                opFlag = FlashromLayout.OP_READ;
                break;
        }
        List<String> args = FlashromLayout.buildRegionArgs(
                selectedProgrammer, layoutRelative, opFlag, regionFiles);
        execute.accept(args.toArray(new String[0]));
    }
}
