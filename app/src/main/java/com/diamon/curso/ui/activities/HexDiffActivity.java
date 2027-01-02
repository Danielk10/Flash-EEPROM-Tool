package com.diamon.curso.ui.activities;

import com.diamon.curso.R;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.LayoutInflater;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.diamon.curso.binary.IntegrityManager;
import com.diamon.curso.diff.DiffHeatmapView;
import com.diamon.curso.diff.MappedDiffDataSource;
import com.diamon.curso.utils.SafeIntentLauncher;
import com.diamon.curso.utils.WindowInsetsHelper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

public class HexDiffActivity extends AppCompatActivity {

    /** Los chips de 32 MB son habituales, así que 16 MB se quedaba corto. */
    private static final long MAX_FILE_BYTES = 64L * 1024 * 1024;

    private TextView tvDiffSummary, tvDiffStats;
    private RecyclerView recyclerDiff;
    private Button btnLoadFile1, btnLoadFile2;
    private DiffHeatmapView diffHeatmapView;
    private MappedDiffDataSource currentDiffSource;

    private byte[] dataA = null;
    private byte[] dataB = null;
    private String nameA = "";
    private String nameB = "";

    private final ActivityResultLauncher<Intent> file1Launcher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        try {
                            dataA = readUriToBytes(uri);
                            nameA = getFileName(uri);
                            btnLoadFile1.setText(getString(R.string.str_file_a, nameA));
                            tryCompare();
                        } catch (Exception e) {
                            tvDiffSummary.setTextColor(getColor(R.color.error));
                            tvDiffSummary.setText(getString(R.string.str_err_load_file_a, e.getMessage()));
                        }
                    }
                }
            });

    private final ActivityResultLauncher<Intent> file2Launcher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        try {
                            dataB = readUriToBytes(uri);
                            nameB = getFileName(uri);
                            btnLoadFile2.setText(getString(R.string.str_file_b, nameB));
                            tryCompare();
                        } catch (Exception e) {
                            tvDiffSummary.setTextColor(getColor(R.color.error));
                            tvDiffSummary.setText(getString(R.string.str_err_load_file_b, e.getMessage()));
                        }
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hex_diff);

        WindowInsetsHelper.apply(this, findViewById(R.id.hexDiffRoot), 8);

        nameA = getString(R.string.str_archivo_a);
        nameB = getString(R.string.str_archivo_b);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.str_comparar_hex);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        tvDiffSummary = findViewById(R.id.tvDiffSummary);
        tvDiffSummary.setTextIsSelectable(true);
        tvDiffStats = findViewById(R.id.tvDiffStats);
        tvDiffStats.setTextIsSelectable(true);
        diffHeatmapView = findViewById(R.id.diffHeatmapView);
        recyclerDiff = findViewById(R.id.recyclerDiff);
        final LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        recyclerDiff.setLayoutManager(layoutManager);
        recyclerDiff.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (diffHeatmapView != null) {
                    int firstPos = layoutManager.findFirstVisibleItemPosition();
                    if (firstPos >= 0) {
                        diffHeatmapView.setVisibleOffset((long) firstPos * 16);
                    }
                }
            }
        });

        if (diffHeatmapView != null) {
            diffHeatmapView.setOnSectorSelectedListener((sectorIndex, offset) -> {
                int targetRow = (int) (offset / 16);
                layoutManager.scrollToPositionWithOffset(targetRow, 0);
            });
        }

        btnLoadFile1 = findViewById(R.id.btnLoadFile1);
        btnLoadFile2 = findViewById(R.id.btnLoadFile2);

        // Pre-cargar bios.bin automáticamente si existe
        File biosFile = new File(getFilesDir(), "bios.bin");
        if (biosFile.exists()) {
            try {
                dataA = com.diamon.curso.utils.FileManager.readAllBytes(biosFile);
                nameA = getString(R.string.str_bios_internal);
                btnLoadFile1.setText(getString(R.string.str_file_a, nameA));
            } catch (Exception ignored) {
            }
        }

        btnLoadFile1.setOnClickListener(v -> launchFilePicker(file1Launcher));
        btnLoadFile2.setOnClickListener(v -> launchFilePicker(file2Launcher));
    }

    private void launchFilePicker(ActivityResultLauncher<Intent> launcher) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
        fallback.addCategory(Intent.CATEGORY_OPENABLE);
        fallback.setType("*/*");
        if (!SafeIntentLauncher.launch(launcher::launch, intent, fallback)) {
            Toast.makeText(this, getString(R.string.str_no_file_manager), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (currentDiffSource != null) {
            currentDiffSource.close();
            currentDiffSource = null;
        }
    }

    private void tryCompare() {
        if (dataA == null || dataB == null) {
            tvDiffSummary.setTextColor(getColor(R.color.text_primary));
            tvDiffSummary.setText(R.string.str_load_both_files);
            return;
        }

        if (currentDiffSource != null) {
            currentDiffSource.close();
        }
        currentDiffSource = new MappedDiffDataSource(dataA, dataB);
        final MappedDiffDataSource diffSource = currentDiffSource;

        final IntegrityManager.HashResult hashA = IntegrityManager.computeHashes(dataA);
        final IntegrityManager.HashResult hashB = IntegrityManager.computeHashes(dataB);

        tvDiffSummary.setTextColor(getColor(R.color.text_primary));
        tvDiffSummary.setText(getString(R.string.str_diff_summary_hashes,
                nameA, dataA.length, hashA.getMd5(),
                nameB, dataB.length, hashB.getMd5()));
        tvDiffStats.setVisibility(View.VISIBLE);
        tvDiffStats.setText(R.string.str_scanning_sectors);

        new Thread(() -> {
            diffSource.scan(null);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                long diffCount = diffSource.getTotalDiffBytes();
                long maxLen = diffSource.getMaxLen();
                boolean sameSize = (dataA.length == dataB.length);
                boolean sameMd5 = hashA.getMd5().equalsIgnoreCase(hashB.getMd5());

                if (sameSize && sameMd5 && diffCount == 0) {
                    tvDiffStats.setText(getString(R.string.str_files_identical_with_hash, hashA.getMd5()));
                    tvDiffStats.setTextColor(getColor(R.color.success));
                } else {
                    double pct = (diffCount * 100.0) / Math.max(1, maxLen);
                    if (!sameSize) {
                        tvDiffStats.setText(getString(R.string.str_diff_different_sizes,
                                dataA.length, dataB.length, (int) diffCount, pct, hashA.getMd5(), hashB.getMd5()));
                    } else {
                        tvDiffStats.setText(getString(R.string.str_files_different_with_hash,
                                (int) diffCount, pct, (int) maxLen, hashA.getMd5(), hashB.getMd5()));
                    }
                    tvDiffStats.setTextColor(getColor(R.color.error));
                }

                if (diffHeatmapView != null) {
                    diffHeatmapView.setVisibility(View.VISIBLE);
                    diffHeatmapView.setDataSource(diffSource);
                }

                recyclerDiff.setAdapter(new DiffAdapter(dataA, dataB));
            });
        }).start();
    }

    private byte[] readUriToBytes(Uri uri) throws Exception {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null)
                throw new IllegalStateException(getString(R.string.str_err_open_file));
            
            android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                if (sizeIdx >= 0) {
                    long size = cursor.getLong(sizeIdx);
                    if (size > MAX_FILE_BYTES) {
                        cursor.close();
                        throw new IllegalArgumentException(getString(R.string.str_err_file_too_large_diff));
                    }
                }
                cursor.close();
            }

            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int nRead;
            long totalRead = 0;
            while ((nRead = is.read(buf)) != -1) {
                totalRead += nRead;
                if (totalRead > MAX_FILE_BYTES) {
                    throw new IllegalArgumentException(getString(R.string.str_err_file_too_large_diff));
                }
                buffer.write(buf, 0, nRead);
            }
            return buffer.toByteArray();
        }
    }

    private String getFileName(Uri uri) {
        String name = getString(R.string.str_archivo_a);
        try {
            android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0)
                    name = cursor.getString(idx);
                cursor.close();
            }
        } catch (Exception ignored) {
        }
        return name;
    }

    @Override
    public boolean onSupportNavigateUp() {
        getOnBackPressedDispatcher().onBackPressed();
        return true;
    }

    // Adapter que muestra filas HEX con diferencias resaltadas en rojo
    static class DiffAdapter extends RecyclerView.Adapter<DiffAdapter.DiffViewHolder> {
        private final byte[] dataA;
        private final byte[] dataB;
        private final int maxLen;

        DiffAdapter(byte[] dataA, byte[] dataB) {
            this.dataA = dataA;
            this.dataB = dataB;
            this.maxLen = Math.max(dataA.length, dataB.length);
        }

        @NonNull
        @Override
        public DiffViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_hex_row, parent, false);
            return new DiffViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull DiffViewHolder holder, int position) {
            int rowStart = position * 16;
            int length = Math.min(16, maxLen - rowStart);

            StringBuilder hexBuilder = new StringBuilder();
            StringBuilder asciiBuilder = new StringBuilder();
            boolean rowHasDiff = false;

            for (int i = 0; i < 16; i++) {
                if (i < length) {
                    int idx = rowStart + i;
                    boolean inA = idx < dataA.length;
                    boolean inB = idx < dataB.length;

                    if (inA && inB) {
                        byte a = dataA[idx];
                        byte b = dataB[idx];
                        boolean isDiff = (a != b);
                        if (isDiff) {
                            rowHasDiff = true;
                            hexBuilder.append(String.format("%02X→%02X ", a & 0xFF, b & 0xFF));
                        } else {
                            hexBuilder.append(String.format("%02X     ", a & 0xFF));
                        }
                        if (a >= 32 && a <= 126) {
                            asciiBuilder.append((char) a);
                        } else {
                            asciiBuilder.append(".");
                        }
                    } else if (inA) {
                        byte a = dataA[idx];
                        rowHasDiff = true;
                        hexBuilder.append(String.format("%02X→-- ", a & 0xFF));
                        if (a >= 32 && a <= 126) {
                            asciiBuilder.append((char) a);
                        } else {
                            asciiBuilder.append(".");
                        }
                    } else if (inB) {
                        byte b = dataB[idx];
                        rowHasDiff = true;
                        hexBuilder.append(String.format("--→%02X ", b & 0xFF));
                        if (b >= 32 && b <= 126) {
                            asciiBuilder.append((char) b);
                        } else {
                            asciiBuilder.append(".");
                        }
                    }
                } else {
                    hexBuilder.append("       ");
                    asciiBuilder.append(" ");
                }
            }

            holder.tvAddress.setText(String.format("%08X", rowStart));
            holder.tvHex.setText(hexBuilder.toString());
            holder.tvAscii.setText(asciiBuilder.toString());

            // Resaltar filas con diferencias
            if (rowHasDiff) {
                holder.tvHex.setTextColor(holder.itemView.getContext().getColor(R.color.error));
                holder.tvAddress.setTextColor(holder.itemView.getContext().getColor(R.color.warning));
            } else {
                holder.tvHex.setTextColor(holder.itemView.getContext().getColor(R.color.text_primary));
                holder.tvAddress.setTextColor(holder.itemView.getContext().getColor(R.color.hex_address));
            }
        }

        @Override
        public int getItemCount() {
            return (int) Math.ceil((double) maxLen / 16.0);
        }

        static class DiffViewHolder extends RecyclerView.ViewHolder {
            TextView tvAddress, tvHex, tvAscii;

            DiffViewHolder(View itemView) {
                super(itemView);
                tvAddress = itemView.findViewById(R.id.tvAddress);
                tvHex = itemView.findViewById(R.id.tvHex);
                tvAscii = itemView.findViewById(R.id.tvAscii);
            }
        }
    }
}
