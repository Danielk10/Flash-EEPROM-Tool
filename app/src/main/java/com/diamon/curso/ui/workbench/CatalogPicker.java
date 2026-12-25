package com.diamon.curso.ui.workbench;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.view.View;
import android.view.ViewGroup;
import com.diamon.curso.core.catalog.NativeCatalog;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import androidx.appcompat.app.AlertDialog;

import com.diamon.curso.R;
import com.diamon.curso.core.MemoryFamily;
import com.diamon.curso.core.catalog.ChipCatalog;
import com.diamon.curso.core.catalog.MiniproCatalog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/** Selector compartido. Los resultados de una consulta anterior nunca reemplazan la búsqueda actual. */
public final class CatalogPicker {
    private CatalogPicker() {}

    public interface Selection {
        void accept(String chip, String summary);
    }

    private interface Search {
        List<Row> find(String query) throws IOException;
    }

    private static final class Row {
        final String model;
        final String label;
        final String details;

        Row(String model, String label, String details) {
            this.model = model;
            this.label = label;
            this.details = details;
        }

        @Override public String toString() { return label; }
    }

    public static void nativeChips(Activity activity, Executor executor, boolean avr,
                                   List<String> detected, Selection selection) {
        String engine = avr ? "AVRDUDE" : "Flashrom";
        show(activity, executor, activity.getString(R.string.engine_catalog, engine), new Search() {
            private List<NativeCatalog.Entry> entries;

            @Override public synchronized List<Row> find(String query) throws IOException {
                if (entries == null) entries = loadEntries(activity, avr);
                List<Row> rows = new ArrayList<>();
                for (NativeCatalog.Entry entry : entries) {
                    if (entry.matches(query)) rows.add(new Row(entry.id, entry.label, null));
                }
                return rows;
            }
        }, selection, detected, !avr);
    }

    private static List<NativeCatalog.Entry> loadEntries(Activity activity, boolean avr) throws IOException {
        if (avr) {
            try (InputStreamReader config = new InputStreamReader(
                    activity.getAssets().open("avrdude/avrdude.conf"), StandardCharsets.UTF_8)) {
                return NativeCatalog.avrdude(config);
            }
        }
        String libs = activity.getApplicationInfo().nativeLibraryDir;
        ProcessBuilder builder = new ProcessBuilder(new File(libs, "libflashrom_bin.so").getPath(), "-L");
        builder.environment().put("LD_LIBRARY_PATH", libs + ":" + new File(activity.getFilesDir(), "usr/lib"));
        builder.environment().remove("ANDROID_USB_FD");
        builder.environment().put("LC_ALL", "C");
        Process process = builder.redirectErrorStream(true).start();
        try (InputStreamReader reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
            return NativeCatalog.flashrom(reader);
        } finally {
            process.destroy();
        }
    }

    public static void memory(Activity activity, Executor executor, String title, ChipCatalog catalog,
                              MemoryFamily family, String engine, List<String> detected, Selection selection) {
        show(activity, executor, title, query -> {
            List<ChipCatalog.ChipProfile> matches = catalog.search(query, family, null, null, null);
            List<String> recent = ChipCatalog.getRecentIds(activity, family);
            List<Row> rows = new ArrayList<>();
            int favorites = 0;
            for (ChipCatalog.ChipProfile chip : matches) {
                if (engine != null && chip.getEngine(engine) == null) continue;
                boolean favorite = query.isEmpty() && recent.contains(chip.id);
                Row row = new Row(chip.model, (favorite ? "★ " : "") + chip.summaryLine(), null);
                if (favorite) rows.add(favorites++, row);
                else rows.add(row);
            }
            return rows;
        }, selection, detected, family == MemoryFamily.ESP_FIRMWARE);
    }

