package xyz.zood.george.push;

import android.content.Context;

import androidx.annotation.NonNull;

/** GitHub build: no Google code at all. Push delivery is UnifiedPush or Off. */
public final class GooglePush {
    private GooglePush() {}

    public static boolean isAvailable() {
        return false;
    }

    public static void requestToken(@NonNull Context ctx) {}
}
