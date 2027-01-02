package com.diamon.curso.utils;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.util.Log;

/**
 * Lanza intents implícitos (SAF, selector de archivos, compartir...) sin
 * provocar ActivityNotFoundException cuando el dispositivo no tiene una
 * actividad capaz de atenderlos. Si el intent principal falla, prueba el de
 * respaldo; el llamador decide si muestra un aviso al usuario.
 */
public final class SafeIntentLauncher {

    private static final String TAG = "SafeIntentLauncher";

    public interface Launcher {
        void launch(Intent intent);
    }

    private SafeIntentLauncher() {}

    public static boolean launch(Launcher launcher, Intent primary, Intent fallback) {
        if (tryLaunch(launcher, primary)) {
            return true;
        }
        return fallback != null && tryLaunch(launcher, fallback);
    }

    public static boolean startActivity(Activity activity, Intent intent) {
        if (activity == null) {
            return false;
        }
        return launch(activity::startActivity, intent, null);
    }

    private static boolean tryLaunch(Launcher launcher, Intent intent) {
        if (launcher == null || intent == null) {
            return false;
        }
        try {
            launcher.launch(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "No se pudo iniciar la actividad para " + intent.getAction(), e);
            return false;
        }
    }
}
