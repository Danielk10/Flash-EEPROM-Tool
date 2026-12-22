package com.diamon.curso.core;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.diamon.curso.R;
import com.diamon.curso.ui.activities.MainActivity;

/**
 * Servicio en primer plano que mantiene viva la operación nativa de flashrom
 * (lectura, escritura, verificación o borrado) mientras la app está en segundo
 * plano, mostrando una notificación persistente como exige Android.
 */
public final class FlashromOperationService extends Service {

    private static final String TAG = "FlashromOpService";
    private static final String CHANNEL_ID = "flashrom_operation";
    private static final int NOTIFICATION_ID = 0x464C4153; // "FLAS"

    private static final String ACTION_START = "com.diamon.curso.action.FLASHROM_START";
    private static final String ACTION_UPDATE = "com.diamon.curso.action.FLASHROM_UPDATE";
    private static final String ACTION_STOP = "com.diamon.curso.action.FLASHROM_STOP";
    private static final String EXTRA_TEXT = "text";

    /**
     * Máquina de estados del ciclo de vida del servicio en primer plano.
     * Evita llamar a {@code stopService()} mientras existe una petición
     * {@code startForegroundService()} pendiente (lo que provoca
     * {@code ForegroundServiceDidNotStartInTimeException} en Android 8–16) y
     * evita llamadas duplicadas a {@code startForegroundService()}.
     */
    static final class LifecycleState {
        enum StartAction { LAUNCH_FOREGROUND_SERVICE, UPDATE_NOTIFICATION, WAIT_PENDING }
        enum StopAction { NONE, WAIT_FOR_START_COMMAND, STOP_SERVICE }

        private boolean shouldRun = false;
        private boolean inForeground = false;
        private int pendingStartCount = 0;
        private String latestText = null;

        synchronized StartAction requestStart(String text) {
            shouldRun = true;
            latestText = text;
            if (inForeground) {
                return StartAction.UPDATE_NOTIFICATION;
            }
            if (pendingStartCount > 0) {
                return StartAction.WAIT_PENDING;
            }
            pendingStartCount++;
            return StartAction.LAUNCH_FOREGROUND_SERVICE;
        }

        synchronized void onLaunchFailed() {
            if (pendingStartCount > 0) {
                pendingStartCount--;
            }
        }

        synchronized StopAction requestStop() {
            shouldRun = false;
            latestText = null;
            if (pendingStartCount > 0) {
                return StopAction.WAIT_FOR_START_COMMAND;
            }
            if (inForeground) {
                return StopAction.STOP_SERVICE;
            }
            return StopAction.NONE;
        }

        synchronized String consumeStartText(String fallbackText) {
            String text = latestText;
            return (text != null && !text.trim().isEmpty()) ? text : fallbackText;
        }

        /**
         * Registra la entrada a {@code onStartCommand()} tras invocar
         * {@code startForeground()}. Devuelve {@code true} si el servicio debe
         * detenerse de inmediato porque {@link #requestStop()} llegó mientras
         * el arranque estaba en curso.
         */
        synchronized boolean onStartCommandCompleted(boolean foregroundOk, boolean forceStop) {
            if (pendingStartCount > 0) {
                pendingStartCount--;
            }
            boolean stopNow = !shouldRun || forceStop || !foregroundOk;
            inForeground = foregroundOk && !stopNow;
            return stopNow;
        }

        synchronized void onDestroyed() {
            inForeground = false;
            pendingStartCount = 0;
        }

        synchronized boolean isInForeground() {
            return inForeground;
        }

        synchronized int getPendingStartCount() {
            return pendingStartCount;
        }

        synchronized boolean shouldKeepRunning() {
            return shouldRun;
        }
    }

    private static final LifecycleState STATE = new LifecycleState();

    public static void start(Context context, String text) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (appContext == null) {
            appContext = context;
        }
        String safeText = (text == null || text.trim().isEmpty())
                ? appContext.getString(R.string.flashrom_notification_running) : text;
        LifecycleState.StartAction action = STATE.requestStart(safeText);
        if (action == LifecycleState.StartAction.UPDATE_NOTIFICATION) {
            notifyStatic(appContext, safeText);
            return;
        }
        if (action == LifecycleState.StartAction.WAIT_PENDING) {
            return;
        }
        try {
            Intent intent = new Intent(appContext, FlashromOperationService.class);
            intent.setAction(ACTION_START);
            intent.putExtra(EXTRA_TEXT, safeText);
            ContextCompat.startForegroundService(appContext, intent);
        } catch (RuntimeException e) {
            STATE.onLaunchFailed();
            Log.w(TAG, "No se pudo iniciar el servicio en primer plano", e);
        }
    }

    public static void update(Context context, String text) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (appContext == null) {
            appContext = context;
        }
        String safeText = (text == null || text.trim().isEmpty())
                ? appContext.getString(R.string.flashrom_notification_running) : text;
        if (!STATE.shouldKeepRunning()) {
            return;
        }
        if (STATE.isInForeground()) {
            notifyStatic(appContext, safeText);
            return;
        }
        STATE.requestStart(safeText);
    }

    public static void stop(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (appContext == null) {
            appContext = context;
        }
        LifecycleState.StopAction action = STATE.requestStop();
        if (action == LifecycleState.StopAction.WAIT_FOR_START_COMMAND) {
            // Dejar que onStartCommand() llame primero a startForeground() y se
            // detenga inmediatamente para cumplir el contrato de Android 8–16.
            return;
        }
        try {
            NotificationManager manager =
                    (NotificationManager) appContext.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(NOTIFICATION_ID);
            }
            if (action == LifecycleState.StopAction.STOP_SERVICE) {
                appContext.stopService(new Intent(appContext, FlashromOperationService.class));
            }
        } catch (Exception e) {
            Log.w(TAG, "Error deteniendo el servicio en primer plano", e);
        }
    }

    private static void notifyStatic(Context appContext, String text) {
        try {
            NotificationManager manager =
                    (NotificationManager) appContext.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(NOTIFICATION_ID, buildNotification(appContext, text));
            }
        } catch (Exception e) {
            Log.w(TAG, "No se pudo actualizar la notificación de flashrom", e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        String fallbackText = intent == null ? null : intent.getStringExtra(EXTRA_TEXT);
        if (fallbackText == null || fallbackText.trim().isEmpty()) {
            fallbackText = getString(R.string.flashrom_notification_running);
        }
        String text = STATE.consumeStartText(fallbackText);
        // Llamar siempre a startForeground() antes de decidir detener el servicio
        // evita ForegroundServiceDidNotStartInTimeException cuando stop() llegó
        // mientras el intent de startForegroundService() aún estaba en cola.
        boolean foregroundOk = goForeground(text);
        boolean stopNow = STATE.onStartCommandCompleted(foregroundOk, ACTION_STOP.equals(action));
        if (stopNow) {
            try {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            } catch (Exception ignored) {
            }
            NotificationManager manager =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(NOTIFICATION_ID);
            }
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (ACTION_UPDATE.equals(action)) {
            NotificationManager manager =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(NOTIFICATION_ID, buildNotification(this, text));
            }
        }
        return START_NOT_STICKY;
    }

    private boolean goForeground(String text) {
        try {
            Notification notification = buildNotification(this, text);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "No se pudo promover el servicio a primer plano", e);
            return false;
        }
    }

    private static Notification buildNotification(Context context, String text) {
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.flashrom_notification_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.flashrom_notification_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.flashrom_notification_channel_description));
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    @Override
    public void onDestroy() {
        STATE.onDestroyed();
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        NotificationManager manager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID);
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
