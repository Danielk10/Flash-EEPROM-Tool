package com.diamon.curso.ui.workbench;

import android.app.Activity;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import com.diamon.curso.R;
import com.diamon.curso.core.DeviceProfile;
import com.diamon.curso.core.MemoryFamily;
import com.diamon.curso.ui.views.PinoutView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;

/** Licencias y diagramas de conexión del menú y del modo seleccionado. */
public final class WorkbenchHelp {
    private WorkbenchHelp() {}

    public static void about(Activity activity) {
        View aboutView = activity.getLayoutInflater().inflate(R.layout.dialog_about, null);
        TextView tvVersion = aboutView.findViewById(R.id.tvAboutVersion);
        tvVersion.setText(activity.getString(R.string.str_about_version,
                com.diamon.curso.BuildConfig.VERSION_NAME,
                com.diamon.curso.BuildConfig.VERSION_CODE));

        TextView aboutText = aboutView.findViewById(R.id.tvAboutContent);
        aboutText.setMovementMethod(LinkMovementMethod.getInstance());
        String aboutHtml = activity.getString(R.string.str_about_html);

        aboutText.setText(Html.fromHtml(aboutHtml, Html.FROM_HTML_MODE_COMPACT));

        new MaterialAlertDialogBuilder(activity)
                .setView(aboutView)
                .setPositiveButton(R.string.str_close, null)
                .show();
    }

    public static void pinouts(Activity activity) {
        String[] pinoutOptions = {
                activity.getString(R.string.str_pinout_ch341a),
                activity.getString(R.string.str_pinout_soic8),
                activity.getString(R.string.str_pinout_arduino),
                activity.getString(R.string.str_pinout_buspirate),
                activity.getString(R.string.str_pinout_spidriver),
                activity.getString(R.string.str_pinout_spi_bus),
                activity.getString(R.string.str_pinout_lpc_bus),
                activity.getString(R.string.str_pinout_i2c_24c),
                activity.getString(R.string.str_pinout_24lc1025),
                activity.getString(R.string.str_pinout_ftdi_i2c),
                activity.getString(R.string.str_pinout_ch347),
                activity.getString(R.string.str_pinout_microwire),
                activity.getString(R.string.str_pinout_at45db),
                activity.getString(R.string.str_pinout_avr_icsp),
                activity.getString(R.string.str_pinout_esp_uart),
                activity.getString(R.string.str_pinout_minipro_zif)
        };

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.str_pinouts_de_hard)
                .setItems(pinoutOptions, (dialog, which) -> showPinoutByIndex(activity, pinoutOptions[which], which))
                .setNegativeButton(R.string.str_close, null)
                .show();
    }

    private static void showPinoutByIndex(Activity activity, String title, int which) {
        android.widget.ImageView iv = new android.widget.ImageView(activity);
        iv.setBackgroundColor(activity.getColor(R.color.surface_dark));
        int pad = (int) (8 * activity.getResources().getDisplayMetrics().density);
        iv.setPadding(pad, pad, pad, pad);
        switch (which) {
            case 0: PinoutView.dibujarCH341A(activity, iv); break;
            case 1: PinoutView.dibujarSOIC8(activity, iv); break;
            case 2: PinoutView.dibujarArduinoSerprog(activity, iv); break;
            case 3: PinoutView.dibujarBusPirate(activity, iv); break;
            case 4: PinoutView.dibujarSPIDriver(activity, iv); break;
            case 5: PinoutView.dibujarSPI(activity, iv); break;
            case 6: PinoutView.dibujarLPC(activity, iv); break;
            case 7: PinoutView.dibujarI2c24Cxx(activity, iv, false); break;
            case 8: PinoutView.dibujarI2c24Cxx(activity, iv, true); break;
            case 9: PinoutView.dibujarFtdiMpsseI2c(activity, iv); break;
            case 10: PinoutView.dibujarCh347(activity, iv); break;
            case 11: PinoutView.dibujarMicrowire93C(activity, iv); break;
            case 12: PinoutView.dibujarDataFlashAt45db(activity, iv); break;
            case 13: PinoutView.dibujarAvrIcsp(activity, iv); break;
            case 14: PinoutView.dibujarEspUart(activity, iv); break;
            default: PinoutView.dibujarMiniproZif(activity, iv); break;
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(iv);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(R.string.str_close, null)
                .show();
    }

    public static void contextual(Activity activity, DeviceProfile profile, MemoryFamily selectedFamily,
                                  String selectedChip, String selectedProgrammer) {
        if (selectedFamily == MemoryFamily.MINIPRO_UNIVERSAL
                || (profile != null && profile.role == DeviceProfile.Role.UNIVERSAL_PROGRAMMER)) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_minipro_zif), 15);
        } else if (selectedFamily == MemoryFamily.AVR_MCU) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_avr_icsp), 13);
        } else if (selectedFamily == MemoryFamily.ESP_FIRMWARE) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_esp_uart), 14);
        } else if (selectedFamily == MemoryFamily.MICROWIRE_EEPROM) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_microwire), 11);
        } else if (selectedFamily == MemoryFamily.DATAFLASH) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_at45db), 12);
        } else if (selectedFamily == MemoryFamily.I2C_EEPROM) {
            if (profile != null && profile.id.startsWith("ft")) {
                showPinoutByIndex(activity, activity.getString(R.string.str_pinout_ftdi_i2c), 9);
            } else if (selectedChip != null && selectedChip.toLowerCase(Locale.US).contains("1025")) {
                showPinoutByIndex(activity, activity.getString(R.string.str_pinout_24lc1025), 8);
            } else {
                showPinoutByIndex(activity, activity.getString(R.string.str_pinout_i2c_24c), 7);
            }
        } else if (profile != null && profile.id.startsWith("ch347")) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_ch347), 10);
        } else if ("buspirate_spi".equals(selectedProgrammer)) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_buspirate), 3);
        } else if ("spidriver".equals(selectedProgrammer)) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_spidriver), 4);
        } else if ("serprog".equals(selectedProgrammer)) {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_arduino), 2);
        } else {
            showPinoutByIndex(activity, activity.getString(R.string.str_pinout_ch341a), 0);
        }
    }
}
