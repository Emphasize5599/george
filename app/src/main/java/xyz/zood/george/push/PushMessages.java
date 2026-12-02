package xyz.zood.george.push;

import android.content.Context;
import android.util.Base64;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.pijun.george.App;
import io.pijun.george.MessageProcessor;
import io.pijun.george.Prefs;

/**
 * A wake from the relay, from Firebase or UnifiedPush. It carries no readable content: "message" means new mail is
 * waiting in this account's Zood inbox, and "live-request" means a friend tapped Refresh. Live Requests are answered
 * straight away, because Zood drops a Live Request message (it's transient) if this phone was offline when it was sent.
 */
public final class PushMessages {
    private PushMessages() {}

    @AnyThread
    public static void handle(@NonNull Context ctx, @Nullable String kind, @Nullable String senderIdBase64) {
        App.runInBackground(() -> {
            String token = Prefs.get(ctx).getAccessToken();
            if (token == null) return;
            if ("live-request".equals(kind) && senderIdBase64 != null) {
                byte[] sender = Base64.decode(senderIdBase64, Base64.NO_WRAP);
                MessageProcessor.answerLiveRequestFromPush(ctx, sender);
            }
            MessageProcessor.retrieveAndProcessNewMessages(token);
        });
    }

    /** UnifiedPush delivers the relay's JSON body as bytes. */
    @AnyThread
    public static void handleJson(@NonNull Context ctx, @NonNull byte[] content) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(new String(content, java.nio.charset.StandardCharsets.UTF_8));
            handle(ctx, o.optString("kind", null), o.optString("senderId", null));
        } catch (org.json.JSONException e) {
            handle(ctx, null, null); // still worth checking the inbox
        }
    }
}
