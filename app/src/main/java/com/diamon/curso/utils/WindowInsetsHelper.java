package com.diamon.curso.utils;

import android.app.Activity;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Mantiene el contenido de una Activity fuera de las barras del sistema y de
 * la ActionBar.
 *
 * Con targetSdk 35+ Android dibuja la ventana de borde a borde, así que la
 * vista raíz empieza en y=0 y lo que está arriba queda debajo de la barra de
 * estado. La ActionBar decorativa también pinta encima del contenido en este
 * modo, por eso su altura se suma al inset superior.
 *
 * Si alguna versión futura de Android vuelve a reservar el espacio de la
 * ActionBar, el contenido quedaría demasiado abajo; en ese caso basta con
 * quitar actionBarPad del setPadding().
 */
public final class WindowInsetsHelper {

    private WindowInsetsHelper() {
    }

    /**
     * @param activity   Activity cuyo tema define actionBarSize
     * @param root       vista raíz a la que aplicar el padding
     * @param basePadDp  padding que el layout ya declara en XML
     */
    public static void apply(final Activity activity, final View root, final int basePadDp) {
        if (activity == null || root == null) {
            return;
        }

        final int basePad = Math.round(
                basePadDp * activity.getResources().getDisplayMetrics().density);

        int measuredActionBar = 0;
        TypedValue tv = new TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.actionBarSize, tv, true)) {
            measuredActionBar = TypedValue.complexToDimensionPixelSize(
                    tv.data, activity.getResources().getDisplayMetrics());
        }
        final int actionBarPad = measuredActionBar;

        // Desde Android 15 (API 35) edge-to-edge es obligatorio. En API 24-34
        // el sistema ya coloca el contenido debajo de barras y ActionBar, así
        // que solo se aplica el padding base para no duplicar espacio.
        final boolean edgeToEdge = Build.VERSION.SDK_INT >= 35;

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            if (!edgeToEdge) {
                v.setPadding(basePad, basePad, basePad, basePad);
                return WindowInsetsCompat.CONSUMED;
            }
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(
                    bars.left + basePad,
                    bars.top + actionBarPad + basePad,
                    bars.right + basePad,
                    Math.max(bars.bottom, ime.bottom) + basePad);
            return WindowInsetsCompat.CONSUMED;
        });

        ViewCompat.requestApplyInsets(root);
    }
}
