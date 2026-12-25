package com.diamon.curso.ui.workbench;

import android.app.Activity;

import com.diamon.curso.R;
import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.DeviceFunction;
import com.diamon.curso.core.DeviceProfile;
import com.diamon.curso.core.MemoryFamily;
import com.diamon.curso.core.SupportLevel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/** Opciones visibles para el adaptador conectado y preferencias del modo actual. */
public final class ModePicker {
    public interface Listener {
        void choose(DeviceFunction function, MemoryFamily family);
    }

    private final Activity activity;
    private final Listener listener;
    private final Runnable selectSerprog;
    private final Runnable clearChip;
    private boolean miniproLogicMode;
    private boolean avrEeprom;
    private String serialAvrProgrammer = "arduino";

    public ModePicker(Activity activity, Listener listener, Runnable selectSerprog, Runnable clearChip) {
        this.activity = activity;
        this.listener = listener;
        this.selectSerprog = selectSerprog;
        this.clearChip = clearChip;
    }

    public boolean isLogic() { return miniproLogicMode; }
    public String avrRegion() { return avrEeprom ? "eeprom" : "flash"; }
    public String avrProgrammer() { return serialAvrProgrammer; }

    public String functionDisplayName(DeviceFunction fn) {
        if (fn == null) return activity.getString(R.string.v2_func_external_memory);
        switch (fn) {
            case AVR_MCU: return activity.getString(R.string.v2_func_avr_mcu);
            case ESPRESSIF_BOARD: return activity.getString(R.string.v2_func_espressif);
            case UNIVERSAL_PROGRAMMER: return activity.getString(R.string.v2_func_universal_minipro);
            case FLASHROM_DIRECT: return activity.getString(R.string.v2_func_flashrom_direct);
            case EXTERNAL_MEMORY:
            default: return activity.getString(R.string.v2_func_external_memory);
        }
    }

    public String familyDisplayName(MemoryFamily fam) {
        if (fam == null) return activity.getString(R.string.v2_family_spi_nor);
        switch (fam) {
            case I2C_EEPROM: return activity.getString(R.string.v2_family_i2c_24c);
            case SPI_EEPROM: return activity.getString(R.string.v2_family_spi_eeprom);
            case MICROWIRE_EEPROM: return activity.getString(R.string.v2_family_microwire_93c);
            case DATAFLASH: return activity.getString(R.string.v2_family_dataflash);
            case SPI_NAND: return activity.getString(R.string.v2_family_spi_nand);
            case AVR_MCU:
                return activity.getString(R.string.v2_engine_phase, activity.getString(R.string.v2_family_avr),
                        activity.getString(avrEeprom ? R.string.avr_eeprom : R.string.avr_flash));
            case ESP_FIRMWARE: return activity.getString(R.string.v2_family_esp);
            case MINIPRO_UNIVERSAL:
                return miniproLogicMode
                        ? activity.getString(R.string.v2_family_minipro_logic)
                        : activity.getString(R.string.v2_family_minipro_ic);
            case SPI_NOR:
            case LOCAL_BUS:
            default: return activity.getString(R.string.v2_family_spi_nor);
        }
    }

