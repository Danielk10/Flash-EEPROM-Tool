package com.diamon.curso.ui.workbench;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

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

    public static void memory(Activity activity, Executor executor, String title, ChipCatalog catalog,
                              MemoryFamily family, String engine, Selection selection) {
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
        }, selection);
    }

    public static void minipro(Activity activity, Executor executor, File xml, String model,
                              boolean logic, Selection selection) {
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
        }, selection);
    }

    private static void show(Activity activity, Executor executor, String title, Search source, Selection listener) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        float density = activity.getResources().getDisplayMetrics().density;
        int padding = Math.round(14 * density);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padding, padding, padding, 0);
        EditText filter = new EditText(activity);
        filter.setHint(R.string.v2_select_chip_search_hint);
        filter.setSingleLine(true);
        filter.setTextColor(activity.getColor(R.color.text_primary));
        filter.setHintTextColor(activity.getColor(R.color.text_secondary));
        filter.setBackgroundResource(R.drawable.bg_input_field);
        filter.setPadding(padding, padding, padding, padding);
        root.addView(filter);
        ListView list = new ListView(activity);
        root.addView(list, LinearLayout.LayoutParams.MATCH_PARENT, Math.round(300 * density));
        ArrayAdapter<Row> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(title).setView(root).setNegativeButton(R.string.str_cancelar, null).show();
        list.setOnItemClickListener((parent, view, position, id) -> {
            Row row = adapter.getItem(position);
            if (row != null) listener.accept(row.model, row.details);
            dialog.dismiss();
        });
        Runnable refresh = () -> {
            String query = filter.getText().toString().trim();
            adapter.clear();
            executor.execute(() -> {
                try {
                    List<Row> rows = source.find(query);
                    activity.runOnUiThread(() -> {
                        if (dialog.isShowing() && query.equals(filter.getText().toString().trim())) {
                            adapter.clear();
                            adapter.addAll(rows);
                        }
                    });
                } catch (IOException e) {
                    activity.runOnUiThread(() -> {
                        if (dialog.isShowing()) Toast.makeText(activity, R.string.v2_minipro_catalog_error,
                                Toast.LENGTH_LONG).show();
                    });
                }
            });
        };
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                filter.removeCallbacks(refresh);
                filter.postDelayed(refresh, 180);
            }
        });
        dialog.setOnDismissListener(d -> filter.removeCallbacks(refresh));
        refresh.run();
    }
}
