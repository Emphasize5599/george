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
import io.pijun.george.database.UserRecord;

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

    public static void onNewFix(Context context, UserRecord user, FriendLocation previous, FriendLocation current) {
        long now = System.currentTimeMillis();
        if (!isEnabled(context) || previous == null || current == null
                || current.time <= previous.time || previous.batteryLevel == null || previous.batteryLevel <= 20
                || !current.isRecentlyReportedLowBattery(now) || current.batteryLevel == null) return;
        FriendNotifications.lowBattery(context, user.userId, Nicknames.displayName(user), current.batteryLevel);
    }
}
