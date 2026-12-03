package xyz.zood.george;

import android.content.Context;
import android.content.SharedPreferences;

/** Tracks permission loss after a grant on this installation. */
public final class PermissionChanges {
    public static final long WEEK = 7 * 24 * 60 * 60 * 1000L;
    private PermissionChanges() {}

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("permission_changes", Context.MODE_PRIVATE);
    }

    public static boolean shouldNotify(Context context, String key, boolean granted) {
        var store = store(context);
        boolean hadGrant = store.getBoolean(key + ".granted", false);
        long dismissedUntil = store.getLong(key + ".dismissed", 0);
        if (granted) {
            if (!hadGrant || dismissedUntil != 0 && dismissedUntil != Long.MAX_VALUE) {
                var edit = store.edit().putBoolean(key + ".granted", true);
                if (dismissedUntil != Long.MAX_VALUE) edit.remove(key + ".dismissed");
                edit.apply();
            }
            return false;
        }
        return hadGrant && dismissedUntil <= System.currentTimeMillis();
    }

    public static void dismiss(Context context, String key, boolean permanently) {
        store(context).edit().putLong(key + ".dismissed",
                permanently ? Long.MAX_VALUE : System.currentTimeMillis() + WEEK).apply();
    }
}