    public static void minipro(Activity activity, Executor executor, File xml, String model,
                              boolean logic, List<String> detected, Selection selection) {
        show(activity, executor, "MiniPro · " + model, query -> {
            List<MiniproCatalog.ChipInfo> chips;
            try (FileInputStream stream = new FileInputStream(xml)) {
                chips = logic ? MiniproCatalog.searchLogicIc(stream, query, 60)
                        : MiniproCatalog.searchInfoIc(stream, model, query, 60);
            }
            List<Row> rows = new ArrayList<>();
            for (MiniproCatalog.ChipInfo chip : chips) {
                rows.add(new Row(chip.name, chip.summary(), chip.summary() + " · " + chip.adapterHint));
            }
            return rows;
        }, selection, detected, !logic);
    }

    private static void show(Activity activity, Executor executor, String title, Search source, Selection listener,
                             List<String> detected, boolean automatic) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        float density = activity.getResources().getDisplayMetrics().density;
        int padding = Math.round(14 * density);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padding, padding, padding, 0);
        EditText filter = new EditText(activity);
        filter.setHint(R.string.search_or_type_chip);
        filter.setSingleLine(true);
        filter.setTextColor(activity.getColor(R.color.text_primary));
        filter.setHintTextColor(activity.getColor(R.color.text_secondary));
        filter.setBackgroundResource(R.drawable.bg_input_field);
        filter.setPadding(padding, padding, padding, padding);
        root.addView(filter);
        ListView list = new ListView(activity);
        root.addView(list, LinearLayout.LayoutParams.MATCH_PARENT, Math.round(300 * density));
        TextView status = new TextView(activity);
        status.setTextColor(activity.getColor(R.color.text_secondary));
        root.addView(status);
        list.setEmptyView(status);
        status.setMinHeight(Math.round(48 * density));
        ArrayAdapter<Row> adapter = new ArrayAdapter<Row>(activity, android.R.layout.simple_list_item_1) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, convertView, parent);
                row.setTextColor(activity.getColor(R.color.text_primary));
                row.setSingleLine(false);
                return row;
            }
        };
        list.setAdapter(adapter);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle(title).setView(root).setNegativeButton(R.string.str_cancelar, null);
        List<String> suggestions = new ArrayList<>(detected);
        if (automatic) builder.setNeutralButton(R.string.str_chip_auto, (d, w) -> listener.accept("", null));
        builder.setPositiveButton(R.string.use_typed_chip, (d, w) ->
                listener.accept(filter.getText().toString().trim(), null));
        AlertDialog dialog = builder.show();
        android.widget.Button useTyped = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        useTyped.setEnabled(false);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Row row = adapter.getItem(position);
            if (row != null) listener.accept(row.model, row.details);
            dialog.dismiss();
        });
        Runnable refresh = () -> {
            String query = filter.getText().toString().trim();
            adapter.clear();
            status.setText(R.string.str_preparando_depe);
            List<String> top = new ArrayList<>();
            for (String model : suggestions) {
                if (model.toLowerCase(java.util.Locale.ROOT).contains(query.toLowerCase(java.util.Locale.ROOT))) {
                    top.add(model);
                    adapter.add(new Row(model, activity.getString(R.string.detected_variant, model), null));
                }
            }
            executor.execute(() -> {
                try {
                    List<Row> rows = source.find(query);
                    rows.removeIf(row -> top.contains(row.model));
                    activity.runOnUiThread(() -> {
                        if (dialog.isShowing() && query.equals(filter.getText().toString().trim())) {
                            adapter.addAll(rows);
                            status.setText(R.string.catalog_empty);
                        }
                    });
                } catch (IOException e) {
                    activity.runOnUiThread(() -> {
                        if (dialog.isShowing() && query.equals(filter.getText().toString().trim())) {
                            status.setText(R.string.catalog_failed);
                        }
                    });
                }
            });
        };
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                adapter.clear();
                String query = text.toString().trim();
                useTyped.setEnabled(!query.isEmpty() && !query.startsWith("-") && query.indexOf(0) < 0);
                filter.removeCallbacks(refresh);
                filter.postDelayed(refresh, 180);
            }
        });
        dialog.setOnDismissListener(d -> filter.removeCallbacks(refresh));
        refresh.run();
    }
}
