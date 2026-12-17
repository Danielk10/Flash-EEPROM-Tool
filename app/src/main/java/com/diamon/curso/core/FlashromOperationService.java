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

    public static void start(Context context, String text) {
        if (context == null) return;
        String safeText = (text == null || text.trim().isEmpty())
                ? context.getString(R.string.flashrom_notification_running) : text;
        try {
            Intent intent = new Intent(context, FlashromOperationService.class);
            intent.setAction(ACTION_START);
            intent.putExtra(EXTRA_TEXT, safeText);
            ContextCompat.startForegroundService(context, intent);
        } catch (RuntimeException e) {
            Log.w(TAG, "No se pudo iniciar el servicio en primer plano", e);
        }
    }

    public static void update(Context context, String text) {
        if (context == null) return;
        String safeText = (text == null || text.trim().isEmpty())
                ? context.getString(R.string.flashrom_notification_running) : text;
        try {
            Intent intent = new Intent(context, FlashromOperationService.class);
            intent.setAction(ACTION_UPDATE);
            intent.putExtra(EXTRA_TEXT, safeText);
            ContextCompat.startForegroundService(context, intent);
        } catch (RuntimeException e) {
            Log.w(TAG, "No se pudo actualizar la notificación de flashrom", e);
        }
    }

    public static void stop(Context context) {
        if (context == null) return;
        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(NOTIFICATION_ID);
            }
            context.stopService(new Intent(context, FlashromOperationService.class));
        } catch (Exception e) {
            Log.w(TAG, "Error deteniendo el servicio en primer plano", e);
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
        if (ACTION_STOP.equals(action)) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        String text = intent == null ? null : intent.getStringExtra(EXTRA_TEXT);
        if (text == null || text.trim().isEmpty()) {
            text = getString(R.string.flashrom_notification_running);
        }
        goForeground(text);
        if (ACTION_UPDATE.equals(action)) {
            NotificationManager manager =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(NOTIFICATION_ID, buildNotification(text));
            }
        }
        return START_NOT_STICKY;
    }

    private void goForeground(String text) {
        Notification notification = buildNotification(text);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.flashrom_notification_title))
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
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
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
