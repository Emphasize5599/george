package xyz.zood.george;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import io.pijun.george.App;
import io.pijun.george.database.FriendLocation;

public final class LowBatteryAlerts {
    private static final String CHANNEL_ID = "friend_low_battery";
    private static final int NOTIFICATION_ID = 7602;

    private LowBatteryAlerts() {}

    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(CHANNEL_ID, Context.MODE_PRIVATE).getBoolean("enabled", false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(CHANNEL_ID, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply();
    }

    public static void onNewFix(Context context, FriendLocation previous, FriendLocation current) {
        long now = System.currentTimeMillis();
        if (App.isInForeground || !isEnabled(context) || previous == null || current == null
                || current.time <= previous.time || previous.batteryLevel == null || previous.batteryLevel <= 20
                || !current.isRecentlyReportedLowBattery(now)) return;
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.low_battery_alerts), NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, NOTIFICATION_ID, MainActivity.newIntent(context),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(NOTIFICATION_ID, new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_position_service)
                .setContentTitle(context.getString(R.string.low_battery_alerts))
                .setContentText(context.getString(R.string.low_battery_alert_message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }
}
