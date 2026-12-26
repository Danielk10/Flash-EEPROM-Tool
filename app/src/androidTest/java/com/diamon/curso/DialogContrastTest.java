package com.diamon.curso;

import android.content.res.Configuration;
import android.view.ContextThemeWrapper;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.diamon.curso.ui.activities.ProgrammerSettingsActivity;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.elevation.ElevationOverlayProvider;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class DialogContrastTest {
    @Test
    public void dialogActionsStayReadableInBothSystemModes() {
        try (ActivityScenario<ProgrammerSettingsActivity> scenario =
                     ActivityScenario.launch(ProgrammerSettingsActivity.class)) {
            scenario.onActivity(activity -> {
                for (int mode : new int[]{Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES}) {
                    Configuration config = new Configuration();
                    config.uiMode = mode;
                    for (int theme : new int[]{R.style.Theme_FlashSPITool,
                            R.style.Theme_FlashSPITool_ActionBar, R.style.Theme_FlashSPITool_HexViewer}) {
                        ContextThemeWrapper context = new ContextThemeWrapper(activity, theme);
                        context.applyOverrideConfiguration(config);
                        checkDialog(context);
                    }
                }
            });
        }
    }

    private static void checkDialog(ContextThemeWrapper context) {
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setPositiveButton(R.string.workspace_delete, null)
                .setNegativeButton(R.string.str_cancelar, null)
                .setNeutralButton(R.string.str_ok, null)
                .show();
        try {
            int surface = MaterialColors.getColor(dialog.getContext(),
                    com.google.android.material.R.attr.colorSurface, "DialogContrastTest");
            int background = new ElevationOverlayProvider(dialog.getContext())
                    .compositeOverlayIfNeeded(surface, dialog.getWindow().getDecorView().getElevation());
            for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                    AlertDialog.BUTTON_NEUTRAL}) {
                Button button = dialog.getButton(which);
                int enabled = button.getCurrentTextColor();
                double contrast = ColorUtils.calculateContrast(enabled, background);
                assertTrue(button.getText() + " contrast = " + contrast, contrast >= 4.5);
                button.setEnabled(false);
                assertNotEquals(enabled, button.getCurrentTextColor());
            }
        } finally {
            dialog.dismiss();
        }
    }
}
