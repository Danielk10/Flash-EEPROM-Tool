package com.diamon.curso.ui.activities;

import com.diamon.curso.R;
import com.diamon.curso.ads.ConsentManager;
import com.diamon.curso.ads.MostrarPublicidad;
import com.diamon.curso.billing.BillingManager;
import com.diamon.curso.core.PtyBridge;
import com.diamon.curso.core.SpiSpeed;
import com.diamon.curso.core.UsbController;
import com.diamon.curso.core.FlashromExecutor;
import com.diamon.curso.core.FlashromLayout;
import com.diamon.curso.core.ProToolPolicy;
import com.diamon.curso.core.FlashromOperationService;
import com.diamon.curso.terminal.TerminalExecutor;
import com.diamon.curso.ui.views.PinoutView;
import com.diamon.curso.utils.AssetHelper;
import com.diamon.curso.utils.WorkspaceFiles;
import com.diamon.curso.binary.IntegrityManager;
import com.diamon.curso.managers.ProAccessDialog;
import com.diamon.curso.managers.ProPassManager;
import com.diamon.curso.managers.SafetyVaultManager;
import android.graphics.Typeface;

import java.util.Locale;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import androidx.core.content.IntentCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.WindowManager;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.diamon.curso.ads.AdMobAdUnits;
import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdOptions;
import com.google.android.gms.ads.nativead.NativeAdView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.ImageButton;
import com.diamon.curso.ui.views.LogScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.lifecycle.Lifecycle;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.microsoft.appcenter.AppCenter;
import com.microsoft.appcenter.analytics.Analytics;
import com.microsoft.appcenter.crashes.Crashes;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "FlashromApp";
    private static final String PREFS = "flashrom_prefs";
    private static final String KEY_PROGRAMMER = "selected_programmer";
    private static final String KEY_EXPORT_URI = "export_uri";
    private static final String KEY_BIOS_SOURCE = "bios_source";
    private static final String KEY_LAST_READ_FILE = "last_read_file";
    private static final String KEY_HAS_UNEXPORTED_READ = "has_unexported_read";
    private static final String KEY_LAST_VERSION = "last_version_code";
    private static final String KEY_DUMMY_CHIP_INDEX = "dummy_chip_index";
    private static final String KEY_SELECTED_CHIP = "selected_chip";

    private static final int MULTI_OP_READ = 0;
    private static final int MULTI_OP_WRITE = 1;
    private static final int MULTI_OP_VERIFY = 2;
    private static final int MULTI_OP_EXTRACT = 3;

    private TextView tvSelectedChip;
    private Button btnSetChip;
    private ImageButton btnClearChip;
    private String selectedChip = "";
    private final List<String> lastDetectedChips = new ArrayList<>();




    private UsbController usbController;
    private FlashromExecutor flashromExecutor;
    private TerminalExecutor terminalExecutor;

    private LinearLayout layoutLoading;
    private LinearLayout layoutMainUI;
    private LogScrollView scrollLog;
    private TextView tvStatus, tvLog, tvLoadingText;
    private android.widget.FrameLayout adContainer;
    private View appBarLayout;
    private View terminalToolbar;
    private View layoutCommandInput;
    private int lastImeBottom = 0;

    private TextView tvActiveFile;
    private Button btnSelectRom;
    private Button btnConnect, btnProbe, btnVerify, btnRead, btnWrite, btnImport, btnExport;
    private Button btnQuickClear, btnEraseChip;
    private ImageButton btnAbort, btnSend, btnHistoryPrev, btnHistoryNext;
    private ImageButton btnArrowLeft, btnArrowRight, btnTab, btnDelete, btnPaste, btnCopyLog, btnTerminalClear;
    private ImageButton btnToggleControls;
    private android.widget.CheckBox cbVerifyWrite;
    private EditText etCommand;
    private TextView tvPrompt;
    private LinearLayout layoutControls;
    private View scrollControls;

    private int historyIndex = -1;
    private String historyDraft = "";
    private volatile File operationWorkingDir;
    private volatile String flashromNotificationText;

    private final List<StringBuilder> consoleLines = new ArrayList<>();
    private int currentLineIndex = -1;
    private boolean cursorAtStartOfLine = false;
    private final android.os.Handler logHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean isLogUpdatePending = false;

    private boolean isScrollAtBottom() {
        if (scrollLog == null || tvLog == null) return true;
        int scrollY = scrollLog.getScrollY();
        int scrollHeight = scrollLog.getHeight();
        int contentHeight = tvLog.getHeight();
        if (contentHeight == 0) return true; // Por defecto abajo si aún no se ha dibujado
        // Tolerancia de 100 píxeles para cubrir márgenes y padding
        return (scrollY + scrollHeight) >= (contentHeight - 100);
    }

    private final Runnable logUpdater = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                isLogUpdatePending = false;
                return;
            }
            String fullLogs;
            synchronized (consoleLines) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < consoleLines.size(); i++) {
                    if (i > 0) {
                        sb.append("\n");
                    }
                    sb.append(consoleLines.get(i).toString());
                }
                fullLogs = sb.toString();
                isLogUpdatePending = false;
            }

            // Detectar si el usuario está al final del scroll antes de actualizar
            final boolean wasAtBottom = isScrollAtBottom();
            final int scrollY = scrollLog.getScrollY();

            tvLog.setText(fullLogs);

            // Si el proceso de flashrom está activo, forzamos el scroll al fondo para seguir el progreso en tiempo real.
            // Si no está corriendo, respetamos la decisión del usuario (solo scroll al fondo si ya estaba abajo).
            boolean shouldScrollToBottom = wasAtBottom;
            if (flashromExecutor != null && flashromExecutor.isRunning()) {
                shouldScrollToBottom = true;
            }

            if (shouldScrollToBottom) {
                scrollLog.post(() -> scrollLog.fullScroll(ScrollView.FOCUS_DOWN));
            } else {
                scrollLog.post(() -> scrollLog.setScrollY(scrollY));
            }
        }
    };

    private ExecutorService executor = Executors.newSingleThreadExecutor();
    private String selectedProgrammer = "ch341a_spi";
    private volatile boolean hasReadData = false; // true cuando hay datos LEÍDOS del chip
    private volatile boolean hasUnexportedRead = false; // true si hay un dump leído sin exportar
    private volatile String lastReadFile = "bios.bin"; // archivo del último read exitoso
    private MostrarPublicidad mostrarPublicidad;
    private View nativeAdCard;
    private NativeAdView nativeAdView;
    private NativeAd currentNativeAd;
    private boolean isLoadingNativeAd = false;
    private int nativeRetryCount = 0;
    private static final int MAX_NATIVE_RETRIES = 1;
    private BillingManager billingManager;
    private ProPassManager proPassManager;
    private PowerManager.WakeLock operationWakeLock;
    private Menu optionsMenu;
    private final Handler proTimerHandler = new Handler(Looper.getMainLooper());
    private final Runnable proTimerRunnable = new Runnable() {
        @Override
        public void run() {
            if (proPassManager != null && proPassManager.hasActiveProPass()) {
                actualizarProTimerText();
                programarSiguienteActualizacionPro();
            } else {
                actualizarEstadoProUI();
            }
        }
    };

    // API para Visor Hexadecimal (Anuncio al regresar y disparo de grabación)
    private final ActivityResultLauncher<Intent> hexViewerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    if (result.getData().getBooleanExtra("trigger_flash", false)) {
                        log(getString(R.string.str_log_hex_flash_requested));
                        btnWrite.performClick();
                    }
                }
                if (mostrarPublicidad != null) {
                    mostrarPublicidad.mostrarInterstitialConCooldown();
                }
            });

    // Chips predefinidos que el programador dummy reconoce.
    // Formato: [etiqueta, nombre emulate=, tamaño bytes, chipname para -c (o null si no hay ambigüedad)]
    private final String[][] DUMMY_CHIPS = {
            { "VARIABLE_SIZE 16 MB", "VARIABLE_SIZE", "16777216", null },
            { "W25Q128.V (16 MB)", "W25Q128FV", "16777216", "W25Q128.V" },
            { "MX25L6405D (8 MB)", "MX25L6436", "8388608", "MX25L6405D" },
            { "SST25VF032B (4 MB)", "SST25VF032B", "4194304", null },
            { "SST25VF040 (512 KB)", "SST25VF040.REMS", "524288", "SST25VF040" },
            { "M25P10.RES (128 KB)", "M25P10.RES", "131072", null },
            { "S25FL128L 16 MB", "S25FL128L", "16777216", null }
    };
    private int selectedDummyChipIndex = 0;

    // API para importar (Cargar uno o varios archivos de cualquier carpeta)
    private final ActivityResultLauncher<Intent> fileOpenLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    List<Uri> uris = new ArrayList<>();
                    ClipData clipData = data.getClipData();
                    if (clipData != null && clipData.getItemCount() > 0) {
                        for (int i = 0; i < clipData.getItemCount(); i++) {
                            Uri uri = clipData.getItemAt(i).getUri();
                            if (uri != null) {
                                uris.add(uri);
                            }
                        }
                    } else if (data.getData() != null) {
                        uris.add(data.getData());
                    }
                    if (!uris.isEmpty()) {
                        runAfterConfirmUnexportedRead(() -> importRomFiles(uris));
                    }
                }
            });

    // API para exportar (Guardar archivo en carpeta seleccionada por el usuario)
    private final ActivityResultLauncher<Intent> fileSaveLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        // Persistir permiso para el futuro si es posible
                        try {
                            getContentResolver().takePersistableUriPermission(uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_EXPORT_URI, uri.toString())
                                    .apply();
                        } catch (Exception e) {
                            // Algunos URIs no soportan persistencia (SAF ciego), se ignora
                        }

                        exportRomFileToUri(uri);
                    }
                }
            });

    // API para configurar directorio por defecto
    private final ActivityResultLauncher<Intent> directoryPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri treeUri = result.getData().getData();
                    if (treeUri != null) {
                        try {
                            getContentResolver().takePersistableUriPermission(treeUri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                    .putString(KEY_EXPORT_URI, treeUri.toString())
                                    .putString("working_dir", treeUri.toString()).apply();
                            log(getString(R.string.str_export_dir_saved));
                        } catch (Exception e) {
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                    .putString(KEY_EXPORT_URI, treeUri.toString())
                                    .putString("working_dir", treeUri.toString())
                                    .apply();
                            log(getString(R.string.str_export_dir_limited));
                        }
                    }
                }
            });



    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Pantalla completa inmersiva, igual que PIC k150.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(androidx.core.content.ContextCompat.getColor(this, R.color.primary));
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
        }
        View vistaPrincipal = findViewById(R.id.main);
        if (vistaPrincipal != null) {
            aplicarWindowInsets(vistaPrincipal);
        }
        ocultarBarrasSistema();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        AppCenter.start(
                getApplication(),
                "cf7ac082-49cd-4cef-bd2d-3f1a3377efa9",
                Analytics.class,
                Crashes.class);

        layoutLoading = findViewById(R.id.layoutLoading);
        layoutMainUI = findViewById(R.id.layoutMainUI);
        tvLoadingText = findViewById(R.id.tvLoadingText);

        tvStatus = findViewById(R.id.tvStatus);
        tvLog = findViewById(R.id.tvLog);
        scrollLog = findViewById(R.id.scrollLog);

        btnConnect = findViewById(R.id.btnConnect);
        btnProbe = findViewById(R.id.btnProbe);
        btnVerify = findViewById(R.id.btnVerify);
        btnRead = findViewById(R.id.btnRead);
        btnWrite = findViewById(R.id.btnWrite);
        btnImport = findViewById(R.id.btnImport);
        btnExport = findViewById(R.id.btnExport);
        btnQuickClear = findViewById(R.id.btnQuickClear);
        btnEraseChip = findViewById(R.id.btnEraseChip);
        btnAbort = findViewById(R.id.btnAbort);
        cbVerifyWrite = findViewById(R.id.cbVerifyWrite);
        nativeAdCard = findViewById(R.id.nativeAdCard);
        nativeAdView = findViewById(R.id.nativeAdView);
        tvActiveFile = findViewById(R.id.tvActiveFile);
        btnSelectRom = findViewById(R.id.btnSelectRom);

        tvSelectedChip = findViewById(R.id.tvSelectedChip);
        btnSetChip = findViewById(R.id.btnSetChip);
        btnClearChip = findViewById(R.id.btnClearChip);

        appBarLayout = findViewById(R.id.appBarLayout);
        adContainer = findViewById(R.id.adContainer);
        layoutControls = findViewById(R.id.layoutControls);
        scrollControls = findViewById(R.id.scrollControls);
        terminalToolbar = findViewById(R.id.terminalToolbar);
        layoutCommandInput = findViewById(R.id.layoutCommandInput);
        etCommand = findViewById(R.id.etCommand);
        tvPrompt = findViewById(R.id.tvPrompt);
        btnSend = findViewById(R.id.btnSend);
        btnToggleControls = findViewById(R.id.btnToggleControls);
        btnHistoryPrev = findViewById(R.id.btnHistoryPrev);
        btnHistoryNext = findViewById(R.id.btnHistoryNext);
        btnArrowLeft = findViewById(R.id.btnArrowLeft);
        btnArrowRight = findViewById(R.id.btnArrowRight);
        btnTab = findViewById(R.id.btnTab);
        btnDelete = findViewById(R.id.btnDelete);
        btnPaste = findViewById(R.id.btnPaste);
        btnCopyLog = findViewById(R.id.btnCopyLog);
        btnTerminalClear = findViewById(R.id.btnTerminalClear);

        selectedChip = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SELECTED_CHIP, "");
        updateChipSelectorUI();

        if (btnSetChip != null) {
            btnSetChip.setOnClickListener(v -> showChipSelectionDialog());
        }
        View chipRow = findViewById(R.id.layoutChipSelector);
        if (chipRow != null) {
            chipRow.setOnClickListener(v -> showChipSelectionDialog());
        }
        if (tvSelectedChip != null) {
            tvSelectedChip.setOnClickListener(v -> showChipSelectionDialog());
        }
        if (btnClearChip != null) {
            btnClearChip.setOnClickListener(v -> clearSelectedChip());
        }
        if (btnSelectRom != null) {
            btnSelectRom.setOnClickListener(v -> showWorkspaceFilesDialog(getFilesDir()));
        }
        if (tvActiveFile != null) {
            tvActiveFile.setOnClickListener(v -> showWorkspaceFilesDialog(getFilesDir()));
        }

        // Restaurar estado de ROM persistida (no borrar archivos al recrear Activity por rotación/config change)
        String savedLastReadFile = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_LAST_READ_FILE, "bios.bin");
        if (savedLastReadFile != null && !savedLastReadFile.isEmpty()) {
            lastReadFile = savedLastReadFile;
        }
        File lastFile = resolveWorkspaceFile(lastReadFile);
        if (lastFile != null && lastFile.exists() && lastFile.length() > 0) {
            hasReadData = true;
            hasUnexportedRead = getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getBoolean(KEY_HAS_UNEXPORTED_READ, false);
        } else {
            hasReadData = false;
            hasUnexportedRead = false;
        }
        updateActiveFileUI();

        usbController = new UsbController(this, new UsbController.Callback() {
            @Override
            public void log(String message) {
                MainActivity.this.log(message);
            }

            @Override
            public void onDeviceConnected(String deviceName, int fd, String vidPid, boolean isRecognized, String autoProg) {
                MainActivity.this.runOnUiThread(() -> {
                    tvStatus.setText(getString(R.string.str_status_usb_connected, deviceName));
                    MainActivity.this.log(getString(R.string.str_log_perm_granted, fd));
                    MainActivity.this.log(getString(R.string.str_log_connected_vid_pid, vidPid));

                    if (isRecognized && autoProg != null && !autoProg.isEmpty()) {
                        MainActivity.this.log(getString(R.string.str_log_compat_device, deviceName, autoProg));
                    } else {
                        MainActivity.this.log("════════════════════════════════════════");
                        MainActivity.this.log(getString(R.string.str_log_usb_device_connected));
                        MainActivity.this.log("VID:PID " + vidPid + " (" + deviceName + ")");
                        MainActivity.this.log(getString(R.string.str_log_can_select_prog));
                        MainActivity.this.log("════════════════════════════════════════");
                    }

                    btnProbe.setEnabled(true);
                    btnVerify.setEnabled(true);
                    btnRead.setEnabled(true);
                    btnWrite.setEnabled(true);
                    btnEraseChip.setEnabled(true);

                    selectedProgrammer = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_PROGRAMMER, "ch341a_spi");
                    if (selectedProgrammer == null || selectedProgrammer.trim().isEmpty()) {
                        selectedProgrammer = "ch341a_spi";
                    }
                    MainActivity.this.log(getString(R.string.str_log_programmer_selected, selectedProgrammer));
                });
            }

            @Override
            public void onDeviceConnectionFailed(String deviceName) {
                MainActivity.this.log(getString(R.string.str_log_device_bind_failed, deviceName));
            }

            @Override
            public void onDeviceDisconnected() {
                MainActivity.this.runOnUiThread(() -> {
                    tvStatus.setText(getString(R.string.str_estado_usb_desc));
                    boolean localOrDummy = isDummyProgrammer() || isLocalProgrammer();
                    btnProbe.setEnabled(localOrDummy);
                    btnVerify.setEnabled(localOrDummy);
                    btnRead.setEnabled(localOrDummy);
                    btnWrite.setEnabled(localOrDummy);
                    btnEraseChip.setEnabled(localOrDummy);
                    MainActivity.this.log(getString(R.string.str_log_usb_disconnected));
                });
            }
        });

        flashromExecutor = new FlashromExecutor(this, new FlashromExecutor.Callback() {
            @Override
            public void log(String message) {
                MainActivity.this.log(message);
            }

            @Override
            public void onProcessOutput(String chunk) {
                MainActivity.this.logRaw(chunk);
            }

            @Override
            public void onProcessStarted() {
                MainActivity.this.runOnUiThread(() -> {
                    if (!MainActivity.this.isFinishing() && !MainActivity.this.isDestroyed()) {
                        if (btnAbort != null) btnAbort.setVisibility(View.VISIBLE);
                        // Mantener el proceso vivo en segundo plano con una notificación
                        // persistente mientras flashrom lee, escribe o borra el chip.
                        String note = flashromNotificationText != null
                                ? flashromNotificationText
                                : getString(R.string.flashrom_notification_running);
                        FlashromOperationService.start(MainActivity.this, note);
                        // Mantener CPU y pantalla activa durante operaciones de flash
                        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        try {
                            if (operationWakeLock == null) {
                                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                                operationWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlashSPITool::FlashromOp");
                            }
                            if (!operationWakeLock.isHeld()) {
                                operationWakeLock.acquire(); // Sin límite de tiempo: se libera estrictamente al finalizar la operación en releaseWakeLockAndScreenOn()
                            }
                        } catch (Exception e) {
                            Log.w(TAG, "No se pudo adquirir wake lock: " + e.getMessage());
                        }
                    }
                });
            }

            @Override
            public void onProcessFinished(int exitCode, String[] args) {
                FlashromOperationService.stop(MainActivity.this.getApplicationContext());
                MainActivity.this.runOnUiThread(() -> {
                    releaseWakeLockAndScreenOn();
                    if (!MainActivity.this.isFinishing() && !MainActivity.this.isDestroyed()) {
                        if (btnAbort != null) btnAbort.setVisibility(View.GONE);
                    }
                });

                if (MainActivity.this.isDestroyed() || MainActivity.this.isFinishing()) {
                    if (usbController != null) {
                        usbController.disconnectDevice();
                        usbController.unregisterReceiver();
                    }
                    executor.shutdownNow();
                }

                if (exitCode == 0) {
                    // El intersticial de operaciones de la pantalla principal
                    // se retiró: solo queda el del visor hexadecimal.
                    File base = (operationWorkingDir != null && operationWorkingDir.isDirectory())
                            ? operationWorkingDir : getFilesDir();
                    List<File> outputs = new ArrayList<>();
                    for (File candidate : FlashromLayout.findReadOutputs(args, base)) {
                        // ch341eeprom devuelve exit code 0 incluso si falla; solo
                        // marcamos como ROM activa un archivo realmente generado.
                        if (candidate != null && candidate.isFile()) {
                            outputs.add(candidate);
                        }
                    }
                    if (!outputs.isEmpty()) {
                        // En lecturas multiarchivo (-l + varios -i region:file),
                        // el archivo activo pasa a ser el último generado.
                        File outFile = outputs.get(outputs.size() - 1);
                        String relative = toWorkspaceRelative(outFile);
                        String active = (relative != null && !relative.isEmpty())
                                ? relative : outFile.getAbsolutePath();
                        hasReadData = true;
                        hasUnexportedRead = true;
                        lastReadFile = active;
                        SharedPreferences.Editor editor = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
                        editor.putString(KEY_BIOS_SOURCE, "Leído del chip (" + selectedProgrammer + ")");
                        editor.putString(KEY_LAST_READ_FILE, active);
                        editor.putBoolean(KEY_HAS_UNEXPORTED_READ, true);
                        editor.apply();
                        if (outputs.size() > 1) {
                            MainActivity.this.log(getString(R.string.str_log_multi_output_active,
                                    outputs.size(), active));
                        }
                        MainActivity.this.runOnUiThread(MainActivity.this::updateActiveFileUI);
                    }
                } else {
                    if (UsbController.needsPtyBridge(selectedProgrammer) && usbController.getPtyBridge() != null) {
                        MainActivity.this.log("[DIAG PtyBridge] " + usbController.getPtyBridge().getDiagnosticReport());
                    }
                }
            }

            @Override
            public void onAmbiguityDetected(String[] args, List<String> suggestedChips) {
                FlashromOperationService.stop(MainActivity.this.getApplicationContext());
                MainActivity.this.runOnUiThread(() -> {
                    releaseWakeLockAndScreenOn();
                    if (MainActivity.this.isFinishing() || MainActivity.this.isDestroyed()) {
                        return;
                    }
                    if (btnAbort != null) btnAbort.setVisibility(View.GONE);

                    if (suggestedChips != null) {
                        for (String c : suggestedChips) {
                            if (!lastDetectedChips.contains(c)) {
                                lastDetectedChips.add(c);
                            }
                        }
                    }

                    List<String> options = new ArrayList<>();
                    if (suggestedChips != null && !suggestedChips.isEmpty()) {
                        options.addAll(suggestedChips);
                    }
                    options.add(getString(R.string.str_custom_chip_option));

                    String[] items = options.toArray(new String[0]);
                    // AlertController solo adjunta la lista cuando no hay mensaje:
                    // llamar a setMessage() y setItems() a la vez descarta la lista.
                    // La explicación queda en el terminal y el diálogo mantiene el selector.
                    log(getString(R.string.str_ambiguity_msg));
                    new MaterialAlertDialogBuilder(MainActivity.this)
                        .setTitle(R.string.str_ambiguity_title)
                        .setItems(items, (dialog, which) -> {
                            if (which == items.length - 1 && items[which].equals(getString(R.string.str_custom_chip_option))) {
                                showCustomChipInputDialog(args);
                            } else {
                                String chosenChip = items[which];
                                setSelectedChip(chosenChip);
                                retryOperationWithChip(args, chosenChip);
                            }
                        })
                        .setNegativeButton(R.string.str_cancelar, null)
                        .show();
                });
            }
        });

        selectedProgrammer = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_PROGRAMMER, "ch341a_spi");
        selectedDummyChipIndex = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_DUMMY_CHIP_INDEX, 0);
        if (selectedDummyChipIndex < 0 || selectedDummyChipIndex >= DUMMY_CHIPS.length) {
            selectedDummyChipIndex = 0;
        }

        // Dummy y los programadores de bus local (PCI/I2C/MTD/paralelo) no
        // necesitan un dispositivo USB conectado.
        if (isDummyProgrammer() || isLocalProgrammer()) {
            btnProbe.setEnabled(true);
            btnVerify.setEnabled(true);
            btnRead.setEnabled(true);
            btnWrite.setEnabled(true);
            btnEraseChip.setEnabled(true);
        }
        setupLogCopySupport();
        setupTerminalControls();

        proPassManager = new ProPassManager(this);
        proPassManager.setOnPassRestoredListener(expireTime -> actualizarEstadoProUI());

        UsbController.setSerprogBaud(UsbController.DEFAULT_SERPROG_BAUD);

        mostrarPublicidad = new MostrarPublicidad(this);
        mostrarPublicidad.setOnConsentResolvedListener(canRequestAds -> {
            runOnUiThread(() -> {
                if (canRequestAds && !mostrarPublicidad.isAdDisabled()) {
                    loadNativeAd();
                } else {
                    destroyNativeAd();
                }
            });
        });
        adContainer = findViewById(R.id.adContainer);
        if (adContainer != null) {
            // El contenedor es de ancho completo; el AdView debe ocuparlo todo
            // para que el banner adaptativo no quede alineado a la izquierda.
            adContainer.addView(
                    mostrarPublicidad.getBanner(),
                    new android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        }

        billingManager = new BillingManager(this, new BillingManager.BillingListener() {
            @Override
            public void onProductReady(String productId, String formattedPrice) {
                // Producto listo desde Google Play
            }

            @Override
            public void onPurchaseSuccess(String productId) {
                runOnUiThread(() -> {
                    mostrarDialogoAgradecimiento();
                    actualizarEstadoProUI();
                });
            }

            @Override
            public void onPurchaseError(String errorMessage) {
                if (errorMessage != null && !errorMessage.isEmpty()) {
                    Toast.makeText(MainActivity.this, errorMessage, Toast.LENGTH_SHORT).show();
                }
            }
        });

        // El checker se configura después de crear BillingManager para que
        // isProActive() pueda leer la compra permanente cacheada en disco.
        mostrarPublicidad.setAdsDisabledChecker(() -> proPassManager.isProActive(billingManager));
        // Los anuncios se piden en onResume(), cuando la actividad ya está
        // visible, igual que C-PIC y PIC K150. Pedirlos aquí provocaba que el
        // primer intento se hiciera con la UI aún no mostrada.

        log(getString(R.string.str_log_started));

        // Lógica de inicio: primera instalación vs. aperturas posteriores
        int currentVersion = getVersionCode();
        int lastVersion = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LAST_VERSION, -1);
        boolean assetsReady = AssetHelper.areAssetsExtracted(getApplicationContext());
        boolean skipLoading = assetsReady && (currentVersion == lastVersion);

        if (skipLoading) {
            // --- APERTURA POSTERIOR: UI inmediata, sin barra de progreso ---
            layoutMainUI.setVisibility(View.VISIBLE);
            layoutLoading.setVisibility(View.GONE);
            log(getString(R.string.str_log_resources_verified));

            // Verificación silenciosa en background (solo repara enlaces/pci.ids si faltan)
            executor.execute(() -> {
                // Limpieza de directorios erróneos
                File buggedDir = new File(getFilesDir(), "usr/usr");
                if (buggedDir.exists()) {
                    deleteRecursively(buggedDir);
                }
                AssetHelper.ensureRuntimeReady(getApplicationContext());
            });
        } else {
            // --- PRIMERA INSTALACIÓN / ACTUALIZACIÓN / DATOS BORRADOS ---
            layoutMainUI.setVisibility(View.GONE);
            layoutLoading.setVisibility(View.VISIBLE);

            executor.execute(() -> {
                // Limpieza de directorios erróneos
                File buggedDir = new File(getFilesDir(), "usr/usr");
                if (buggedDir.exists()) {
                    deleteRecursively(buggedDir);
                    Log.d("MainActivity", "Carpeta residual usr/usr eliminada automáticamente.");
                }

                boolean wasExtracted = AssetHelper.areAssetsExtracted(getApplicationContext());
                if (!wasExtracted) {
                    runOnUiThread(() -> tvLoadingText.setText(R.string.str_extracting_libs));
                } else {
                    runOnUiThread(() -> tvLoadingText.setText(R.string.str_verifying_dependencies));
                }

                boolean runtimeReady = AssetHelper.ensureRuntimeReady(getApplicationContext());

                runOnUiThread(() -> {
                    layoutLoading.setVisibility(View.GONE);
                    layoutMainUI.setVisibility(View.VISIBLE);
                    if (currentNativeAd == null && (mostrarPublicidad == null || !mostrarPublicidad.isAdDisabled())
                            && ConsentManager.canRequestAds()) {
                        loadNativeAd();
                    }

                    boolean isUpdate = (lastVersion != -1 && currentVersion != lastVersion);
                    if (!wasExtracted) {
                        log(getString(R.string.str_log_new_install));
                        log(getString(R.string.str_log_preparing_resources));
                    } else if (isUpdate) {
                        log(getString(R.string.str_log_update_detected, lastVersion, currentVersion));
                        log(getString(R.string.str_log_verifying_resources));
                    }

                    // Mostrar información útil para el usuario
                    logRuntimeInfo();

                    if (!runtimeReady) {
                        log(getString(R.string.str_log_warn_dependencies_failed));
                    } else {
                        if (!wasExtracted) {
                            log(getString(R.string.str_log_assets_copied));
                        } else {
                            log(getString(R.string.str_log_resources_verified));
                        }
                        // Guardar versión actual tras éxito
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_LAST_VERSION, currentVersion)
                                .apply();
                    }

                    // Forzar actualización inmediata del log tras la carga
                    logHandler.removeCallbacks(logUpdater);
                    logUpdater.run();
                });
            });
        }

        // Setup Broadcast Receiver via UsbController
        usbController.registerReceiver();

        // Listener setup para todos los botones
        btnConnect.setOnClickListener(v -> usbController.searchAndRequestProgrammer(selectedProgrammer, prog -> {
            selectedProgrammer = prog;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_PROGRAMMER, selectedProgrammer).apply();
            log(getString(R.string.str_log_auto_config_prog, selectedProgrammer));
        }));

        btnProbe.setOnClickListener(v -> ensureProgrammerThenRun(() -> {
            if (isDummyProgrammer()) {
                executeMainDummyCommand("");
            } else {
                executeFlashromTask("-p", selectedProgrammer);
            }
        }));
        btnVerify.setOnClickListener(
                v -> ensureProgrammerThenRun(() -> {
                    if (isDummyProgrammer()) {
                        executeMainDummyCommand("-v");
                    } else {
                        File active = requireActiveWorkspaceFile();
                        if (active == null) return;
                        executeFlashromTask("-p", selectedProgrammer, "-v", lastReadFile);
                    }
                }));
        btnRead.setOnClickListener(
                v -> ensureProgrammerThenRun(() -> runAfterConfirmUnexportedRead(() -> {
                    if (isDummyProgrammer()) {
                        executeMainDummyCommand("-r");
                    } else {
                        executeFlashromTask("-p", selectedProgrammer, "-r", "bios.bin");
                    }
                })));
        btnWrite.setOnClickListener(
                v -> ensureProgrammerThenRun(() -> {
                    if (isDummyProgrammer()) {
                        executeMainDummyCommand("-w");
                        return;
                    }
                    File active = requireActiveWorkspaceFile();
                    if (active == null) return;
                    executeFlashromTask("-p", selectedProgrammer, "-w", lastReadFile);
                }));

        btnExport.setOnClickListener(v -> {
            File sourceFile = requireActiveWorkspaceFile();
            if (sourceFile == null) {
                return;
            }

            // Nombre de exportación basado en el archivo activo
            String exportName = sourceFile.getName();
            if ("bios.bin".equals(exportName)) {
                exportName = "bios_backup.bin";
            }

            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_TITLE, exportName);
            try {
                fileSaveLauncher.launch(intent);
            } catch (android.content.ActivityNotFoundException e) {
                // Fallback para ROMs sin gestor de archivos SAF (AOSP puro, Huawei sin GMS, etc.)
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("application/octet-stream");
                fallback.putExtra(Intent.EXTRA_TITLE, exportName);
                try {
                    fileSaveLauncher.launch(fallback);
                } catch (android.content.ActivityNotFoundException e2) {
                    Toast.makeText(this, getString(R.string.str_no_file_manager), Toast.LENGTH_LONG).show();
                }
            }
        });

        btnImport.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            intent.setType("*/*");
            // flashrom acepta cualquier formato binario (.bin, .rom, .img, .hex, etc.)
            // No restringir por MIME type — igual que en PC

            String savedDir = getSharedPreferences(PREFS, MODE_PRIVATE).getString("working_dir", null);
            if (savedDir != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(savedDir));
            }

            try {
                fileOpenLauncher.launch(intent);
            } catch (android.content.ActivityNotFoundException e) {
                // Fallback para ROMs sin gestor de archivos SAF (AOSP puro, Huawei sin GMS, etc.)
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("*/*");
                fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    fileOpenLauncher.launch(fallback);
                } catch (android.content.ActivityNotFoundException e2) {
                    Toast.makeText(this, getString(R.string.str_no_file_manager), Toast.LENGTH_LONG).show();
                }
            }
        });

        btnQuickClear.setOnClickListener(v -> clearTransientRomState(true));

        btnEraseChip.setOnClickListener(v -> {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.str_confirm_erase_title)
                    .setMessage(R.string.str_confirm_erase_msg)
                    .setPositiveButton(R.string.str_yes_erase, (dialog, which) -> {
                        ensureProgrammerThenRun(() -> {
                            if (isDummyProgrammer()) {
                                executeMainDummyCommand("--erase");
                            } else {
                                executeFlashromTask("-p", selectedProgrammer, "--erase");
                            }
                        });
                    })
                    .setNegativeButton(R.string.str_cancelar, null)
                    .show();
        });

        handleUsbIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleUsbIntent(intent);
    }

    private void handleUsbIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
            UsbDevice device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
            if (device != null && usbController != null) {
                String devName = device.getProductName() != null ? device.getProductName() : getString(R.string.str_usb_device);
                log(getString(R.string.str_usb_device_attached) + ": " + devName);
                usbController.requestUsbPermission(device);
            }
        }
    }

    private void exportRomFileToUri(Uri uri) {
        File sourceFile = resolveWorkspaceFile(lastReadFile);
        if (sourceFile == null || !sourceFile.exists() || !sourceFile.isFile()) {
            log(getString(R.string.str_log_err_file_not_exist, lastReadFile));
            return;
        }
        try (InputStream in = new java.io.FileInputStream(sourceFile);
                OutputStream out = getContentResolver().openOutputStream(uri)) {

            if (out == null)
                throw new Exception("No se pudo obtener acceso de escritura al archivo destino.");

            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            log(getString(R.string.str_log_backup_success, lastReadFile));
            hasUnexportedRead = false;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(KEY_HAS_UNEXPORTED_READ, false)
                    .apply();
        } catch (Exception e) {
            log(getString(R.string.str_log_backup_error, e.getMessage()));
        }
    }

    /**
     * Evita que una lectura nueva o una ROM importada borren en silencio un
     * dump que el usuario todavía no ha exportado con SAVE ROM.
     */
    private void runAfterConfirmUnexportedRead(Runnable action) {
        File biosFile = new File(getFilesDir(), "bios.bin");
        boolean unexported = hasReadData && hasUnexportedRead
                && "bios.bin".equals(lastReadFile)
                && biosFile.exists() && biosFile.length() > 0;
        if (!unexported) {
            action.run();
            return;
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.str_unexported_read_title)
                .setMessage(R.string.str_unexported_read_msg)
                .setPositiveButton(R.string.str_unexported_read_continue,
                        (dialog, which) -> action.run())
                .setNeutralButton(R.string.str_unexported_read_save_first,
                        (dialog, which) -> btnExport.performClick())
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void importRomFiles(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            return;
        }
        clearTransientRomState(false);
        updateActiveFileUI();
        final int total = uris.size();
        if (total > 1) {
            log(getString(R.string.str_log_import_multiple, total));
        }
        executor.execute(() -> {
            int success = 0;
            String lastSaved = null;
            for (int i = 0; i < uris.size(); i++) {
                boolean alsoBiosAlias = success == 0;
                String saved = importSingleRom(uris.get(i), alsoBiosAlias);
                if (saved != null) {
                    success++;
                    lastSaved = saved;
                }
            }
            if (total > 1) {
                log(getString(R.string.str_log_import_summary, success, total));
            }
            if (lastSaved != null) {
                final String active = lastSaved;
                runOnUiThread(() -> {
                    hasReadData = true;
                    hasUnexportedRead = false;
                    setActiveFile(active, true);
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putBoolean(KEY_HAS_UNEXPORTED_READ, false)
                            .putString(KEY_BIOS_SOURCE, "Importado: " + active)
                            .apply();
                });
            }
            runOnUiThread(MainActivity.this::updateActiveFileUI);
        });
    }

    /**
     * Importa un único URI al espacio de trabajo. El primer archivo importado
     * se copia además a {@code bios.bin} por compatibilidad con el modo dummy y
     * el flujo histórico de la app. Devuelve el nombre relativo guardado.
     */
    private String importSingleRom(Uri uri, boolean alsoBiosAlias) {
        File outFile = null;
        try {
            String fileName = getString(R.string.str_archivo_a);
            long fileSize = -1;
            try {
                android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null);
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) fileName = cursor.getString(idx);
                    int sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                    if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx);
                    cursor.close();
                }
            } catch (Exception ignored) {
            }
            if (fileName == null || fileName.trim().isEmpty()) {
                fileName = getString(R.string.str_archivo_a);
            }

            long maxSize = 128L * 1024 * 1024; // 128 MB
            if (fileSize > maxSize) {
                log(getString(R.string.str_log_file_too_large, (int) (fileSize / 1024 / 1024), 128));
                return null;
            }

            boolean isIntelHex = fileName.toLowerCase(Locale.US).endsWith(".hex");
            String safeName = sanitizeWorkspaceName(fileName);
            String outputName = safeName;
            if (isIntelHex) {
                if (outputName.toLowerCase(Locale.US).endsWith(".hex")) {
                    outputName = outputName.substring(0, outputName.length() - 4) + ".bin";
                } else {
                    outputName = outputName + ".bin";
                }
            }
            File out = new File(getFilesDir(), outputName);
            outFile = out;

            long totalWritten = 0;
            boolean convertedHex = false;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new IllegalStateException(getString(R.string.str_err_open_file));
                }
                if (isIntelHex) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    long totalRead = 0;
                    while ((read = in.read(buffer)) != -1) {
                        totalRead += read;
                        if (totalRead > maxSize) {
                            throw new IOException("File too large");
                        }
                        baos.write(buffer, 0, read);
                    }
                    byte[] data = baos.toByteArray();
                    byte[] outputData;
                    if (data.length > 0 && data[0] == ':') {
                        byte[] parsed = parseIntelHex(data);
                        if (parsed.length == 0) {
                            log(getString(R.string.str_log_hex_no_data));
                            return null;
                        }
                        outputData = parsed;
                        convertedHex = true;
                    } else {
                        outputData = data;
                        isIntelHex = false;
                    }
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(outputData);
                    }
                    totalWritten = outputData.length;
                } else {
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        byte[] buffer = new byte[65536];
                        int read;
                        boolean firstChunk = true;
                        while ((read = in.read(buffer)) != -1) {
                            if (firstChunk) {
                                boolean looksLikeText = true;
                                int checkLen = Math.min(read, 512);
                                for (int i = 0; i < checkLen; i++) {
                                    int b = buffer[i] & 0xFF;
                                    if (b < 0x09 || (b > 0x0D && b < 0x20 && b != 0x1A)) {
                                        looksLikeText = false;
                                        break;
                                    }
                                }
                                if (looksLikeText && fileSize < 1024) {
                                    log(getString(R.string.str_log_warn_plain_text, fileName));
                                }
                                firstChunk = false;
                            }
                            totalWritten += read;
                            if (totalWritten > maxSize) {
                                throw new IOException("File too large");
                            }
                            fos.write(buffer, 0, read);
                        }
                    }
                }
            }

            if (totalWritten == 0) {
                log(getString(R.string.str_log_file_empty));
                if (out.exists()) {
                    out.delete();
                }
                return null;
            }

            String sizeStr = TerminalExecutor.formatFileSize(totalWritten);
            log(getString(R.string.str_log_rom_imported, fileName, sizeStr,
                    (isIntelHex ? getString(R.string.str_intel_hex) : getString(R.string.str_raw_binary))));
            if (convertedHex) {
                log(getString(R.string.str_log_intel_hex_converted));
            }
            if (alsoBiosAlias) {
                File biosFile = new File(getFilesDir(), "bios.bin");
                boolean same = out.getCanonicalPath().equals(biosFile.getCanonicalPath());
                if (same || copyFileContents(out, biosFile)) {
                    log(getString(R.string.str_log_file_saved_bios));
                } else {
                    log(getString(R.string.str_log_warn_copy_failed));
                }
            } else if (!"bios.bin".equals(outputName)) {
                log(getString(R.string.str_log_file_also_avail, outputName));
            }
            return outputName;
        } catch (Exception e) {
            log(getString(R.string.str_log_err_copy_storage, e.getMessage()));
            if (outFile != null && outFile.exists()) {
                // No dejar archivos parciales si falló la copia/importación.
                outFile.delete();
            }
            return null;
        }
    }

    private String sanitizeWorkspaceName(String name) {
        String safe = name == null ? "" : name.replaceAll("[^a-zA-Z0-9_\\-\\.]", "_");
        if (safe.isEmpty() || ".".equals(safe) || "..".equals(safe)) {
            safe = "rom.bin";
        }
        if (safe.startsWith(".")) {
            safe = "rom" + safe;
        }
        if (safe.equalsIgnoreCase("usr") || safe.equalsIgnoreCase("fake_root")
                || safe.equalsIgnoreCase("lib") || safe.equalsIgnoreCase("bin")) {
            safe = "_" + safe;
        }
        return safe;
    }

    private boolean copyFileContents(File source, File destination) {
        try (InputStream in = new FileInputStream(source);
             OutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "No se pudo copiar " + source.getName() + " -> " + destination.getName(), e);
            return false;
        }
    }

    private byte[] parseIntelHex(byte[] source) {
        return com.diamon.curso.utils.IntelHexParser.parse(source);
    }

    private void clearTransientRomState(boolean notifyUser) {
        String[] transientFiles = { "bios.bin", "read_test.bin", "bios_test.bin" };
        List<String> deletedFiles = new ArrayList<>();
        boolean anyDeleted = false;

        for (String fileName : transientFiles) {
            try {
                File f = new File(getFilesDir(), fileName);
                if (f.exists()) {
                    if (f.delete()) {
                        deletedFiles.add(fileName);
                        anyDeleted = true;
                    } else {
                        Log.w(TAG, "No se pudo eliminar archivo temporal: " + fileName);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error eliminando archivo temporal " + fileName, e);
            }
        }

        hasReadData = false;
        hasUnexportedRead = false;
        lastReadFile = "bios.bin";
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .remove(KEY_BIOS_SOURCE)
                .remove(KEY_LAST_READ_FILE)
                .putBoolean(KEY_HAS_UNEXPORTED_READ, false)
                .apply();

        if (notifyUser) {
            if (anyDeleted) {
                log(getString(R.string.str_log_temp_deleted, android.text.TextUtils.join(", ", deletedFiles)));
            } else {
                log(getString(R.string.str_log_no_temp_files));
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            updateActiveFileUI();
        } else {
            runOnUiThread(this::updateActiveFileUI);
        }
    }

    private void ensureProgrammerThenRun(Runnable action) {
        if (selectedProgrammer == null || selectedProgrammer.trim().isEmpty()) {
            log(getString(R.string.str_log_err_no_prog_selected));
            return;
        }
        // Dummy no requiere USB conectado
        if (isDummyProgrammer()) {
            action.run();
            return;
        }
        // Los programadores PCI/I2C/MTD/paralelo acceden a un bus local, no a USB.
        if (isLocalProgrammer()) {
            usbController.closePtyBridge();
            action.run();
            return;
        }
        // Programador USB real: verificar que hay conexión
        if (!usbController.isConnected()) {
            log(getString(R.string.str_log_err_no_usb_connected));
            return;
        }
        // ── Programadores seriales (serprog, buspirate_spi, spidriver): iniciar PTY ──
        if (UsbController.needsPtyBridge(selectedProgrammer)) {
            if (!usbController.ensurePtyBridge(selectedProgrammer)) {
                log(getString(R.string.str_log_warn_pty_not_ready));
                action.run();
                return;
            }
            PtyBridge ptyBridge = usbController.getPtyBridge();
            if (ptyBridge == null || !ptyBridge.isOpen()) {
                log(getString(R.string.str_log_warn_pty_not_ready));
                action.run();
                return;
            }

            final boolean isSerprog = "serprog".equals(selectedProgrammer);
            if (isSerprog) {
                log(getString(R.string.str_log_syncing_arduino));
            } else {
                log(getString(R.string.str_log_starting_pty, selectedProgrammer));
            }

            final com.diamon.curso.core.PtyBridge currentBridge = ptyBridge;
            executor.execute(() -> {
                if (currentBridge == null) {
                    runOnUiThread(() -> log(getString(R.string.str_log_pty_connection_lost)));
                    return;
                }
                // Serprog usa un handshake solicitado (HELLO/NOP/ACK) y no
                // escanea datos SPI; los demás (buspirate, spidriver) solo
                // activan DTR/RTS + purge.
                boolean ready = isSerprog
                        ? currentBridge.prepareForFlashromSession(8000)
                        : currentBridge.prepareForSerialSession();
                runOnUiThread(() -> {
                    if (!ready) {
                        log(getString(R.string.str_log_err_prepare_serial));
                        currentBridge.close();
                        if (usbController.getPtyBridge() == currentBridge) usbController.closePtyBridge();
                        return;
                    }
                    currentBridge.purge();
                    if (!currentBridge.isForwardingActive()) {
                        if (!usbController.startBridgeForwarding(selectedProgrammer)) {
                            log(getString(R.string.str_log_err_prepare_serial));
                            return;
                        }
                        log(getString(R.string.str_log_forwarding_active));
                    }
                    log(getString(R.string.str_log_pty_bridge_ready));
                    action.run();
                });
            });
        } else {
            // Programadores USB directos (CH341A, CH347, FT2232, etc.): cerrar puente PTY
            // para liberar las interfaces USB y evitar conflictos con ANDROID_USB_FD / libusb.
            usbController.closePtyBridge();
            action.run();
        }
    }

    /**
     * Aplica los insets de ventana manteniendo la barra superior pegada al borde
     * físico de la pantalla (igual que PIC k150).
     *
     * Importante: NO se usa displayCutout para el borde superior. En este
     * dispositivo el recorte de cámara mide 72 px y aunque las barras del
     * sistema estén ocultas (modo inmersivo) ese inset seguía aplicándose,
     * dejando una franja azul vacía encima del título. El recorte solo se
     * respeta en los laterales (modo horizontal).
     */
    private void aplicarWindowInsets(View vistaPrincipal) {
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(vistaPrincipal, (v, windowInsets) -> {
            androidx.core.graphics.Insets barras;
            androidx.core.graphics.Insets recorte;
            androidx.core.graphics.Insets ime;
            try {
                barras = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                recorte = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
                ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            } catch (Throwable t) {
                barras = androidx.core.graphics.Insets.NONE;
                recorte = androidx.core.graphics.Insets.NONE;
                ime = androidx.core.graphics.Insets.NONE;
            }
            v.setPadding(
                    Math.max(barras.left, recorte.left),
                    barras.top,
                    Math.max(barras.right, recorte.right),
                    Math.max(Math.max(barras.bottom, recorte.bottom), ime.bottom));
            final int imeBottom = ime.bottom;
            lastImeBottom = imeBottom;
            v.post(() -> adjustControlsForIme(imeBottom, v));
            return windowInsets;
        });
    }

    /**
     * Cuando el teclado (IME) está visible reduce la altura máxima del panel
     * de controles para reservar espacio a la barra de entrada y al historial
     * de la terminal. El panel sigue visible (no se oculta automáticamente) y
     * puede desplazarse; al cerrar el teclado recupera su altura normal.
     */
    private void adjustControlsForIme(int imeBottom, View root) {
        if (scrollControls == null || root == null) return;
        ViewGroup.LayoutParams lp = scrollControls.getLayoutParams();
        if (lp == null) return;
        if (imeBottom <= 0) {
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                scrollControls.setLayoutParams(lp);
            }
            return;
        }
        if (scrollControls.getVisibility() != View.VISIBLE) return;
        int density = (int) getResources().getDisplayMetrics().density;
        int rootHeight = root.getHeight() > 0
                ? root.getHeight()
                : getResources().getDisplayMetrics().heightPixels;
        int appBarHeight = appBarLayout != null && appBarLayout.getHeight() > 0
                ? appBarLayout.getHeight() : 64 * density;
        int adHeight = adContainer != null && adContainer.getVisibility() == View.VISIBLE
                && adContainer.getHeight() > 0 ? adContainer.getHeight() : 0;
        int mainPad = layoutMainUI != null
                ? layoutMainUI.getPaddingTop() + layoutMainUI.getPaddingBottom() : 0;
        int toolbarHeight = terminalToolbar != null && terminalToolbar.getHeight() > 0
                ? terminalToolbar.getHeight() : 39 * density;
        int inputHeight = layoutCommandInput != null && layoutCommandInput.getHeight() > 0
                ? layoutCommandInput.getHeight() : 48 * density;
        int available = rootHeight - root.getPaddingTop() - root.getPaddingBottom()
                - appBarHeight - adHeight - mainPad;
        int minLog = 64 * density;
        int cap = available - toolbarHeight - inputHeight - minLog;
        if (cap < 56 * density) {
            minLog = 32 * density;
            cap = available - toolbarHeight - inputHeight - minLog;
        }
        cap = Math.max(40 * density, Math.min(cap, 220 * density));
        if (lp.height != cap) {
            lp.height = cap;
            scrollControls.setLayoutParams(lp);
        }
    }

    /** Oculta las barras del sistema en modo inmersivo, igual que PIC k150. */
    private void ocultarBarrasSistema() {
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            try {
                controller.hide(WindowInsetsCompat.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.setAppearanceLightStatusBars(false);
                controller.setAppearanceLightNavigationBars(false);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            ocultarBarrasSistema();
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        ocultarBarrasSistema();
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ocultarBarrasSistema();
        if (mostrarPublicidad != null) {
            if (mostrarPublicidad.isAdDisabled()) {
                mostrarPublicidad.ocultarBanner();
                destroyNativeAd();
            } else {
                mostrarPublicidad.mostrarBanner();
                if (currentNativeAd == null) {
                    // Al volver a la app se da una oportunidad nueva: los "No fill"
                    // anteriores no deben bloquear una petición futura.
                    nativeRetryCount = 0;
                    loadNativeAd();
                }
            }
            mostrarPublicidad.resumenBanner();
        }
        // Recargar preferencias al volver si hubo cambios (ej: se cambio el chip o se
        // limpiaron terminales)
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String updatedProgrammer = prefs.getString(KEY_PROGRAMMER, "ch341a_spi");
        if (!updatedProgrammer.equals(selectedProgrammer)) {
            selectedProgrammer = updatedProgrammer;
            log(getString(R.string.str_log_prog_modified_settings, selectedProgrammer));
            // Habilitar botones si es dummy o de bus local (no requieren USB)
            if (isDummyProgrammer() || isLocalProgrammer()) {
                btnProbe.setEnabled(true);
                btnVerify.setEnabled(true);
                btnRead.setEnabled(true);
                btnWrite.setEnabled(true);
                btnEraseChip.setEnabled(true);
                if (isDummyProgrammer()) {
                    log(getString(R.string.str_log_dummy_mode_active));
                }
            }
        }
        gestionarProTimer();
    }

    @Override
    protected void onPause() {
        proTimerHandler.removeCallbacks(proTimerRunnable);
        if (mostrarPublicidad != null) {
            mostrarPublicidad.pausarBanner();
        }
        super.onPause();
    }

    private void executeCustomFlashromCommand(String rawCommand) {
        if (rawCommand == null) {
            return;
        }
        String[] parts = TerminalExecutor.splitCommandLine(rawCommand.trim());
        if (parts.length == 0 || !("flashrom".equals(parts[0])
                || "./flashrom".equals(parts[0]) || "flashrom_bin".equals(parts[0]))) {
            log(getString(R.string.str_err_missing_flashrom_prefix));
            return;
        }
        String[] args = Arrays.copyOfRange(parts, 1, parts.length);
        executeCustomFlashromArgs(args, getFilesDir());
    }

    /**
     * Ejecuta argumentos arbitrarios de flashrom (sin el prefijo "flashrom").
     * Las rutas relativas de archivos se resuelven contra {@code workDir}, que
     * es el directorio actual de la terminal interactiva.
     */
    private void executeCustomFlashromArgs(String[] args, File workDir) {
        if (flashromExecutor.isRunning()) {
            log(getString(R.string.str_err_flashrom_running));
            return;
        }
        final String[] originalArgs = args == null ? new String[0] : Arrays.copyOf(args, args.length);
        // Las operaciones que modifican la protección de escritura (SR1/SR2/SR3)
        // son herramientas Pro; se exige Pro activo aunque se escriban en la terminal.
        if (ProToolPolicy.requiresPro(originalArgs)
                && (proPassManager == null || !proPassManager.isProActive(billingManager))) {
            handleProFeature(getString(R.string.menu_unlock_status_registers),
                    () -> executeCustomFlashromArgs(originalArgs, workDir));
            return;
        }
        args = expandFlashromPaths(originalArgs);
        args = applyVerifyWritePreference(args);
        if (hasReadToBiosArg(args)) {
            clearTransientRomState(false);
        }

        // ── Programadores seriales: si el comando usa "-p serprog/buspirate_spi/spidriver"
        // activar puente PTY↔USB ──
        String detectedSerialProg = null;
        String detectedProgBase = null;
        for (int i = 0; i < args.length; i++) {
            if ("-p".equals(args[i]) && i + 1 < args.length) {
                String pVal = args[i + 1];
                int colon = pVal.indexOf(':');
                detectedProgBase = (colon > 0) ? pVal.substring(0, colon) : pVal;
                if (pVal.startsWith("serprog") || pVal.startsWith("buspirate_spi") || pVal.startsWith("spidriver")) {
                    detectedSerialProg = detectedProgBase;
                }
                break;
            }
        }
        // Un programador USB directo no debe ejecutarse con el puente PTY abierto.
        if (detectedSerialProg == null && detectedProgBase != null
                && !detectedProgBase.startsWith("dummy")
                && !UsbController.isLocalProgrammer(detectedProgBase)) {
            usbController.closePtyBridge();
        }

        if (detectedSerialProg != null && usbController.getPtyBridge() != null && usbController.getPtyBridge().isOpen()) {
            PtyBridge ptyBridge = usbController.getPtyBridge();
            if (!ptyBridge.isForwardingActive()) {
                log(getString(R.string.str_log_starting_pty, detectedSerialProg));
                ptyBridge.purge();
                if (!usbController.startBridgeForwarding(detectedSerialProg)) {
                    log(getString(R.string.str_log_err_prepare_serial));
                    return;
                }
                log(getString(R.string.str_log_forwarding_active));
            }

            final String bareProgName = detectedSerialProg;
            List<String> argList = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                if ("-p".equals(args[i]) && i + 1 < args.length
                        && (bareProgName.equals(args[i + 1]) || args[i + 1].startsWith(bareProgName + ":"))) {
                    argList.add("-p");
                    argList.add(usbController.buildPtyProgrammerParam(bareProgName));
                    i++;
                } else {
                    argList.add(args[i]);
                }
            }
            args = argList.toArray(new String[0]);
        }

        File preferredFlashromBin = new File(getFilesDir(), "usr/sbin/flashrom");
        if (!preferredFlashromBin.exists()) {
            log(getString(R.string.str_log_warn_fallback_jnilibs));
            preferredFlashromBin = new File(getApplicationInfo().nativeLibraryDir, "libflashrom_bin.so");
        }
        if (!preferredFlashromBin.exists()) {
            log(getString(R.string.str_err_critical_flashrom_missing, preferredFlashromBin.getAbsolutePath()));
            return;
        }
        File operationDir = (workDir != null && workDir.isDirectory()) ? workDir : getFilesDir();
        operationWorkingDir = operationDir;
        maybeCreatePreFlashSnapshot(args, operationDir);
        flashromNotificationText = describeFlashromOperation(args);
        log("$ flashrom " + android.text.TextUtils.join(" ", args));
        // Arrancar el servicio en primer plano mientras la app aún es visible;
        // la notificación persistente evita que Android mate el proceso nativo.
        FlashromOperationService.start(this, flashromNotificationText);

        flashromExecutor.execute(preferredFlashromBin, args, usbController.getCurrentFd(),
                UsbController.needsPtyBridge(detectedSerialProg != null ? detectedSerialProg : ""),
                detectedSerialProg != null ? detectedSerialProg : "", operationDir);
    }

    private String describeFlashromOperation(String[] args) {
        if (args != null) {
            for (String arg : args) {
                if ("-r".equals(arg) || "--read".equals(arg)
                        || "-x".equals(arg) || "--extract".equals(arg)) {
                    return getString(R.string.flashrom_notification_reading);
                }
                if ("-w".equals(arg) || "--write".equals(arg)) {
                    return getString(R.string.flashrom_notification_writing);
                }
                if ("-v".equals(arg) || "--verify".equals(arg)) {
                    return getString(R.string.flashrom_notification_verifying);
                }
                if ("--erase".equals(arg) || "-E".equals(arg)) {
                    return getString(R.string.flashrom_notification_erasing);
                }
            }
        }
        return getString(R.string.flashrom_notification_running);
    }

    private boolean hasReadToBiosArg(String[] args) {
        if (args == null) {
            return false;
        }
        String biosAbsolute = new File(getFilesDir(), "bios.bin").getAbsolutePath();
        for (int i = 0; i + 1 < args.length; i++) {
            if (("-r".equals(args[i]) || "--read".equals(args[i]))
                    && ("bios.bin".equals(args[i + 1]) || biosAbsolute.equals(args[i + 1]))) {
                return true;
            }
        }
        return false;
    }

    /**
     * La terminal usa ~ como raíz del espacio de trabajo. flashrom no expande
     * el tilde por sí mismo, así que convertimos los argumentos ~/... a rutas
     * absolutas antes de lanzarlo.
     */
    private String[] expandFlashromPaths(String[] args) {
        if (args == null) {
            return new String[0];
        }
        String[] expanded = Arrays.copyOf(args, args.length);
        for (int i = 0; i < expanded.length; i++) {
            String arg = expanded[i];
            if (arg == null) continue;
            if ("~".equals(arg)) {
                expanded[i] = getFilesDir().getAbsolutePath();
            } else if (arg.startsWith("~/")) {
                expanded[i] = new File(getFilesDir(), arg.substring(2)).getAbsolutePath();
            }
        }
        return expanded;
    }

    private void executeFlashromTask(String... args) {
        executeFlashromTaskInDir(getFilesDir(), args);
    }

    private void executeFlashromTaskInDir(File workDir, String... args) {
        if (flashromExecutor.isRunning()) {
            log(getString(R.string.str_err_flashrom_running));
            return;
        }

        // Dummy y los programadores de bus local no necesitan FD de USB.
        if (!usbController.isConnected() && !isDummyProgrammer() && !isLocalProgrammer()) {
            log(getString(R.string.str_err_logical_usb_lost));
            return;
        }

        args = expandFlashromPaths(args);
        if (hasReadToBiosArg(args)) {
            clearTransientRomState(false);
        }

        String[] effectiveArgs = Arrays.copyOf(args, args.length);
        if (!FlashromExecutor.hasChipArgument(effectiveArgs)
                && selectedChip != null && !selectedChip.trim().isEmpty()
                && !isDummyProgrammer()) {
            effectiveArgs = FlashromExecutor.withChipArgument(effectiveArgs, selectedChip);
        }

        // Aplicar la frecuencia SPI solo a los comandos generados por la GUI
        // y a los atajos de la terminal (los comandos "flashrom ..." escritos
        // manualmente no pasan por aquí).
        String spiSpeed = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(SpiSpeed.PREF_KEY, SpiSpeed.DEFAULT);
        for (int i = 0; i < effectiveArgs.length - 1; i++) {
            if ("-p".equals(effectiveArgs[i])) {
                effectiveArgs[i + 1] = SpiSpeed.applyToProgrammer(effectiveArgs[i + 1], spiSpeed);
                i++;
            }
        }

        String[] resolvedArgs = effectiveArgs;
        PtyBridge ptyBridge = usbController.getPtyBridge();
        if (ptyBridge != null && ptyBridge.isOpen()) {
            List<String> argList = new ArrayList<>();
            for (int i = 0; i < effectiveArgs.length; i++) {
                if ("-p".equals(effectiveArgs[i]) && i + 1 < effectiveArgs.length && UsbController.needsPtyBridge(effectiveArgs[i + 1])) {
                    argList.add("-p");
                    String progName = effectiveArgs[i + 1];
                    int colon = progName.indexOf(':');
                    String bareProg = (colon > 0) ? progName.substring(0, colon) : progName;
                    argList.add(usbController.buildPtyProgrammerParam(bareProg));
                    i++;
                } else {
                    argList.add(effectiveArgs[i]);
                }
            }
            resolvedArgs = argList.toArray(new String[0]);
        }

        File preferredFlashromBin = new File(getFilesDir(), "usr/sbin/flashrom");
        if (!preferredFlashromBin.exists()) {
            log(getString(R.string.str_log_warn_fallback_jnilibs));
            preferredFlashromBin = new File(getApplicationInfo().nativeLibraryDir, "libflashrom_bin.so");
        }
        if (!preferredFlashromBin.exists()) {
            log(getString(R.string.str_err_critical_flashrom_missing, preferredFlashromBin.getAbsolutePath()));
            return;
        }

        log("$ flashrom " + android.text.TextUtils.join(" ", effectiveArgs));

        // Configurar si saltar verificación en escritura
        boolean isLongOp = false;
        for (String arg : resolvedArgs) {
            if ("-r".equals(arg) || "--read".equals(arg)
                    || "-w".equals(arg) || "--write".equals(arg)
                    || "-v".equals(arg) || "--verify".equals(arg)
                    || "-x".equals(arg) || "--extract".equals(arg)
                    || "-E".equals(arg) || "--erase".equals(arg)) {
                isLongOp = true;
                break;
            }
        }

        List<String> finalArgsList = new ArrayList<>(Arrays.asList(applyVerifyWritePreference(resolvedArgs)));

        if (isLongOp && !finalArgsList.contains("--progress")) {
            finalArgsList.add("--progress");
        }

        resolvedArgs = finalArgsList.toArray(new String[0]);
        File operationDir = (workDir != null && workDir.isDirectory()) ? workDir : getFilesDir();
        operationWorkingDir = operationDir;
        maybeCreatePreFlashSnapshot(resolvedArgs, operationDir);
        flashromNotificationText = describeFlashromOperation(resolvedArgs);
        FlashromOperationService.start(this, flashromNotificationText);

        flashromExecutor.execute(preferredFlashromBin, resolvedArgs, usbController.getCurrentFd(),
                UsbController.needsPtyBridge(selectedProgrammer), selectedProgrammer, operationDir);
    }

    /**
     * Aplica la casilla "Verify Write": si está desmarcada y los argumentos incluyen una
     * escritura (-w), agrega -n (--noverify) a flashrom. Es común a todas las rutas de
     * ejecución (programadores USB, serie y modo dummy).
     */
    private String[] applyVerifyWritePreference(String[] args) {
        boolean verifyWrite = cbVerifyWrite != null && cbVerifyWrite.isChecked();
        String[] result = FlashromExecutor.applyVerifyWritePreference(args, verifyWrite);
        if (!verifyWrite && result != null && args != null && result.length > args.length) {
            log(getString(R.string.str_log_verify_disabled));
        }
        return result;
    }

    /**
     * Si el usuario tiene Pro activo (compra permanente o pase de video) y la
     * operación es una escritura, guarda un snapshot automático en la bóveda
     * Antibrick. Se aplica a todas las rutas: GUI, terminal, atajos y regiones.
     */
    private void maybeCreatePreFlashSnapshot(String[] args, File workDir) {
        if (proPassManager == null || !proPassManager.isProActive(billingManager)) return;
        if (!ProToolPolicy.isWriteOperation(args)) return;
        if (isDummyProgrammer()) return;
        String relativePath = ProToolPolicy.findWriteSourcePath(args);
        if (relativePath == null) return;
        File source = new File(relativePath);
        if (!source.isAbsolute() && workDir != null) {
            source = new File(workDir, relativePath);
        }
        if (!source.exists() || !source.isFile() || source.length() <= 0) return;
        try {
            SafetyVaultManager vault = SafetyVaultManager.getInstance(this);
            String targetChip = (selectedChip != null && !selectedChip.trim().isEmpty())
                    ? selectedChip.trim() : selectedProgrammer;
            SafetyVaultManager.VaultBackup backup = vault.createPreFlashSnapshot(source, targetChip);
            log(getString(R.string.str_log_vault_snapshot_saved, backup.getFile().getName()));
        } catch (Exception ex) {
            log(getString(R.string.str_log_vault_snapshot_error, ex.getMessage()));
        }
    }

    private boolean isDummyProgrammer() {
        return selectedProgrammer != null && selectedProgrammer.startsWith("dummy");
    }

    private boolean isLocalProgrammer() {
        return UsbController.isLocalProgrammer(selectedProgrammer);
    }

    /** Detecta un "-p <programador>" de bus local en un comando manual. */
    private boolean commandUsesLocalProgrammer(String rawCommand) {
        String[] tokens = rawCommand.split("\\s+");
        for (int i = 0; i + 1 < tokens.length; i++) {
            if ("-p".equals(tokens[i])) {
                return UsbController.isLocalProgrammer(tokens[i + 1]);
            }
        }
        return false;
    }

    private void log(String message) {
        Log.i(TAG, message);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            appendLogOnUi(message);
        } else {
            runOnUiThread(() -> appendLogOnUi(message));
        }
    }

    private void logRaw(String chunk) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            appendRawLogOnUi(chunk);
        } else {
            runOnUiThread(() -> appendRawLogOnUi(chunk));
        }
    }

    private void appendLogOnUi(String message) {
        appendRawLogOnUi(message + "\n");
    }

    private void appendRawLogOnUi(String text) {
        synchronized (consoleLines) {
            if (consoleLines.isEmpty()) {
                consoleLines.add(new StringBuilder());
                currentLineIndex = 0;
            }

            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\n') {
                    consoleLines.add(new StringBuilder());
                    currentLineIndex = consoleLines.size() - 1;
                    cursorAtStartOfLine = false;
                } else if (c == '\r') {
                    cursorAtStartOfLine = true;
                } else if (c == '\b') {
                    StringBuilder currentLine = consoleLines.get(currentLineIndex);
                    if (currentLine.length() > 0) {
                        currentLine.setLength(currentLine.length() - 1);
                    }
                } else {
                    StringBuilder currentLine = consoleLines.get(currentLineIndex);
                    if (cursorAtStartOfLine) {
                        currentLine.setLength(0); // Overwrite the line from the start
                        cursorAtStartOfLine = false;
                    }
                    currentLine.append(c);
                }
            }

            // Limit console buffer size to 1000 lines to prevent memory issues
            while (consoleLines.size() > 1000) {
                consoleLines.remove(0);
                currentLineIndex--;
            }
            if (currentLineIndex < 0) {
                currentLineIndex = 0;
            }
        }

        if (!isLogUpdatePending) {
            isLogUpdatePending = true;
            logHandler.postDelayed(logUpdater, 80); // Fast 80ms refresh for responsive feel
        }
    }

    private void setupLogCopySupport() {
        tvLog.setTextIsSelectable(true);
        tvLog.setLongClickable(true);
        tvLog.setOnLongClickListener(v -> {
            copyLogToClipboard();
            return true;
        });
    }

    private void copyLogToClipboard() {
        String logs = tvLog == null || tvLog.getText() == null ? "" : tvLog.getText().toString();
        if (logs.trim().isEmpty()) {
            Toast.makeText(this, R.string.str_no_log_to_copy, Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, R.string.str_clipboard_error, Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("flash_spi_tool_logs", logs));
        Toast.makeText(this, R.string.str_logs_copied, Toast.LENGTH_SHORT).show();
    }

    private void setupTerminalControls() {
        terminalExecutor = new TerminalExecutor(this, new TerminalExecutor.Callback() {
            @Override
            public void onOutput(String text) {
                logRaw(text);
            }

            @Override
            public void onClearRequested() {
                clearTerminalOutput();
            }

            @Override
            public void onWorkingDirectoryChanged(File dir) {
                updateTerminalPrompt();
            }

            @Override
            public void onFlashromCommand(String[] tokens, File workingDir) {
                handleTerminalFlashromCommand(tokens, workingDir);
            }

            @Override
            public void onCommandFinished(int exitCode) {
                updateActiveFileUI();
            }

            @Override
            public void onShellCommandStarted() {
                if (btnAbort != null) btnAbort.setVisibility(View.VISIBLE);
            }

            @Override
            public void onShellCommandFinished() {
                if (btnAbort != null && (flashromExecutor == null || !flashromExecutor.isRunning())) {
                    btnAbort.setVisibility(View.GONE);
                }
            }
        });

        if (btnAbort != null) {
            btnAbort.setOnClickListener(v -> {
                FlashromOperationService.stop(getApplicationContext());
                if (terminalExecutor != null) {
                    terminalExecutor.abortCurrentCommand();
                }
                flashromExecutor.abort();
            });
        }
        if (btnSend != null) btnSend.setOnClickListener(v -> submitTerminalCommand());
        if (btnToggleControls != null) {
            btnToggleControls.setOnClickListener(v -> toggleControlsVisibility());
        }
        if (etCommand != null) {
            etCommand.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                        && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    submitTerminalCommand();
                    return true;
                }
                return false;
            });
            etCommand.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        navigateHistory(-1);
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        navigateHistory(1);
                        return true;
                    }
                }
                return false;
            });
        }
        if (btnHistoryPrev != null) btnHistoryPrev.setOnClickListener(v -> navigateHistory(-1));
        if (btnHistoryNext != null) btnHistoryNext.setOnClickListener(v -> navigateHistory(1));
        if (btnArrowLeft != null) btnArrowLeft.setOnClickListener(v -> moveTerminalCursor(-1));
        if (btnArrowRight != null) btnArrowRight.setOnClickListener(v -> moveTerminalCursor(1));
        if (btnTab != null) btnTab.setOnClickListener(v -> performTerminalTab());
        if (btnDelete != null) btnDelete.setOnClickListener(v -> backspaceTerminal());
        if (btnPaste != null) btnPaste.setOnClickListener(v -> pasteToTerminal());
        if (btnCopyLog != null) btnCopyLog.setOnClickListener(v -> copyLogToClipboard());
        if (btnTerminalClear != null) btnTerminalClear.setOnClickListener(v -> clearTerminalOutput());
        updateControlsToggleIcon();
        updateTerminalPrompt();
    }

    private void updateControlsToggleIcon() {
        if (btnToggleControls == null || layoutControls == null) return;
        boolean visible = layoutControls.getVisibility() == View.VISIBLE;
        btnToggleControls.setImageResource(visible
                ? R.drawable.ic_controls_collapse : R.drawable.ic_controls_expand);
        btnToggleControls.setContentDescription(getString(visible
                ? R.string.terminal_controls_hide : R.string.terminal_controls_show));
    }

    private void updateTerminalPrompt() {
        if (tvPrompt == null) return;
        String path = terminalExecutor != null ? terminalExecutor.getDisplayPath(terminalExecutor.getCurrentDir()) : "~";
        tvPrompt.setText(path + " " + getString(R.string.terminal_prompt));
    }

    private void toggleControlsVisibility() {
        if (layoutControls == null) return;
        boolean show = layoutControls.getVisibility() != View.VISIBLE;
        layoutControls.setVisibility(show ? View.VISIBLE : View.GONE);
        if (scrollControls != null) {
            scrollControls.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        updateControlsToggleIcon();
        if (show) {
            if (lastImeBottom > 0) {
                View root = findViewById(R.id.main);
                if (root != null) {
                    root.post(() -> adjustControlsForIme(lastImeBottom, root));
                }
            }
            if (etCommand != null) {
                etCommand.clearFocus();
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(etCommand.getWindowToken(), 0);
                }
            }
        }
    }

    private void submitTerminalCommand() {
        if (etCommand == null || terminalExecutor == null) return;
        String cmd = etCommand.getText() == null ? "" : etCommand.getText().toString().trim();
        if (cmd.isEmpty()) {
            return;
        }
        etCommand.setText("");
        historyIndex = -1;
        historyDraft = "";
        String prompt = tvPrompt != null && tvPrompt.getText() != null ? tvPrompt.getText().toString() : "$";
        log(prompt + " " + cmd);
        terminalExecutor.execute(cmd);
    }

    private void navigateHistory(int direction) {
        if (etCommand == null || terminalExecutor == null) return;
        List<String> history = terminalExecutor.getHistory();
        if (history.isEmpty()) {
            return;
        }
        if (historyIndex == -1) {
            historyIndex = history.size();
            historyDraft = etCommand.getText() == null ? "" : etCommand.getText().toString();
        }
        int newIndex = historyIndex + direction;
        if (newIndex < 0) {
            newIndex = 0;
        }
        if (newIndex >= history.size()) {
            historyIndex = -1;
            etCommand.setText(historyDraft);
            etCommand.setSelection(etCommand.getText() == null ? 0 : etCommand.getText().length());
            return;
        }
        historyIndex = newIndex;
        String command = history.get(historyIndex);
        etCommand.setText(command);
        etCommand.setSelection(command.length());
    }

    private void moveTerminalCursor(int delta) {
        if (etCommand == null) return;
        int start = Math.max(0, etCommand.getSelectionStart());
        int end = Math.max(0, etCommand.getSelectionEnd());
        int newPos;
        if (start != end) {
            newPos = delta < 0 ? Math.min(start, end) : Math.max(start, end);
        } else {
            newPos = Math.max(0, Math.min(start + delta, etCommand.length()));
        }
        etCommand.setSelection(newPos);
    }

    private void performTerminalTab() {
        if (etCommand == null) return;
        int start = Math.max(0, etCommand.getSelectionStart());
        int end = Math.max(0, etCommand.getSelectionEnd());
        if (start > end) {
            int tmp = start;
            start = end;
            end = tmp;
        }
        etCommand.getText().replace(start, end, "    ");
    }

    private void backspaceTerminal() {
        if (etCommand == null) return;
        int start = Math.max(0, etCommand.getSelectionStart());
        int end = Math.max(0, etCommand.getSelectionEnd());
        if (start > end) {
            int tmp = start;
            start = end;
            end = tmp;
        }
        if (start != end) {
            etCommand.getText().delete(start, end);
        } else if (start > 0) {
            etCommand.getText().delete(start - 1, start);
        }
    }

    private void pasteToTerminal() {
        if (etCommand == null) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip() || clipboard.getPrimaryClip() == null
                || clipboard.getPrimaryClip().getItemCount() == 0) {
            return;
        }
        CharSequence clip = clipboard.getPrimaryClip().getItemAt(0).getText();
        if (clip == null) return;
        int start = Math.max(0, etCommand.getSelectionStart());
        int end = Math.max(0, etCommand.getSelectionEnd());
        if (start > end) {
            int tmp = start;
            start = end;
            end = tmp;
        }
        etCommand.getText().replace(start, end, clip.toString());
    }

    private void clearTerminalOutput() {
        logHandler.removeCallbacks(logUpdater);
        isLogUpdatePending = false;
        synchronized (consoleLines) {
            consoleLines.clear();
            currentLineIndex = -1;
            cursorAtStartOfLine = false;
        }
        if (tvLog != null) {
            tvLog.setText("");
        }
    }

    private void handleTerminalFlashromCommand(String[] tokens, File workingDir) {
        if (tokens == null || tokens.length == 0) {
            return;
        }
        String cmd = tokens[0].toLowerCase(Locale.US);
        File workDir = (workingDir != null && workingDir.isDirectory()) ? workingDir : getFilesDir();

        if (TerminalExecutor.isCh341EepromCommand(tokens[0])) {
            handleCh341EepromTerminalCommand(tokens, workDir);
            return;
        }

        if ("flashrom".equals(cmd) || "./flashrom".equals(cmd) || "flashrom_bin".equals(cmd)) {
            String[] args = tokens.length > 1 ? Arrays.copyOfRange(tokens, 1, tokens.length) : new String[0];
            if (args.length == 0) {
                log(getString(R.string.str_log_write_command_help));
                return;
            }
            String raw = android.text.TextUtils.join(" ", args);
            if (raw.contains("-p") && !raw.contains("dummy")
                    && !commandUsesLocalProgrammer(raw) && !usbController.isConnected()) {
                log(getString(R.string.str_log_warn_no_usb));
                log(getString(R.string.str_log_dummy_ok));
            }
            executeCustomFlashromArgs(args, workDir);
            return;
        }

        if ("chip".equals(cmd)) {
            if (tokens.length < 2) {
                log("[CHIP] " + (selectedChip == null || selectedChip.trim().isEmpty()
                        ? getString(R.string.str_chip_auto) : selectedChip));
            } else {
                setSelectedChip(tokens[1]);
            }
            return;
        }

        if ("programmer".equals(cmd)) {
            if (tokens.length < 2) {
                log(getString(R.string.str_log_programmer_selected, selectedProgrammer));
            } else {
                selectedProgrammer = tokens[1];
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(KEY_PROGRAMMER, selectedProgrammer).apply();
                log(getString(R.string.str_log_programmer_selected, selectedProgrammer));
                boolean canRun = isDummyProgrammer() || isLocalProgrammer()
                        || (usbController != null && usbController.isConnected());
                btnProbe.setEnabled(canRun);
                btnVerify.setEnabled(canRun);
                btnRead.setEnabled(canRun);
                btnWrite.setEnabled(canRun);
                btnEraseChip.setEnabled(canRun);
            }
            return;
        }

        if ("probe".equals(cmd)) {
            if (isDummyProgrammer()) {
                executeMainDummyCommand("");
            } else {
                ensureProgrammerThenRun(() -> executeFlashromTaskInDir(workDir, "-p", selectedProgrammer));
            }
            return;
        }
        if ("erase".equals(cmd)) {
            if (isDummyProgrammer()) {
                executeMainDummyCommand("--erase");
            } else {
                ensureProgrammerThenRun(() -> executeFlashromTaskInDir(workDir, "-p", selectedProgrammer, "--erase"));
            }
            return;
        }
        if ("read".equals(cmd) || "write".equals(cmd) || "verify".equals(cmd)) {
            if (tokens.length < 2) {
                log(getString(R.string.str_terminal_usage_file, cmd));
                return;
            }
            String file = tokens[1];
            File resolved = resolveAgainstDir(workDir, file);
            if (resolved == null) {
                log(getString(R.string.str_invalid_filename));
                return;
            }
            if (!"read".equals(cmd) && (!resolved.exists() || !resolved.isFile())) {
                log(getString(R.string.str_log_no_active_file, file));
                return;
            }
            if (isDummyProgrammer()) {
                String op = "read".equals(cmd) ? "-r" : ("write".equals(cmd) ? "-w" : "-v");
                executeDummyTerminalOp(op, resolved.getAbsolutePath(), workDir);
                return;
            }
            String op = "read".equals(cmd) ? "-r" : ("write".equals(cmd) ? "-w" : "-v");
            final String flashromArg = (file.startsWith("~") || file.startsWith("/"))
                    ? resolved.getAbsolutePath() : file;
            ensureProgrammerThenRun(() -> executeFlashromTaskInDir(workDir,
                    "-p", selectedProgrammer, op, flashromArg));
        }
    }

    /**
     * Ejecuta {@code ch341eeprom} desde la terminal sobre el programador
     * CH341A USB conectado. El binario solo existe en arm64-v8a; en
     * armeabi-v7a se informa del soporte pendiente.
     */
    private void handleCh341EepromTerminalCommand(String[] tokens, File workingDir) {
        if (tokens == null || tokens.length == 0) {
            return;
        }
        String[] args = tokens.length > 1
                ? Arrays.copyOfRange(tokens, 1, tokens.length) : new String[0];
        File ch341eepromBin = AssetHelper.resolveCh341EepromBinary(this);
        if (ch341eepromBin == null) {
            log(getString(R.string.str_err_ch341eeprom_unavailable));
            return;
        }
        if (args.length == 0) {
            log(getString(R.string.str_log_ch341eeprom_usage));
            return;
        }
        boolean needsUsb = false;
        for (String arg : args) {
            if ("-r".equals(arg) || "--read".equals(arg)
                    || "-w".equals(arg) || "--write".equals(arg)
                    || "-V".equals(arg) || "--verify".equals(arg)
                    || "-e".equals(arg) || "--erase".equals(arg)) {
                needsUsb = true;
                break;
            }
        }
        if (needsUsb && !usbController.isConnected()) {
            log(getString(R.string.str_err_ch341eeprom_no_usb));
            return;
        }
        if (flashromExecutor.isRunning()) {
            log(getString(R.string.str_err_ch341eeprom_running));
            return;
        }
        String[] expandedArgs = expandFlashromPaths(args);
        File operationDir = (workingDir != null && workingDir.isDirectory())
                ? workingDir : getFilesDir();
        operationWorkingDir = operationDir;
        flashromNotificationText = describeCh341EepromOperation(expandedArgs);
        log("$ ch341eeprom " + android.text.TextUtils.join(" ", expandedArgs));
        FlashromOperationService.start(this, flashromNotificationText);
        flashromExecutor.executeCh341Eeprom(ch341eepromBin, expandedArgs,
                usbController.getCurrentFd(), operationDir);
    }

    private String describeCh341EepromOperation(String[] args) {
        if (args != null) {
            for (String arg : args) {
                if ("-r".equals(arg) || "--read".equals(arg)) {
                    return getString(R.string.flashrom_notification_reading);
                }
                if ("-w".equals(arg) || "--write".equals(arg)) {
                    return getString(R.string.flashrom_notification_writing);
                }
                if ("-V".equals(arg) || "--verify".equals(arg)) {
                    return getString(R.string.flashrom_notification_verifying);
                }
                if ("-e".equals(arg) || "--erase".equals(arg)) {
                    return getString(R.string.flashrom_notification_erasing);
                }
            }
        }
        return getString(R.string.flashrom_notification_running);
    }

    private void executeDummyTerminalOp(String opFlag, String fileArg, File workDir) {
        String chipName = DUMMY_CHIPS[selectedDummyChipIndex][1];
        int size = Integer.parseInt(DUMMY_CHIPS[selectedDummyChipIndex][2]);
        String chipFlag = DUMMY_CHIPS[selectedDummyChipIndex].length > 3 ? DUMMY_CHIPS[selectedDummyChipIndex][3] : null;
        ensureDummyTestFile(size);
        String action = opFlag;
        if (fileArg != null && !fileArg.isEmpty()) {
            action = action + " " + fileArg;
        }
        String cmd = buildDummyCmd(chipName, size, chipFlag, action);
        executeCustomFlashromCommand(cmd);
    }

    // ── Espacio de trabajo / ROM activa ──────────────────────────────────

    private File resolveWorkspaceFile(String name) {
        return resolveAgainstDir(getFilesDir(), name);
    }

    private File resolveAgainstDir(File baseDir, String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        String p = path.trim();
        File filesDir = getFilesDir();
        File f;
        if (p.equals("~")) {
            f = new File(filesDir.getAbsolutePath());
        } else if (p.startsWith("~/")) {
            f = new File(filesDir, p.substring(2));
        } else if (p.equals("/")) {
            f = new File(filesDir.getAbsolutePath());
        } else if (p.equals(filesDir.getAbsolutePath())
                || p.startsWith(filesDir.getAbsolutePath() + File.separator)) {
            f = new File(p);
        } else if (p.startsWith("/")) {
            f = new File(filesDir, p.substring(1));
        } else {
            f = new File(baseDir != null ? baseDir : filesDir, p);
        }
        try {
            String root = filesDir.getCanonicalPath();
            String target = f.getCanonicalPath();
            if (!target.equals(root) && !target.startsWith(root + File.separator)) {
                return null;
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    private String toWorkspaceRelative(File file) {
        if (file == null) return null;
        try {
            String root = getFilesDir().getCanonicalPath();
            String target = file.getCanonicalPath();
            if (target.equals(root)) {
                return "";
            }
            if (target.startsWith(root + File.separator)) {
                return target.substring(root.length() + 1).replace(File.separatorChar, '/');
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private File requireActiveWorkspaceFile() {
        File f = resolveWorkspaceFile(lastReadFile);
        if (f == null || !f.exists() || !f.isFile()) {
            log(getString(R.string.str_log_no_active_file, lastReadFile));
            return null;
        }
        return f;
    }

    private void updateActiveFileUI() {
        if (tvActiveFile == null) {
            return;
        }
        String displayName = (lastReadFile == null || lastReadFile.trim().isEmpty()) ? "bios.bin" : lastReadFile;
        File active = resolveWorkspaceFile(displayName);
        if (active != null && active.exists() && active.isFile()) {
            tvActiveFile.setText(getString(R.string.str_active_file_format, displayName,
                    TerminalExecutor.formatFileSize(active.length())));
            tvActiveFile.setTextColor(getColor(R.color.success));
        } else {
            tvActiveFile.setText(getString(R.string.str_active_file_format,
                    displayName, getString(R.string.str_rom_missing)));
            tvActiveFile.setTextColor(getColor(R.color.error));
        }
    }

    private void setActiveFile(String name, boolean announce) {
        String normalized = "bios.bin";
        if (name != null && !name.trim().isEmpty()) {
            String n = name.trim();
            if (n.startsWith("~/")) {
                n = n.substring(2);
            }
            File f = resolveAgainstDir(getFilesDir(), n);
            String rel = f != null ? toWorkspaceRelative(f) : null;
            if (rel != null && !rel.isEmpty()) {
                normalized = rel;
            } else if (!n.startsWith("/") && !n.contains("..")) {
                normalized = n;
            }
        }
        lastReadFile = normalized;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_LAST_READ_FILE, normalized)
                .apply();
        updateActiveFileUI();
        if (announce) {
            log(getString(R.string.str_rom_selected, normalized));
        }
    }

    private boolean isWorkspaceSystemEntry(File root, File f) {
        String name = f.getName();
        if (name.startsWith(".")) {
            return true;
        }
        return WorkspaceFiles.isSystemEntry(root, f);
    }

    private void showMultiFileWizard() {
        String[] ops = new String[] {
                getString(R.string.multi_op_read),
                getString(R.string.multi_op_write),
                getString(R.string.multi_op_verify),
                getString(R.string.multi_op_extract)
        };
        new MaterialAlertDialogBuilder(this)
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
        File root = getFilesDir();
        Arrays.sort(files, (a, b) -> {
            if (a.isDirectory() && !b.isDirectory()) return -1;
            if (!a.isDirectory() && b.isDirectory()) return 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File f : files) {
            if (f.getName().startsWith(".")) continue;
            if (isWorkspaceSystemEntry(root, f)) continue;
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
        collectLayoutFiles(getFilesDir(), layouts);
        Collections.sort(layouts, (a, b) -> {
            String ra = toWorkspaceRelative(a);
            String rb = toWorkspaceRelative(b);
            return (ra != null ? ra : a.getName()).compareToIgnoreCase(rb != null ? rb : b.getName());
        });
        List<String> labels = new ArrayList<>();
        for (File f : layouts) {
            String rel = toWorkspaceRelative(f);
            labels.add((rel != null ? rel : f.getName()) + "  ("
                    + TerminalExecutor.formatFileSize(f.length()) + ")");
        }
        labels.add(getString(R.string.multi_layout_manual));
        String[] items = labels.toArray(new String[0]);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.multi_select_layout_title)
                .setItems(items, (dialog, which) -> {
                    if (which == layouts.size()) {
                        showMultiLayoutManualPrompt(operation);
                    } else {
                        File layout = layouts.get(which);
                        String rel = toWorkspaceRelative(layout);
                        if (rel != null && !rel.isEmpty()) {
                            openMultiRegionDialog(operation, layout, rel);
                        }
                    }
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void showMultiLayoutManualPrompt(int operation) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, pad / 2);

        final EditText input = new EditText(this);
        input.setHint(R.string.multi_layout_manual_hint);
        input.setText(R.string.str_default_layout_file);
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_secondary));
        input.setTextSize(14);
        input.setTypeface(Typeface.MONOSPACE);
        input.setBackgroundResource(R.drawable.bg_input_field);
        int padInner = (int) (12 * getResources().getDisplayMetrics().density);
        input.setPadding(padInner, padInner, padInner, padInner);
        layout.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.multi_layout_manual_title)
                .setView(layout)
                .setPositiveButton(R.string.str_ok, (dialog, which) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.startsWith("~/")) name = name.substring(2);
                    if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                        Toast.makeText(this, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File file = resolveAgainstDir(getFilesDir(), name);
                    if (file == null || !file.exists() || !file.isFile()) {
                        String msg = getString(R.string.multi_layout_invalid, name);
                        log(msg);
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        return;
                    }
                    String rel = toWorkspaceRelative(file);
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
            String msg = getString(R.string.multi_layout_invalid, e.getMessage());
            log(msg);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            return;
        }

        if (operation == MULTI_OP_EXTRACT) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < regions.size(); i++) {
                if (i > 0) names.append(", ");
                names.append(regions.get(i).name);
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.multi_extract_confirm)
                    .setMessage(getString(R.string.multi_extract_message,
                            regions.size(), names.toString()))
                    .setPositiveButton(R.string.multi_btn_run,
                            (d, w) -> runMultiRegionOperation(operation, layoutRelative, null))
                    .setNegativeButton(R.string.str_cancelar, null)
                    .show();
            return;
        }

        ScrollView scroll = new ScrollView(this);
        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        rootLayout.setPadding(pad, pad / 2, pad, pad / 2);
        rootLayout.setBackgroundColor(getColor(R.color.surface_dark));

        TextView tvHelp = new TextView(this);
        tvHelp.setText(R.string.multi_regions_help);
        tvHelp.setTextColor(getColor(R.color.text_secondary));
        tvHelp.setTextSize(12);
        tvHelp.setLineSpacing(0, 1.15f);
        tvHelp.setPadding(0, 0, 0, (int) (10 * getResources().getDisplayMetrics().density));
        rootLayout.addView(tvHelp);

        final List<android.widget.CheckBox> checks = new ArrayList<>();
        final List<EditText> edits = new ArrayList<>();
        int rowPad = (int) (4 * getResources().getDisplayMetrics().density);
        for (FlashromLayout.Region region : regions) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, rowPad, 0, rowPad);

            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setText(region.name);
            cb.setTextColor(getColor(R.color.text_primary));
            cb.setTextSize(12);
            cb.setTypeface(Typeface.MONOSPACE);
            cb.setSingleLine(true);
            cb.setButtonTintList(getColorStateList(R.color.btn_tint_blue));

            EditText et = new EditText(this);
            et.setHint(R.string.multi_region_file_hint);
            et.setTextSize(12);
            et.setTypeface(Typeface.MONOSPACE);
            et.setSingleLine(true);
            et.setTextColor(getColor(R.color.secondary));
            et.setHintTextColor(getColor(R.color.text_secondary));
            et.setBackgroundResource(R.drawable.bg_input_field);
            int inner = (int) (8 * getResources().getDisplayMetrics().density);
            et.setPadding(inner, inner, inner, inner);

            String defaultFile = region.name + ".bin";
            if (operation == MULTI_OP_READ) {
                cb.setChecked(true);
                et.setText(defaultFile);
            } else {
                File existing = resolveWorkspaceFile(defaultFile);
                cb.setChecked(existing != null && existing.isFile());
                et.setText(defaultFile);
            }

            row.addView(cb);
            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            etLp.setMargins((int) (8 * getResources().getDisplayMetrics().density), 0, 0, 0);
            row.addView(et, etLp);
            rootLayout.addView(row);
            checks.add(cb);
            edits.add(et);
        }
        scroll.addView(rootLayout);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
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
                        Toast.makeText(this, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File file = resolveAgainstDir(getFilesDir(), name);
                    if (file == null || file.equals(getFilesDir()) || file.isDirectory()
                            || WorkspaceFiles.isSystemPath(getFilesDir(), file)) {
                        Toast.makeText(this, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (operation == MULTI_OP_READ) {
                        File parent = file.getParentFile();
                        if (parent != null && !parent.exists() && !parent.mkdirs()) {
                            Toast.makeText(this, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                            return;
                        }
                    } else if (!file.exists() || !file.isFile()) {
                        String msg = getString(R.string.multi_file_missing, regionName, name);
                        log(msg);
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        return;
                    }
                    String rel = toWorkspaceRelative(file);
                    if (rel == null || rel.isEmpty()) {
                        Toast.makeText(this, R.string.str_invalid_filename, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    regionFiles.put(regionName, rel);
                }
                if (regionFiles.isEmpty()) {
                    Toast.makeText(this, R.string.multi_no_regions_selected, Toast.LENGTH_SHORT).show();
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
        ensureProgrammerThenRun(() -> executeFlashromTaskInDir(
                getFilesDir(), args.toArray(new String[0])));
    }

    private void showWorkspaceFilesDialog(File dir) {
        File filesDir = getFilesDir();
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            dir = filesDir;
        }
        boolean atWorkspaceRoot = dir.equals(filesDir);
        try {
            if (dir.getCanonicalPath().equals(filesDir.getCanonicalPath())) {
                atWorkspaceRoot = true;
            } else if (!dir.getCanonicalPath().startsWith(filesDir.getCanonicalPath() + File.separator)) {
                dir = filesDir;
                atWorkspaceRoot = true;
            }
        } catch (Exception e) {
            dir = filesDir;
            atWorkspaceRoot = true;
        }
        File[] raw = dir.listFiles();
        List<File> entries = new ArrayList<>();
        if (!atWorkspaceRoot && dir.getParentFile() != null) {
            entries.add(dir.getParentFile()); // ".." al inicio
        }
        int parentCount = entries.size();
        if (raw != null) {
            Arrays.sort(raw, (a, b) -> {
                if (a.isDirectory() && !b.isDirectory()) return -1;
                if (!a.isDirectory() && b.isDirectory()) return 1;
                return a.getName().compareToIgnoreCase(b.getName());
            });
            for (File f : raw) {
                if (isWorkspaceSystemEntry(filesDir, f)) continue;
                entries.add(f);
            }
        }
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            File f = entries.get(i);
            if (i < parentCount) {
                labels[i] = "..";
            } else if (f.isDirectory()) {
                labels[i] = "[DIR] " + f.getName();
            } else {
                labels[i] = f.getName() + "  (" + TerminalExecutor.formatFileSize(f.length()) + ")";
            }
        }
        if (labels.length == 0) {
            labels = new String[] { "(empty)" };
        }
        final File[] finalEntries = entries.toArray(new File[0]);
        String displayDir = terminalExecutor != null ? terminalExecutor.getDisplayPath(dir) : dir.getName();
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.str_workspace_files_title) + "  " + displayDir)
                .setItems(labels, (dialog, which) -> {
                    if (which >= finalEntries.length) return;
                    File selected = finalEntries[which];
                    if (selected.isDirectory()) {
                        showWorkspaceFilesDialog(selected);
                    } else {
                        String rel = toWorkspaceRelative(selected);
                        if (rel != null) {
                            setActiveFile(rel, true);
                        }
                    }
                })
                .setPositiveButton(R.string.str_btn_read_to_file, (d, w) -> showReadToFileDialog())
                .setNeutralButton(R.string.str_import_files, (d, w) -> btnImport.performClick())
                .setNegativeButton(R.string.str_close, null)
                .show();
    }

    private void showReadToFileDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, pad / 2);

        TextView tvMsg = new TextView(this);
        tvMsg.setText(R.string.str_read_to_file_hint);
        tvMsg.setTextColor(getColor(R.color.text_secondary));
        tvMsg.setTextSize(13);
        tvMsg.setLineSpacing(0, 1.15f);
        tvMsg.setPadding(0, 0, 0, (int) (8 * getResources().getDisplayMetrics().density));
        layout.addView(tvMsg);

        final EditText input = new EditText(this);
        input.setHint(R.string.str_read_to_file_hint);
        String defaultName = "dump_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new java.util.Date()) + ".bin";
        input.setText(defaultName);
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_secondary));
        input.setTextSize(14);
        input.setTypeface(Typeface.MONOSPACE);
        input.setBackgroundResource(R.drawable.bg_input_field);
        int padInner = (int) (12 * getResources().getDisplayMetrics().density);
        input.setPadding(padInner, padInner, padInner, padInner);
        layout.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.str_read_to_file_title)
                .setView(layout)
                .setPositiveButton(R.string.str_ok, (dialog, which) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.startsWith("~/")) {
                        name = name.substring(2);
                    }
                    if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                        log(getString(R.string.str_invalid_filename));
                        return;
                    }
                    File target = resolveAgainstDir(getFilesDir(), name);
                    if (target == null || target.equals(getFilesDir()) || target.isDirectory()
                            || WorkspaceFiles.isSystemPath(getFilesDir(), target)) {
                        log(getString(R.string.str_invalid_filename));
                        return;
                    }
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        log(getString(R.string.str_invalid_filename));
                        return;
                    }
                    final String outputName = name;
                    log(getString(R.string.str_log_read_to_file, outputName));
                    ensureProgrammerThenRun(() -> {
                        if (isDummyProgrammer()) {
                            executeDummyTerminalOp("-r", target.getAbsolutePath(), getFilesDir());
                        } else {
                            executeFlashromTaskInDir(getFilesDir(), "-p", selectedProgrammer, "-r", outputName);
                        }
                    });
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void logRuntimeInfo() {
        log(getString(R.string.str_log_started));
        log(getString(R.string.str_log_android_info, Build.VERSION.RELEASE, Build.VERSION.SDK_INT));
        log(getString(R.string.str_log_programmer_selected, selectedProgrammer));
        log(getString(R.string.str_log_connect_help));
        log(getString(R.string.terminal_welcome));
    }

    // Función de soporte para limpiar directorios defectuosos guardados por el
    // sistema
    private void deleteRecursively(File fileOrDirectory) {
        if (fileOrDirectory.isDirectory()) {
            File[] children = fileOrDirectory.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        fileOrDirectory.delete();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        this.optionsMenu = menu;
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    private void actualizarProTimerText() {
        if (optionsMenu != null && proPassManager != null) {
            MenuItem proItem = optionsMenu.findItem(R.id.action_pro_status);
            if (proItem != null) {
                if (billingManager != null && billingManager.isProPurchased()) {
                    proItem.setTitle(R.string.menu_pro_permanent);
                } else if (proPassManager.hasActiveProPass()) {
                    proItem.setTitle(getString(R.string.menu_pro_timer, proPassManager.getTiempoRestanteFormateado()));
                } else {
                    proItem.setTitle(R.string.menu_pro_mode);
                }
            }
        }
    }

    private void gestionarProTimer() {
        proTimerHandler.removeCallbacks(proTimerRunnable);
        if (proPassManager != null && proPassManager.hasActiveProPass() && !isFinishing() && !isDestroyed()) {
            actualizarProTimerText();
            programarSiguienteActualizacionPro();
        }
    }

    private void programarSiguienteActualizacionPro() {
        long restante = proPassManager.getTiempoRestanteMs();
        if (restante <= 0L) {
            return;
        }
        long delay = restante % 60_000L;
        if (delay <= 0L) {
            delay = Math.min(60_000L, restante);
        }
        proTimerHandler.postDelayed(proTimerRunnable, Math.max(1_000L, delay));
    }

    private void actualizarEstadoProUI() {
        runOnUiThread(() -> {
            boolean isPro = proPassManager != null && proPassManager.isProActive(billingManager);
            if (isPro) {
                if (mostrarPublicidad != null) {
                    mostrarPublicidad.ocultarBanner();
                }
                destroyNativeAd();
            } else {
                if (mostrarPublicidad != null && !mostrarPublicidad.isAdDisabled()) {
                    mostrarPublicidad.mostrarBanner();
                    loadNativeAd();
                }
            }
            invalidateOptionsMenu();
            gestionarProTimer();
        });
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem proItem = menu.findItem(R.id.action_pro_status);
        if (proItem != null) {
            if (billingManager != null && billingManager.isProPurchased()) {
                proItem.setTitle(R.string.menu_pro_permanent);
            } else if (proPassManager != null && proPassManager.hasActiveProPass()) {
                proItem.setTitle(getString(R.string.menu_pro_timer, proPassManager.getTiempoRestanteFormateado()));
            } else {
                proItem.setTitle(R.string.menu_pro_mode);
            }
        }

        MenuItem privacyItem = menu.findItem(R.id.action_privacy_options);
        if (privacyItem != null) {
            privacyItem.setVisible(ConsentManager.isPrivacyOptionsRequired());
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        if (id == R.id.action_pro_status) {
            ProAccessDialog.show(this, mostrarPublicidad, billingManager, proPassManager, this::actualizarEstadoProUI);
            return true;
        } else if (id == R.id.action_workspace_files) {
            showWorkspaceFilesDialog(getFilesDir());
            return true;
        } else if (id == R.id.action_multi_file) {
            showMultiFileWizard();
            return true;
        } else if (id == R.id.action_emergency_rollback) {
            handleProFeature(getString(R.string.menu_emergency_rollback), this::showEmergencyRollbackDialog);
            return true;
        } else if (id == R.id.action_unlock_status_registers) {
            handleProFeature(getString(R.string.menu_unlock_status_registers), this::showUnlockStatusRegistersDialog);
            return true;
        } else if (id == R.id.action_quad_enable) {
            handleProFeature(getString(R.string.menu_quad_enable), this::showQuadEnableDialog);
            return true;
        } else if (id == R.id.action_verify_integrity) {
            handleProFeature(getString(R.string.menu_verify_integrity), this::showIntegrityDialog);
            return true;
        } else if (id == R.id.action_hex_viewer) {
            // Precargar mientras el usuario lee el HEX: al volver, el
            // intersticial ya está listo y se muestra sin demora.
            if (mostrarPublicidad != null) {
                mostrarPublicidad.precargarInterstitial();
            }
            hexViewerLauncher.launch(new Intent(this, HexViewerActivity.class));
            return true;
        } else if (id == R.id.action_programmer_settings) {
            startActivity(new Intent(this, ProgrammerSettingsActivity.class));
            return true;
        } else if (id == R.id.action_set_working_dir) {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            try {
                directoryPickerLauncher.launch(intent);
            } catch (android.content.ActivityNotFoundException e) {
                // Fallback: informar al usuario que no hay gestor de archivos SAF disponible
                Toast.makeText(this, getString(R.string.str_no_file_manager), Toast.LENGTH_LONG).show();
            }
            return true;
        } else if (id == R.id.action_dummy_test) {
            showDummyTestDialog();
            return true;
        } else if (id == R.id.action_hex_diff) {
            startActivity(new Intent(this, HexDiffActivity.class));
            return true;
        } else if (id == R.id.action_sha256) {
            handleProFeature(getString(R.string.str_sha256_menu),
                    () -> startActivity(new Intent(this, Sha256Activity.class)));
            return true;
        } else if (id == R.id.action_pinouts) {
            showPinoutsDialog();
            return true;
        } else if (id == R.id.action_about) {
            showAboutDialog();
            return true;
        } else if (id == R.id.action_policy) {
            startActivity(new Intent(this, PolicyActivity.class));
            return true;
        } else if (id == R.id.action_privacy_options) {
            ConsentManager.showPrivacyOptionsForm(
                    this,
                    error -> {
                        if (error != null) {
                            Toast.makeText(
                                            this,
                                            getString(R.string.privacy_options_error),
                                            Toast.LENGTH_SHORT)
                                    .show();
                        }
                        if (mostrarPublicidad != null) {
                            mostrarPublicidad.onConsentChanged();
                        }
                        if (mostrarPublicidad != null && !mostrarPublicidad.isAdDisabled()
                                && ConsentManager.canRequestAds()) {
                            loadNativeAd();
                        } else {
                            destroyNativeAd();
                        }
                        invalidateOptionsMenu();
                    });
            return true;
        } else if (id == R.id.action_export_serprog) {
            exportSerprogFirmware();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void handleProFeature(String featureName, Runnable onGranted) {
        if (proPassManager != null && proPassManager.isProActive(billingManager)) {
            onGranted.run();
        } else {
            ProAccessDialog.show(this, mostrarPublicidad, billingManager, proPassManager, () -> {
                actualizarEstadoProUI();
                onGranted.run();
            });
        }
    }

    private void showEmergencyRollbackDialog() {
        SafetyVaultManager vault = SafetyVaultManager.getInstance(this);
        SafetyVaultManager.VaultBackup latest = vault.getLatestBackup();
        if (latest == null || !latest.getFile().exists()) {
            Toast.makeText(this, R.string.str_vault_no_backups, Toast.LENGTH_LONG).show();
            return;
        }

        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(R.string.str_dialog_emergency_rollback_title);
        builder.setMessage(getString(R.string.str_dialog_emergency_rollback_msg,
                latest.getFile().getName(),
                latest.getFormattedDate(),
                SafetyVaultManager.formatFileSize(latest.getSizeBytes()),
                latest.getChipName(),
                latest.getSha256() != null && latest.getSha256().length() >= 16 ? latest.getSha256().substring(0, 16) + "..." : "N/A"));

        builder.setPositiveButton(R.string.str_btn_restore_and_flash, (dialog, which) -> {
            File target = new File(getFilesDir(), "bios.bin");
            if (vault.restoreBackup(latest, target)) {
                log(getString(R.string.str_log_rollback_restored, latest.getFile().getName()));
                btnWrite.performClick();
            } else {
                log(getString(R.string.str_log_rollback_error));
            }
        });

        builder.setNeutralButton(R.string.str_btn_save_only, (dialog, which) -> {
            File target = new File(getFilesDir(), "bios.bin");
            if (vault.restoreBackup(latest, target)) {
                log(getString(R.string.str_log_rollback_restored, latest.getFile().getName()));
                Toast.makeText(this, R.string.str_toast_rollback_restored, Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNegativeButton(R.string.str_cancelar, null);
        builder.show();
    }

    private void showUnlockStatusRegistersDialog() {
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(R.string.str_dialog_unlock_sr_title);
        builder.setMessage(R.string.str_dialog_unlock_sr_msg);

        builder.setPositiveButton(R.string.str_btn_unlock_chip, (dialog, which) -> {
            ensureProgrammerThenRun(() -> {
                log(getString(R.string.str_log_unlocking_sr));
                if (isDummyProgrammer()) {
                    executeFlashromTask("-p", "dummy:emulate=W25Q128FV", "--wp-disable");
                } else {
                    executeFlashromTask("-p", selectedProgrammer, "--wp-disable");
                }
            });
        });
        builder.setNegativeButton(R.string.str_cancelar, null);
        builder.show();
    }

    private void showQuadEnableDialog() {
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(R.string.str_dialog_quad_enable_title);
        builder.setMessage(R.string.str_dialog_quad_enable_msg);

        builder.setPositiveButton(R.string.str_btn_enable_qe, (dialog, which) -> {
            ensureProgrammerThenRun(() -> {
                log(getString(R.string.str_log_configuring_spi_sr));
                if (isDummyProgrammer()) {
                    executeFlashromTask("-p", "dummy:emulate=W25Q128FV", "--wp-disable");
                } else {
                    executeFlashromTask("-p", selectedProgrammer, "--wp-disable");
                }
            });
        });

        builder.setNeutralButton(R.string.str_btn_check_wp_status, (dialog, which) -> {
            ensureProgrammerThenRun(() -> {
                log(getString(R.string.str_log_querying_wp_status));
                if (isDummyProgrammer()) {
                    executeFlashromTask("-p", "dummy:emulate=W25Q128FV", "--wp-status");
                } else {
                    executeFlashromTask("-p", selectedProgrammer, "--wp-status");
                }
            });
        });

        builder.setNegativeButton(R.string.str_cancelar, null);
        builder.show();
    }



    private void showIntegrityDialog() {
        File binFile = new File(getFilesDir(), "bios.bin");
        if (!binFile.exists() || binFile.length() == 0) {
            Toast.makeText(this, R.string.str_integrity_no_data, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            final IntegrityManager.HashResult hashes = IntegrityManager.computeHashes(binFile);
            final String clipText = IntegrityManager.getClipboardText(this);
            final IntegrityManager.ClipboardMatchResult matchResult = IntegrityManager.checkClipboardMatch(clipText, hashes);

            AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this);
            builder.setTitle(R.string.str_dialog_integrity_title);

            ScrollView sv = new ScrollView(this);
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(36, 20, 36, 16);
            layout.setBackgroundColor(getColor(R.color.surface_dark));

            // Insignia de coincidencia con portapapeles
            TextView tvBadge = new TextView(this);
            tvBadge.setTextSize(14);
            tvBadge.setTypeface(null, Typeface.BOLD);
            tvBadge.setPadding(16, 12, 16, 12);
            if (matchResult.isMatched()) {
                tvBadge.setBackgroundColor(getColor(R.color.success_bg));
                tvBadge.setTextColor(getColor(R.color.success));
                tvBadge.setText(getString(R.string.str_integrity_match_success, matchResult.getMatchedAlgorithm()));
            } else if (matchResult.hasClipboardHash()) {
                tvBadge.setBackgroundColor(getColor(R.color.error_bg));
                tvBadge.setTextColor(getColor(R.color.error));
                tvBadge.setText(R.string.str_integrity_mismatch_warning);
            } else {
                tvBadge.setBackgroundColor(getColor(R.color.neutral_bg));
                tvBadge.setTextColor(getColor(R.color.text_secondary));
                tvBadge.setText(R.string.str_integrity_no_clipboard_hash);
            }
            layout.addView(tvBadge);

            TextView tvHashes = new TextView(this);
            tvHashes.setTextSize(12);
            tvHashes.setTypeface(Typeface.MONOSPACE);
            tvHashes.setTextColor(getColor(R.color.text_primary));
            tvHashes.setPadding(0, 16, 0, 16);
            tvHashes.setTextIsSelectable(true);
            tvHashes.setText(hashes.formatSummary());
            layout.addView(tvHashes);

            sv.addView(layout);
            builder.setView(sv);

            builder.setPositiveButton(R.string.str_btn_copy_md5, (d, w) -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("MD5 Hash", hashes.getMd5()));
                    Toast.makeText(this, R.string.str_toast_md5_copied, Toast.LENGTH_SHORT).show();
                }
            });

            builder.setNeutralButton(R.string.str_btn_copy_sha256, (d, w) -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("SHA256 Hash", hashes.getSha256()));
                    Toast.makeText(this, R.string.str_toast_sha256_copied, Toast.LENGTH_SHORT).show();
                }
            });

            builder.setNegativeButton(R.string.str_close, null);
            builder.show();
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.str_err_compute_hash, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void exportSerprogFirmware() {
        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (downloadsDir != null) {
            boolean successIno = exportAssetToDir("serprog_arduino.ino", downloadsDir);
            boolean successHex = exportAssetToDir("serprog_arduino.hex", downloadsDir);
            
            if (successIno && successHex) {
                log(getString(R.string.str_export_success_log));
                android.widget.Toast.makeText(this, R.string.str_export_success_toast, android.widget.Toast.LENGTH_LONG).show();
            } else {
                log(getString(R.string.str_export_error_log));
            }
        }
    }

    private boolean exportAssetToDir(String assetName, File targetDir) {
        try {
            File outFile = new File(targetDir, assetName);
            try (InputStream in = getAssets().open(assetName);
                 OutputStream out = new FileOutputStream(outFile)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            }
            return true;
        } catch (Exception e) {
            log(getString(R.string.str_error_copying_asset, assetName, e.getMessage()));
            return false;
        }
    }

    private void mostrarDialogoAgradecimiento() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setIcon(R.mipmap.ic_launcher)
                .setTitle(R.string.donate_thank_you_title)
                .setMessage(R.string.donate_thank_you_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void showAboutDialog() {
        View aboutView = getLayoutInflater().inflate(R.layout.dialog_about, null);
        TextView tvVersion = aboutView.findViewById(R.id.tvAboutVersion);
        tvVersion.setText(getString(R.string.str_about_version,
                com.diamon.curso.BuildConfig.VERSION_NAME,
                com.diamon.curso.BuildConfig.VERSION_CODE));

        TextView aboutText = aboutView.findViewById(R.id.tvAboutContent);
        aboutText.setMovementMethod(LinkMovementMethod.getInstance());
        String aboutHtml = getString(R.string.str_about_html);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            aboutText.setText(Html.fromHtml(aboutHtml, Html.FROM_HTML_MODE_COMPACT));
        } else {
            @SuppressWarnings("deprecation")
            CharSequence text = Html.fromHtml(aboutHtml);
            aboutText.setText(text);
        }

        new MaterialAlertDialogBuilder(this)
                .setView(aboutView)
                .setPositiveButton(R.string.str_close, null)
                .show();
    }

    private void showPinoutsDialog() {
        String[] pinoutOptions = {
                getString(R.string.str_pinout_ch341a),
                getString(R.string.str_pinout_soic8),
                getString(R.string.str_pinout_arduino),
                getString(R.string.str_pinout_buspirate),
                getString(R.string.str_pinout_spidriver),
                getString(R.string.str_pinout_spi_bus),
                getString(R.string.str_pinout_lpc_bus)
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.str_pinouts_de_hard)
                .setItems(pinoutOptions, (dialog, which) -> {
                    android.widget.ImageView iv = new android.widget.ImageView(this);
                    iv.setBackgroundColor(getColor(R.color.surface_dark));
                    int pad = (int) (8 * getResources().getDisplayMetrics().density);
                    iv.setPadding(pad, pad, pad, pad);
                    String title = pinoutOptions[which];
                    switch (which) {
                        case 0:
                            PinoutView.dibujarCH341A(this, iv);
                            break;
                        case 1:
                            PinoutView.dibujarSOIC8(this, iv);
                            break;
                        case 2:
                            PinoutView.dibujarArduinoSerprog(this, iv);
                            break;
                        case 3:
                            PinoutView.dibujarBusPirate(this, iv);
                            break;
                        case 4:
                            PinoutView.dibujarSPIDriver(this, iv);
                            break;
                        case 5:
                            PinoutView.dibujarSPI(this, iv);
                            break;
                        default:
                            PinoutView.dibujarLPC(this, iv);
                            break;
                    }
                    ScrollView scroll = new ScrollView(this);
                    scroll.addView(iv);
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(title)
                            .setView(scroll)
                            .setPositiveButton(R.string.str_close, null)
                            .show();
                })
                .setNegativeButton(R.string.str_close, null)
                .show();
    }

    private void executeMainDummyCommand(String action) {
        String chipName = DUMMY_CHIPS[selectedDummyChipIndex][1];
        int chipSize = Integer.parseInt(DUMMY_CHIPS[selectedDummyChipIndex][2]);
        String chipFlag = DUMMY_CHIPS[selectedDummyChipIndex].length > 3 ? DUMMY_CHIPS[selectedDummyChipIndex][3] : null;

        File userBios = new File(getFilesDir(), "bios.bin");
        
        // Si la acción requiere un archivo (read, write, verify) pero no hay bios.bin
        if (("-r".equals(action) || "-w".equals(action) || "-v".equals(action)) && (!userBios.exists() || userBios.length() == 0)) {
            log(getString(R.string.str_log_err_no_bios_loaded));
            return;
        }

        if ("-w".equals(action)) {
            action = "-w bios.bin";
        }

        if (userBios.exists() && userBios.length() > 0) {
            long actualSize = userBios.length();
            if (actualSize != chipSize) {
                log(getString(R.string.str_log_warn_dummy_size_mismatch, actualSize, chipSize));
                String cmd = "flashrom -p dummy:emulate=VARIABLE_SIZE,size=" + actualSize + ",image=bios.bin " + action;
                if ("-r".equals(action) || "-v".equals(action)) {
                    cmd += " bios.bin";
                }
                executeCustomFlashromCommand(cmd.trim());
                return;
            }
            
            String cmd = buildDummyCmd(chipName, chipSize, chipFlag, action);
            if ("-r".equals(action) || "-v".equals(action)) {
                cmd += " bios.bin";
            }
            // Cambiar image=bios_test.bin a image=bios.bin
            cmd = cmd.replace("image=bios_test.bin", "image=bios.bin");
            executeCustomFlashromCommand(cmd);
        } else {
            // Para probe o erase sin archivo cargado
            log(getString(R.string.str_log_generating_test_file));
            ensureDummyTestFile(chipSize);
            executeCustomFlashromCommand(buildDummyCmd(chipName, chipSize, chipFlag, action));
        }
    }

    private void showDummyTestDialog() {
        String[] testOptions = {
                getString(R.string.str_dummy_opt_read),
                getString(R.string.str_dummy_opt_write),
                getString(R.string.str_dummy_opt_erase),
                getString(R.string.str_dummy_opt_probe),
                getString(R.string.str_dummy_opt_select),
                getString(R.string.str_dummy_opt_info)
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.str_dummy_test_mode)
                .setItems(testOptions, (dialog, which) -> {
                    String chipName = DUMMY_CHIPS[selectedDummyChipIndex][1];
                    int size = Integer.parseInt(DUMMY_CHIPS[selectedDummyChipIndex][2]);
                    String chipFlag = DUMMY_CHIPS[selectedDummyChipIndex].length > 3 ? DUMMY_CHIPS[selectedDummyChipIndex][3] : null;
                    
                    switch (which) {
                        case 0: // Leer
                            ensureDummyTestFile(size);
                            executeCustomFlashromCommand(buildDummyCmd(chipName, size, chipFlag, "-r read_test.bin"));
                            break;
                        case 1: // Escribir (+ verificar según casilla)
                            ensureDummyTestFile(size);
                            String writeAction = "-w bios_test.bin";
                            executeCustomFlashromCommand(buildDummyCmd(chipName, size, chipFlag, writeAction));
                            break;
                        case 2: // Borrar chip emulado
                            ensureDummyTestFile(size);
                            executeCustomFlashromCommand(buildDummyCmd(chipName, size, chipFlag, "--erase"));
                            break;
                        case 3: // Probe
                            ensureDummyTestFile(size);
                            executeCustomFlashromCommand(buildDummyCmd(chipName, size, chipFlag, ""));
                            break;
                        case 4: // Seleccionar chip
                            showDummyChipSelector();
                            break;
                        case 5: // Info
                            showDummyChipInfo();
                            break;
                    }
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private String buildDummyCmd(String chipName, int size, String chipFlag, String action) {
        String cmd;
        if ("VARIABLE_SIZE".equals(chipName)) {
            cmd = "flashrom -p dummy:emulate=VARIABLE_SIZE,size=" + size + ",image=bios_test.bin " + action;
        } else if (chipFlag != null) {
            cmd = "flashrom -p dummy:emulate=" + chipName + ",image=bios_test.bin -c " + chipFlag + " " + action;
        } else {
            cmd = "flashrom -p dummy:emulate=" + chipName + ",image=bios_test.bin " + action;
        }
        return cmd.trim();
    }

    private void showDummyChipSelector() {
        String[] labels = new String[DUMMY_CHIPS.length];
        for (int i = 0; i < DUMMY_CHIPS.length; i++) {
            labels[i] = DUMMY_CHIPS[i][0];
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.str_dummy_chip_emulate)
                .setItems(labels, (dialog, which) -> {
                    selectedDummyChipIndex = which;
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_DUMMY_CHIP_INDEX, which).apply();
                    
                    String chipName = DUMMY_CHIPS[which][1];
                    int size = Integer.parseInt(DUMMY_CHIPS[which][2]);
                    String chipFlag = DUMMY_CHIPS[which].length > 3 ? DUMMY_CHIPS[which][3] : null;
                    ensureDummyTestFile(size);

                    String cmd = buildDummyCmd(chipName, size, chipFlag, "-r read_test.bin");
                    log(getString(R.string.str_dummy_chip_selected, DUMMY_CHIPS[which][0]
                            + (chipFlag != null ? " -c " + chipFlag : "")));
                    executeCustomFlashromCommand(cmd);
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    private void showDummyChipInfo() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.str_dummy_info_title)
                .setMessage(R.string.str_dummy_info_msg)
                .setPositiveButton(R.string.str_close, null)
                .show();
    }

    private void ensureDummyTestFile(int sizeBytes) {
        File testFile = new File(getFilesDir(), "bios_test.bin");
        if (testFile.exists() && testFile.length() == sizeBytes) {
            return; // Ya existe con el tamaño correcto
        }
        try (FileOutputStream fos = new FileOutputStream(testFile)) {
            byte[] buffer = new byte[8192];
            java.util.Arrays.fill(buffer, (byte) 0xFF);
            int remaining = sizeBytes;
            while (remaining > 0) {
                int toWrite = Math.min(buffer.length, remaining);
                fos.write(buffer, 0, toWrite);
                remaining -= toWrite;
            }
            log(getString(R.string.str_log_test_file_created, (sizeBytes / 1024)));
        } catch (Exception e) {
            log(getString(R.string.str_log_err_creating_test_file, e.getMessage()));
        }
    }

    private void updateChipSelectorUI() {
        if (tvSelectedChip == null) return;
        if (selectedChip == null || selectedChip.trim().isEmpty()) {
            tvSelectedChip.setText(R.string.str_chip_auto);
            tvSelectedChip.setTextColor(getColor(R.color.secondary));
            if (btnClearChip != null) btnClearChip.setVisibility(View.GONE);
        } else {
            tvSelectedChip.setText(selectedChip.trim());
            tvSelectedChip.setTextColor(getColor(R.color.success));
            if (btnClearChip != null) btnClearChip.setVisibility(View.VISIBLE);
        }
    }

    private void setSelectedChip(String chip) {
        if (chip == null) chip = "";
        selectedChip = chip.trim();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_SELECTED_CHIP, selectedChip)
                .apply();
        updateChipSelectorUI();
        if (!selectedChip.isEmpty()) {
            log("[CHIP] " + getString(R.string.str_chip_set_toast, selectedChip));
            Toast.makeText(this, getString(R.string.str_chip_set_toast, selectedChip), Toast.LENGTH_SHORT).show();
        } else {
            log("[CHIP] " + getString(R.string.str_chip_cleared_toast));
            Toast.makeText(this, getString(R.string.str_chip_cleared_toast), Toast.LENGTH_SHORT).show();
        }
    }

    private void clearSelectedChip() {
        setSelectedChip("");
    }

    private void showChipSelectionDialog() {
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(R.string.str_dialog_set_chip_title);

        int density = (int) getResources().getDisplayMetrics().density;
        int pad = 18 * density;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad / 2, pad, pad / 2);

        TextView tvMsg = new TextView(this);
        tvMsg.setText(R.string.str_dialog_set_chip_msg);
        tvMsg.setTextColor(getColor(R.color.text_secondary));
        tvMsg.setTextSize(13);
        tvMsg.setLineSpacing(2f * density, 1f);
        tvMsg.setPadding(0, 0, 0, 10 * density);
        layout.addView(tvMsg);

        final EditText input = new EditText(this);
        input.setHint(R.string.str_chip_model_hint);
        input.setText(selectedChip);
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_secondary));
        input.setTextSize(16);
        input.setTypeface(Typeface.MONOSPACE);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setBackgroundResource(R.drawable.bg_input_field);
        int padInner = 12 * density;
        input.setPadding(padInner, padInner, padInner, padInner);
        layout.addView(input);

        TextView tvDetected = new TextView(this);
        tvDetected.setText(R.string.str_detected_chips_label);
        tvDetected.setTextColor(getColor(R.color.secondary));
        tvDetected.setTextSize(12);
        tvDetected.setTypeface(null, Typeface.BOLD);
        tvDetected.setPadding(0, 14 * density, 0, 6 * density);
        layout.addView(tvDetected);

        // Opción rápida para volver a detección automática
        com.google.android.material.button.MaterialButton autoBtn =
                createChipPillButton(getString(R.string.str_chip_auto), true);
        autoBtn.setOnClickListener(v -> {
            input.setText("");
            input.setSelection(0);
        });
        LinearLayout.LayoutParams autoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        autoLp.bottomMargin = 4 * density;
        layout.addView(autoBtn, autoLp);

        for (String chip : lastDetectedChips) {
            com.google.android.material.button.MaterialButton chipBtn =
                    createChipPillButton(chip, false);
            chipBtn.setOnClickListener(v -> {
                input.setText(chip);
                input.setSelection(input.getText().length());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4 * density;
            layout.addView(chipBtn, lp);
        }

        builder.setView(layout);
        builder.setPositiveButton(R.string.str_chip_dialog_save, (dialog, which) -> {
            String entered = input.getText() == null ? "" : input.getText().toString().trim();
            setSelectedChip(entered);
        });

        if (selectedChip != null && !selectedChip.isEmpty()) {
            builder.setNeutralButton(R.string.str_btn_auto_chip, (dialog, which) -> clearSelectedChip());
        }

        builder.setNegativeButton(R.string.str_cancelar, null);
        builder.show();
    }

    private com.google.android.material.button.MaterialButton createChipPillButton(
            String text, boolean accent) {
        int density = (int) getResources().getDisplayMetrics().density;
        com.google.android.material.button.MaterialButton button =
                new com.google.android.material.button.MaterialButton(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setTextColor(accent ? getColor(R.color.secondary) : getColor(R.color.text_primary));
        button.setTypeface(Typeface.MONOSPACE);
        button.setCornerRadius(15 * density);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                accent ? getColor(R.color.neutral_bg) : getColor(R.color.surface_input)));
        button.setStrokeColor(android.content.res.ColorStateList.valueOf(
                accent ? getColor(R.color.secondary_variant) : getColor(R.color.stroke_subtle)));
        button.setStrokeWidth(density);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setMinHeight(0);
        button.setMinimumHeight(34 * density);
        button.setPadding(16 * density, 0, 16 * density, 0);
        button.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        return button;
    }

    private void showCustomChipInputDialog(String[] pendingArgs) {
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(R.string.str_dialog_set_chip_title);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, pad / 2);

        TextView tvMsg = new TextView(this);
        tvMsg.setText(R.string.str_dialog_set_chip_msg);
        tvMsg.setTextColor(getColor(R.color.text_secondary));
        tvMsg.setTextSize(13);
        tvMsg.setPadding(0, 0, 0, (int) (8 * getResources().getDisplayMetrics().density));
        layout.addView(tvMsg);

        final EditText input = new EditText(this);
        input.setHint(R.string.str_chip_model_hint);
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_secondary));
        input.setTextSize(16);
        input.setTypeface(Typeface.MONOSPACE);
        input.setSingleLine(true);
        input.setBackgroundResource(R.drawable.bg_input_field);
        int padInner = (int) (12 * getResources().getDisplayMetrics().density);
        input.setPadding(padInner, padInner, padInner, padInner);
        layout.addView(input);

        builder.setView(layout);

        builder.setPositiveButton(R.string.str_ok, (dialog, which) -> {
            String entered = input.getText() == null ? "" : input.getText().toString().trim();
            if (!entered.isEmpty()) {
                setSelectedChip(entered);
                retryOperationWithChip(pendingArgs, entered);
            }
        });
        builder.setNegativeButton(R.string.str_cancelar, null);
        builder.show();
    }

    private void retryOperationWithChip(String[] args, String chip) {
        if (args == null || args.length == 0 || chip == null || chip.trim().isEmpty()) {
            return;
        }
        File workDir = operationWorkingDir;
        executeFlashromTaskInDir(workDir != null && workDir.isDirectory() ? workDir : getFilesDir(),
                FlashromExecutor.withChipArgument(args, chip));
    }

    private void releaseWakeLockAndScreenOn() {
        try {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {}
        try {
            if (operationWakeLock != null && operationWakeLock.isHeld()) {
                operationWakeLock.release();
            }
        } catch (Exception e) {
            Log.w(TAG, "Error liberando wake lock: " + e.getMessage());
        }
    }

    @Override
    protected void onDestroy() {
        proTimerHandler.removeCallbacks(proTimerRunnable);
        optionsMenu = null;
        releaseWakeLockAndScreenOn();
        if (mostrarPublicidad != null) {
            mostrarPublicidad.disposeBanner();
        }
        destroyNativeAd();
        if (billingManager != null) {
            billingManager.destroy();
        }
        if (terminalExecutor != null) {
            terminalExecutor.destroy();
        }
        if (flashromExecutor == null || !flashromExecutor.isRunning()) {
            FlashromOperationService.stop(getApplicationContext());
            if (usbController != null) {
                usbController.disconnectDevice();
                usbController.unregisterReceiver();
            }
            executor.shutdownNow(); // Finalizar todos los hilos
        }
        super.onDestroy();
    }

    private void destroyNativeAd() {
        isLoadingNativeAd = false;
        if (currentNativeAd != null) {
            currentNativeAd.destroy();
            currentNativeAd = null;
        }
        if (nativeAdCard != null) {
            nativeAdCard.setVisibility(View.GONE);
        }
    }

    /**
     * Igual que PIC K150: no se piden anuncios si la actividad ya no está
     * visible. Evita peticiones en segundo plano y WebViews de AdMob durante
     * el arranque.
     */
    private boolean isActivityVisible() {
        return !isFinishing()
                && !isDestroyed()
                && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED);
    }

    private void loadNativeAd() {
        if (nativeAdView == null || nativeAdCard == null) return;
        if (!isActivityVisible()) {
            return;
        }
        if (mostrarPublicidad != null && mostrarPublicidad.isAdDisabled()) {
            destroyNativeAd();
            return;
        }
        if (!ConsentManager.canRequestAds()) {
            if (ConsentManager.isResolved()) {
                destroyNativeAd();
            }
            return;
        }
        if (!MostrarPublicidad.isMobileAdsInitialized()) {
            // No pedir el nativo hasta que Google Mobile Ads haya terminado de inicializarse.
            Log.d(TAG, "Nativo: esperando inicialización de MobileAds...");
            MostrarPublicidad.initializeMobileAds(
                    this,
                    () -> {
                        if (!isDestroyed() && !isFinishing()) {
                            loadNativeAd();
                        }
                    });
            return;
        }
        if (isLoadingNativeAd) {
            return;
        }
        if (currentNativeAd != null) {
            nativeAdCard.setVisibility(View.VISIBLE);
            return;
        }

        isLoadingNativeAd = true;

        AdLoader adLoader = new AdLoader.Builder(this, AdMobAdUnits.NATIVE)
                .forNativeAd(nativeAd -> {
                    isLoadingNativeAd = false;
                    if (isDestroyed() || isFinishing()) {
                        nativeAd.destroy();
                        return;
                    }
                    if (mostrarPublicidad != null && mostrarPublicidad.isAdDisabled()) {
                        nativeAd.destroy();
                        destroyNativeAd();
                        return;
                    }
                    if (currentNativeAd != null) {
                        currentNativeAd.destroy();
                    }
                    currentNativeAd = nativeAd;
                    nativeRetryCount = 0;
                    Log.d(TAG, "AdMob Nativo cargado exitosamente.");
                    populateNativeAdView(nativeAd, nativeAdView);
                    if (nativeAdCard.isAttachedToWindow()) {
                        nativeAdCard.setVisibility(View.VISIBLE);
                    } else {
                        nativeAdCard.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                            @Override
                            public void onViewAttachedToWindow(@NonNull View v) {
                                nativeAdCard.removeOnAttachStateChangeListener(this);
                                if (!isDestroyed() && !isFinishing() && currentNativeAd != null) {
                                    nativeAdCard.setVisibility(View.VISIBLE);
                                }
                            }

                            @Override
                            public void onViewDetachedFromWindow(@NonNull View v) {}
                        });
                        nativeAdCard.setVisibility(View.VISIBLE);
                    }
                })
                .withAdListener(new AdListener() {
                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError adError) {
                        isLoadingNativeAd = false;
                        Log.e(TAG, "AdMob Nativo fallo al cargar: Código=" + adError.getCode()
                                + ", Mensaje=" + adError.getMessage());
                        if (currentNativeAd == null) {
                            nativeAdCard.setVisibility(View.GONE);
                        }
                        if (!isDestroyed() && !isFinishing() && currentNativeAd == null
                                && (mostrarPublicidad == null || !mostrarPublicidad.isAdDisabled())
                                && ConsentManager.canRequestAds()
                                && adError.getCode() != AdRequest.ERROR_CODE_NO_FILL
                                && nativeRetryCount < MAX_NATIVE_RETRIES) {
                            nativeRetryCount++;
                            nativeAdCard.postDelayed(() -> {
                                if (!isDestroyed() && !isFinishing() && currentNativeAd == null) {
                                    loadNativeAd();
                                }
                            }, 30_000L);
                        }
                    }
                })
                .withNativeAdOptions(new NativeAdOptions.Builder().build())
                .build();

        adLoader.loadAd(new AdRequest.Builder().build());
    }

    private void populateNativeAdView(NativeAd nativeAd, NativeAdView adView) {
        TextView headlineView = adView.findViewById(R.id.ad_headline);
        TextView bodyView = adView.findViewById(R.id.ad_body);
        Button ctaView = adView.findViewById(R.id.ad_call_to_action);
        ImageView iconView = adView.findViewById(R.id.ad_app_icon);
        TextView advertiserView = adView.findViewById(R.id.ad_advertiser);

        adView.setHeadlineView(headlineView);
        adView.setBodyView(bodyView);
        adView.setCallToActionView(ctaView);
        adView.setIconView(iconView);
        adView.setAdvertiserView(advertiserView);

        if (headlineView != null) {
            headlineView.setText(nativeAd.getHeadline());
        }

        if (bodyView != null) {
            if (nativeAd.getBody() == null) {
                bodyView.setVisibility(View.GONE);
            } else {
                bodyView.setVisibility(View.VISIBLE);
                bodyView.setText(nativeAd.getBody());
            }
        }

        if (ctaView != null) {
            if (nativeAd.getCallToAction() == null) {
                ctaView.setVisibility(View.INVISIBLE);
            } else {
                ctaView.setVisibility(View.VISIBLE);
                ctaView.setText(nativeAd.getCallToAction());
            }
        }

        if (iconView != null) {
            if (nativeAd.getIcon() == null || nativeAd.getIcon().getDrawable() == null) {
                iconView.setVisibility(View.GONE);
            } else {
                iconView.setImageDrawable(nativeAd.getIcon().getDrawable());
                iconView.setVisibility(View.VISIBLE);
            }
        }

        if (advertiserView != null) {
            if (nativeAd.getAdvertiser() == null) {
                advertiserView.setVisibility(View.GONE);
            } else {
                advertiserView.setText(nativeAd.getAdvertiser());
                advertiserView.setVisibility(View.VISIBLE);
            }
        }

        adView.setNativeAd(nativeAd);
    }

    @SuppressWarnings("deprecation")
    private int getVersionCode() {
        try {
            android.content.pm.PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                return (int) pInfo.getLongVersionCode();
            } else {
                return pInfo.versionCode;
            }
        } catch (Exception e) {
            return -1;
        }
    }
}
