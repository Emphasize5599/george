package xyz.zood.george;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.annotation.NonNull;

public final class BatterySettings {
    private BatterySettings() {}

    public static boolean needsUnrestrictedUsage(@NonNull Context context) {
        PowerManager power = context.getSystemService(PowerManager.class);
        ActivityManager activity = context.getSystemService(ActivityManager.class);
        return power == null || !power.isIgnoringBatteryOptimizations(context.getPackageName())
                || (activity != null && activity.isBackgroundRestricted());
    }

    /**
     * Android's own "Let Amidst always run in the background?" prompt sets Unrestricted in one tap. If the owner
     * restricted Amidst by hand, that prompt can't undo it, so open Amidst's App battery usage page, where
     * Allow background usage › Unrestricted is.
     */
    @SuppressLint("BatteryLife")
    public static void requestUnrestrictedUsage(@NonNull Context context) {
        if (!needsUnrestrictedUsage(context)) {
            return;
        }
        Uri packageUri = Uri.fromParts("package", context.getPackageName(), null);
        PowerManager power = context.getSystemService(PowerManager.class);
        ActivityManager activity = context.getSystemService(ActivityManager.class);
        boolean restricted = activity != null && activity.isBackgroundRestricted();
        if (!restricted && power != null && !power.isIgnoringBatteryOptimizations(context.getPackageName())
                && open(context, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri))) {
            return;
        }
        if (open(context, new Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", packageUri))) {
            return;
        }
        if (!open(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))) {
            open(context, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private static boolean open(Context context, Intent intent) {
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException ignored) {
            return false;
        }
    }
}