    public void function(DeviceProfile profile) {
        final List<DeviceFunction> options = new ArrayList<>();
        if (profile != null && !profile.supportedFunctions.isEmpty()) {
            options.addAll(profile.supportedFunctions);
        } else {
            options.add(DeviceFunction.EXTERNAL_MEMORY);
            options.add(DeviceFunction.AVR_MCU);
            options.add(DeviceFunction.ESPRESSIF_BOARD);
            options.add(DeviceFunction.UNIVERSAL_PROGRAMMER);
            options.add(DeviceFunction.FLASHROM_DIRECT);
        }
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            labels[i] = functionDisplayName(options.get(i));
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.v2_select_function_title)
                .setItems(labels, (dialog, which) -> {
                    DeviceFunction chosen = options.get(which);
                    MemoryFamily defaultFam;
                    switch (chosen) {
                        case AVR_MCU: defaultFam = MemoryFamily.AVR_MCU; break;
                        case ESPRESSIF_BOARD: defaultFam = MemoryFamily.ESP_FIRMWARE; break;
                        case UNIVERSAL_PROGRAMMER: defaultFam = MemoryFamily.MINIPRO_UNIVERSAL; break;
                        default: defaultFam = MemoryFamily.SPI_NOR; break;
                    }
                    listener.choose(chosen, defaultFam);
                })
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    public void family(DeviceProfile profile, DeviceFunction selectedFunction) {
        final List<MemoryFamily> options = new ArrayList<>();
        if (selectedFunction == DeviceFunction.UNIVERSAL_PROGRAMMER) {
            String[] items = {
                    activity.getString(R.string.v2_family_minipro_ic),
                    activity.getString(R.string.v2_family_minipro_logic)
            };
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.v2_select_family_title)
                    .setItems(items, (d, which) -> {
                        if (miniproLogicMode != (which == 1)) clearChip.run();
                        miniproLogicMode = (which == 1);
                        listener.choose(DeviceFunction.UNIVERSAL_PROGRAMMER, MemoryFamily.MINIPRO_UNIVERSAL);
                    })
                    .setNegativeButton(R.string.str_cancelar, null)
                    .show();
            return;
        }
        if (selectedFunction == DeviceFunction.AVR_MCU) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.v2_avr_memory)
                    .setSingleChoiceItems(new String[]{activity.getString(R.string.avr_flash), activity.getString(R.string.avr_eeprom)}, avrEeprom ? 1 : 0, (dialog, index) -> {
                        avrEeprom = index == 1;
                        dialog.dismiss();
                        listener.choose(DeviceFunction.AVR_MCU, MemoryFamily.AVR_MCU);
                    })
                    .setNegativeButton(R.string.str_cancelar, null)
                    .show();
            return;
        } else if (selectedFunction == DeviceFunction.ESPRESSIF_BOARD) {
            options.add(MemoryFamily.ESP_FIRMWARE);
        } else if (selectedFunction == DeviceFunction.FLASHROM_DIRECT) {
            options.add(MemoryFamily.SPI_NOR);
        } else {
            MemoryFamily[] memoryFamilies = {
                    MemoryFamily.SPI_NOR,
                    MemoryFamily.I2C_EEPROM,
                    MemoryFamily.SPI_EEPROM,
                    MemoryFamily.MICROWIRE_EEPROM,
                    MemoryFamily.DATAFLASH,
                    MemoryFamily.SPI_NAND
            };
            for (MemoryFamily f : memoryFamilies) {
                if (profile == null || profile.supportsFamily(f)) {
                    options.add(f);
                }
            }
            if (options.isEmpty()) {
                options.add(MemoryFamily.SPI_NOR);
            }
        }
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            MemoryFamily f = options.get(i);
            CapabilityRegistry.CapabilityEntry cap = profile != null
                    ? CapabilityRegistry.findCapability(profile.id, f) : null;
            String badge = "";
            if (cap != null) {
                badge = " [" + (cap.supportLevel == SupportLevel.VALIDATED
                        ? activity.getString(R.string.v2_badge_validated)
                        : (cap.supportLevel == SupportLevel.SIMULATED
                        ? activity.getString(R.string.v2_badge_simulated)
                        : activity.getString(R.string.v2_badge_experimental))) + "]";
            }
            labels[i] = familyDisplayName(f) + badge;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.v2_select_family_title)
                .setItems(labels, (d, which) -> listener.choose(selectedFunction, options.get(which)))
                .setNegativeButton(R.string.str_cancelar, null)
                .show();
    }

    public void serial(DeviceProfile profile) {
        String[] choices = {
                activity.getString(R.string.v2_func_external_memory) + " · " + activity.getString(R.string.v2_family_spi_nor) + " (serprog)",
                activity.getString(R.string.v2_func_external_memory) + " · " + activity.getString(R.string.v2_family_i2c_24c) + " (Arduino I2C)",
                activity.getString(R.string.v2_func_avr_mcu) + " (Arduino)",
                activity.getString(R.string.v2_func_avr_mcu) + " (Arduino ISP / STK500v1)",
                activity.getString(R.string.v2_func_espressif) + " (ESP Serial Flasher 2.2.0)"
        };
        List<Integer> available = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        MemoryFamily[] families = {MemoryFamily.SPI_NOR, MemoryFamily.I2C_EEPROM, MemoryFamily.AVR_MCU,
                MemoryFamily.AVR_MCU, MemoryFamily.ESP_FIRMWARE};
        for (int i = 0; i < choices.length; i++) {
            if (profile.supportsFamily(families[i])) {
                available.add(i);
                labels.add(choices[i]);
            }
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.v2_serial_mode_title)
                .setItems(labels.toArray(new String[0]), (d, position) -> {
                    int which = available.get(position);
                    switch (which) {
                        case 0:
                            selectSerprog.run();
                            listener.choose(DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.SPI_NOR);
                            break;
                        case 1:
                            listener.choose(DeviceFunction.EXTERNAL_MEMORY, MemoryFamily.I2C_EEPROM);
                            break;
                        case 2:
                        case 3:
                            serialAvrProgrammer = which == 2 ? "arduino" : "stk500v1";
                            listener.choose(DeviceFunction.AVR_MCU, MemoryFamily.AVR_MCU);
                            break;
                        case 4:
                        default:
                            listener.choose(DeviceFunction.ESPRESSIF_BOARD, MemoryFamily.ESP_FIRMWARE);
                            break;
                    }
                })
                .setNegativeButton(R.string.str_close, null)
                .show();

    }
}
