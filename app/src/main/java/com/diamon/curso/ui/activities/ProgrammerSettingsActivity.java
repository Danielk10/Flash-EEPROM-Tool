package com.diamon.curso.ui.activities;

import com.diamon.curso.R;
import com.diamon.curso.core.SpiSpeed;
import com.diamon.curso.utils.WindowInsetsHelper;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class ProgrammerSettingsActivity extends AppCompatActivity {

    private static final String PREFS = "flashrom_prefs";
    private static final String KEY_PROGRAMMER = "selected_programmer";
    public static final String KEY_FTDI_CHANNEL = "v2_ftdi_channel";
    public static final String KEY_CH347_VARIANT = "v2_ch347_variant";
    public static final String KEY_I2C_BASE_ADDR = "v2_i2c_base_addr";
    public static final String KEY_NAND_RAW_OOB = "v2_nand_raw_oob";
    public static final String KEY_DATAFLASH_256 = "v2_dataflash_256";

    private static final String[] FTDI_CHANNELS = { "A", "B" };
    private static final String[] CH347_VARIANTS = { "auto", "ch347t", "ch347f" };
    private static final String[] I2C_ADDRS = { "0x50", "0x51", "0x52", "0x53", "0x54", "0x55", "0x56", "0x57" };

    private static final String[] SUPPORTED_PROGRAMMERS = {
            "asm106x", "atavia", "buspirate_spi", "ch341a_spi", "ch347_spi", "dediprog",
            "developerbox", "digilent_spi", "dirtyjtag_spi", "drkaiser", "dummy",
            "ft2232_spi", "gfxnvidia", "internal", "it8212", "jlink_spi", "linux_mtd",
            "linux_spi", "mediatek_i2c_spi", "mstarddc_spi", "nicintel", "nicintel_eeprom",
            "nicintel_spi", "nv_sma_spi", "ogp_spi", "parade_lspcon", "pickit2_spi",
            "pony_spi", "raiden_debug_spi", "realtek_mst_i2c_spi", "satasii", "serprog",
            "spidriver", "stlinkv3_spi", "usbblaster_spi"
    };

    private Spinner spinnerProgrammer;
    private Spinner spinnerSpiSpeed;
    private Spinner spinnerFtdiChannel;
    private Spinner spinnerCh347Variant;
    private Spinner spinnerI2cBaseAddr;
    private android.widget.CheckBox cbNandRawOob;
    private android.widget.CheckBox cbDataflash256;
    private EditText etProgrammerParam;
    private Button btnSaveProgrammer;
    private Button btnOpenFirmwareAssistant;
    private View layoutSpiSpeed;
    private android.widget.RadioGroup rgSerprogTransport;
    private android.widget.RadioButton rbTransportSocket;
    private android.widget.RadioButton rbTransportPty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_programmer_settings);

        WindowInsetsHelper.apply(this, findViewById(R.id.programmerSettingsRoot), 16);

        setTitle(R.string.str_configuracin_de);

        etProgrammerParam = findViewById(R.id.etProgrammerParam);
        etProgrammerParam.setSaveEnabled(false);
        etProgrammerParam.setFreezesText(false);
        btnSaveProgrammer = findViewById(R.id.btnSaveProgrammer);
        spinnerProgrammer = findViewById(R.id.spinnerProgrammer);
        spinnerSpiSpeed = findViewById(R.id.spinnerSpiSpeed);
        spinnerFtdiChannel = findViewById(R.id.spinnerFtdiChannel);
        spinnerCh347Variant = findViewById(R.id.spinnerCh347Variant);
        spinnerI2cBaseAddr = findViewById(R.id.spinnerI2cBaseAddr);
        cbNandRawOob = findViewById(R.id.cbNandRawOob);
        cbDataflash256 = findViewById(R.id.cbDataflash256);
        btnOpenFirmwareAssistant = findViewById(R.id.btnOpenFirmwareAssistant);
        layoutSpiSpeed = findViewById(R.id.layoutSpiSpeed);
        rgSerprogTransport = findViewById(R.id.rgSerprogTransport);
        rbTransportSocket = findViewById(R.id.rbTransportSocket);
        rbTransportPty = findViewById(R.id.rbTransportPty);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        setupV2BusControls(prefs);
        String current = prefs.getString(KEY_PROGRAMMER, "ch341a_spi");
        etProgrammerParam.setText(current);

        String[] speedLabels = {
                getString(R.string.str_spi_speed_15),
                getString(R.string.str_spi_speed_30),
                getString(R.string.str_spi_speed_60)
        };
        ArrayAdapter<String> speedAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, speedLabels);
        speedAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spinnerSpiSpeed.setAdapter(speedAdapter);

        String savedSpeed = SpiSpeed.normalize(prefs.getString(SpiSpeed.PREF_KEY, SpiSpeed.DEFAULT));
        for (int i = 0; i < SpiSpeed.OPTIONS.length; i++) {
            if (SpiSpeed.OPTIONS[i].equals(savedSpeed)) {
                spinnerSpiSpeed.setSelection(i, false);
                break;
            }
        }

        etProgrammerParam.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateSpiSpeedVisibility();
            }
        });
        updateSpiSpeedVisibility();

        String currentTransport = prefs.getString(com.diamon.curso.core.UsbController.KEY_SERPROG_TRANSPORT,
                com.diamon.curso.core.UsbController.TRANSPORT_SOCKET);
        if (com.diamon.curso.core.UsbController.TRANSPORT_PTY.equals(currentTransport)) {
            rbTransportPty.setChecked(true);
        } else {
            rbTransportSocket.setChecked(true);
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, R.layout.spinner_item,
                SUPPORTED_PROGRAMMERS);
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spinnerProgrammer.setAdapter(adapter);

        // Intentar pre-seleccionar el programador base que el usuario ya tenia guardado
        boolean found = false;
        for (int i = 0; i < SUPPORTED_PROGRAMMERS.length; i++) {
            if (current != null && current.startsWith(SUPPORTED_PROGRAMMERS[i])) {
                spinnerProgrammer.setSelection(i);
                found = true;
                break;
            }
        }
        if (!found) {
            for (int i = 0; i < SUPPORTED_PROGRAMMERS.length; i++) {
                if ("ch341a_spi".equals(SUPPORTED_PROGRAMMERS[i])) {
                    spinnerProgrammer.setSelection(i);
                    break;
                }
            }
        }

        spinnerProgrammer.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                etProgrammerParam.setText(SUPPORTED_PROGRAMMERS[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        btnSaveProgrammer.setOnClickListener(v -> {
            String value = etProgrammerParam.getText().toString().trim();
            if (value.isEmpty()) {
                value = "ch341a_spi";
            }
            String selectedTransport = rbTransportPty.isChecked()
                    ? com.diamon.curso.core.UsbController.TRANSPORT_PTY
                    : com.diamon.curso.core.UsbController.TRANSPORT_SOCKET;
            int speedPosition = spinnerSpiSpeed.getSelectedItemPosition();
            String selectedSpeed = (speedPosition >= 0 && speedPosition < SpiSpeed.OPTIONS.length)
                    ? SpiSpeed.OPTIONS[speedPosition]
                    : SpiSpeed.DEFAULT;

            String ftdiChannel = FTDI_CHANNELS[Math.max(0, Math.min(spinnerFtdiChannel.getSelectedItemPosition(), FTDI_CHANNELS.length - 1))];
            String ch347Variant = CH347_VARIANTS[Math.max(0, Math.min(spinnerCh347Variant.getSelectedItemPosition(), CH347_VARIANTS.length - 1))];
            String i2cAddr = I2C_ADDRS[Math.max(0, Math.min(spinnerI2cBaseAddr.getSelectedItemPosition(), I2C_ADDRS.length - 1))];

            prefs.edit()
                    .putString(KEY_PROGRAMMER, value)
                    .putString(SpiSpeed.PREF_KEY, selectedSpeed)
                    .putString(com.diamon.curso.core.UsbController.KEY_SERPROG_TRANSPORT, selectedTransport)
                    .putString(KEY_FTDI_CHANNEL, ftdiChannel)
                    .putString(KEY_CH347_VARIANT, ch347Variant)
                    .putString(KEY_I2C_BASE_ADDR, i2cAddr)
                    .putBoolean(KEY_NAND_RAW_OOB, cbNandRawOob != null && cbNandRawOob.isChecked())
                    .putBoolean(KEY_DATAFLASH_256, cbDataflash256 != null && cbDataflash256.isChecked())
                    .apply();

            Toast.makeText(this, getString(R.string.str_saved, value), Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void setupV2BusControls(SharedPreferences prefs) {
        String[] ftdiLabels = { "Channel A (MPSSE)", "Channel B (MPSSE)" };
        ArrayAdapter<String> ftdiAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, ftdiLabels);
        ftdiAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spinnerFtdiChannel.setAdapter(ftdiAdapter);
        String savedChan = prefs.getString(KEY_FTDI_CHANNEL, "A");
        spinnerFtdiChannel.setSelection("B".equalsIgnoreCase(savedChan) ? 1 : 0, false);

        String[] ch347Labels = { "Auto (by USB PID)", "CH347T (1a86:55db, iface 2)", "CH347F (1a86:55de, iface 4)" };
        ArrayAdapter<String> ch347Adapter = new ArrayAdapter<>(this, R.layout.spinner_item, ch347Labels);
        ch347Adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spinnerCh347Variant.setAdapter(ch347Adapter);
        String savedVar = prefs.getString(KEY_CH347_VARIANT, "auto");
        int varIdx = "ch347t".equalsIgnoreCase(savedVar) ? 1 : ("ch347f".equalsIgnoreCase(savedVar) ? 2 : 0);
        spinnerCh347Variant.setSelection(varIdx, false);

        ArrayAdapter<String> addrAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, I2C_ADDRS);
        addrAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spinnerI2cBaseAddr.setAdapter(addrAdapter);
        String savedAddr = prefs.getString(KEY_I2C_BASE_ADDR, "0x50");
        for (int i = 0; i < I2C_ADDRS.length; i++) {
            if (I2C_ADDRS[i].equalsIgnoreCase(savedAddr)) {
                spinnerI2cBaseAddr.setSelection(i, false);
                break;
            }
        }

        if (cbNandRawOob != null) {
            cbNandRawOob.setChecked(prefs.getBoolean(KEY_NAND_RAW_OOB, false));
        }
        if (cbDataflash256 != null) {
            cbDataflash256.setChecked(prefs.getBoolean(KEY_DATAFLASH_256, false));
        }
        if (btnOpenFirmwareAssistant != null) {
            btnOpenFirmwareAssistant.setOnClickListener(v -> showFirmwareAssistOverview());
        }
    }

    private void showFirmwareAssistOverview() {
        String[] hints = { "pico_serprog", "arduino_serprog", "arduino_i2c", "tl866ii_bootloader" };
        StringBuilder msg = new StringBuilder();
        for (String hint : hints) {
            com.diamon.curso.core.serial.FirmwareAssistant.Guide guide =
                    com.diamon.curso.core.serial.FirmwareAssistant.forHint(hint);
            msg.append("• ").append(guide.boardTitle)
                    .append(" — ").append(guide.firmwareName).append("\n")
                    .append("  ").append(guide.wiringSummary).append("\n")
                    .append(guide.stepsSummary).append("\n\n");
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.v2_firmware_assistant_title)
                .setMessage(msg.toString().trim())
                .setPositiveButton(R.string.str_close, null)
                .show();
    }

    private void updateSpiSpeedVisibility() {
        if (layoutSpiSpeed == null || etProgrammerParam == null) {
            return;
        }
        boolean visible = SpiSpeed.supportsSpiSpeed(etProgrammerParam.getText().toString());
        layoutSpiSpeed.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
