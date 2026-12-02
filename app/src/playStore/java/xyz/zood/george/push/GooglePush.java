package xyz.zood.george.push;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import io.pijun.george.L;
import xyz.zood.george.BuildConfig;

/**
 * Play build: Firebase Cloud Messaging through the "amidstpush" Firebase project. Initialised by hand from values the
 * build reads out of google-services.json (kept outside the repository), so no Google Services Gradle plugin is
 * needed. Empty values (a build without that file) simply mean Google delivery isn't offered.
 */
public final class GooglePush {
    private GooglePush() {}

    public static boolean isAvailable() {
        return !BuildConfig.FIREBASE_APP_ID.isEmpty();
    }

    static synchronized void ensureInitialized(@NonNull Context ctx) {
        if (!FirebaseApp.getApps(ctx).isEmpty()) return;
        FirebaseApp.initializeApp(ctx, new FirebaseOptions.Builder()
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                .build());
    }

    public static void requestToken(@NonNull Context ctx) {
        if (!isAvailable()) return;
        Context app = ctx.getApplicationContext();
        ensureInitialized(app);
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> PushRelay.onGoogleToken(app, token))
                .addOnFailureListener(e -> L.w("FCM token unavailable: " + e.getClass().getSimpleName()));
    }
}
