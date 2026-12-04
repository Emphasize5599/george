package xyz.zood.george.push;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONException;
import org.json.JSONObject;
import org.unifiedpush.android.connector.UnifiedPush;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

import io.pijun.george.App;
import io.pijun.george.Hex;
import io.pijun.george.L;
import io.pijun.george.Prefs;
import io.pijun.george.Sodium;
import io.pijun.george.api.CommType;
import io.pijun.george.crypto.EncryptedData;
import io.pijun.george.crypto.KeyPair;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Client for the Amidst push relay (Docs/PUSH_RELAY.md in the iOS repository). The relay only rings the doorbell:
 * Zood still stores and delivers every message. Each request is proven with this account's Zood key (a crypto_box
 * to the relay's published key), so no password or Zood access token reaches the relay.
 *
 * Delivery is chosen per device: Google (Firebase, Play build only), UnifiedPush (libre, through a distributor app
 * such as ntfy), or Off (no relay at all; the Live Requests service keeps its own connection, as before).
 */
public final class PushRelay {
    public static final String BASE_URL = "https://amidst.sanzone.net";
    public static final String GOOGLE = "google";
    public static final String UNIFIEDPUSH = "unifiedpush";
    public static final String OFF = "off";
    public static final String UP_INSTANCE = "default";

    private static final String PREFS = "push_relay";
    private static final MediaType JSON = MediaType.parse("application/json");
    private static final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build();

    private PushRelay() {}

    private static SharedPreferences prefs(@NonNull Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // region Delivery choice

    /** Google where Firebase is built in, otherwise UnifiedPush when a distributor is installed, otherwise Off. */
    @NonNull @AnyThread
    public static String delivery(@NonNull Context ctx) {
        String saved = prefs(ctx).getString("delivery", null);
        if (saved != null && (!saved.equals(GOOGLE) || GooglePush.isAvailable())) return saved;
        if (GooglePush.isAvailable()) return GOOGLE;
        return UnifiedPush.getDistributors(ctx).isEmpty() ? OFF : UNIFIEDPUSH;
    }

    @AnyThread
    public static void setDelivery(@NonNull Context ctx, @NonNull String delivery) {
        prefs(ctx).edit().putString("delivery", delivery).apply();
        if (!delivery.equals(UNIFIEDPUSH)) {
            UnifiedPush.unregister(ctx, UP_INSTANCE);
        }
        App.runInBackground(() -> sync(ctx));
    }

    @AnyThread
    public static void onGoogleToken(@NonNull Context ctx, @NonNull String token) {
        prefs(ctx).edit().putString("fcmToken", token).apply();
        App.runInBackground(() -> sync(ctx));
    }

    @AnyThread
    public static void onUnifiedPushEndpoint(@NonNull Context ctx, @Nullable String endpoint) {
        prefs(ctx).edit().putString("upEndpoint", endpoint).apply();
        App.runInBackground(() -> sync(ctx));
    }

    // endregion

    // region Registration

    /** Registers this phone for the chosen service, or removes it (Off). Cheap: skips unchanged registrations. */
    @WorkerThread
    public static synchronized void sync(@NonNull Context ctx) {
        Prefs p = Prefs.get(ctx);
        byte[] userId = p.getUserId();
        KeyPair keyPair = p.getKeyPair();
        if (userId == null || keyPair == null || p.getAccessToken() == null) return;
        String delivery = delivery(ctx);
        JSONObject body = new JSONObject();
        try {
            if (delivery.equals(GOOGLE)) {
                String token = prefs(ctx).getString("fcmToken", null);
                if (token == null) {
                    GooglePush.requestToken(ctx); // arrives in onGoogleToken
                    return;
                }
                body.put("service", "fcm").put("token", token);
            } else if (delivery.equals(UNIFIEDPUSH)) {
                String endpoint = prefs(ctx).getString("upEndpoint", null);
                if (endpoint == null) {
                    if (UnifiedPush.getAckDistributor(ctx) != null) {
                        UnifiedPush.register(ctx, UP_INSTANCE, null, null); // arrives in onUnifiedPushEndpoint
                    }
                    return;
                }
                body.put("service", "unifiedpush").put("endpoint", endpoint);
            } else {
                unregister(ctx);
                return;
            }
        } catch (JSONException e) {
            return;
        }
        String signature = Hex.toHexString(userId) + " " + deviceId(ctx) + " " + body;
        if (signature.equals(prefs(ctx).getString("registered", null))) return;
        String path = "/v1/users/" + Hex.toHexString(userId) + "/devices/" + deviceId(ctx);
        if (send(ctx, "PUT", path, body.toString(), userId, keyPair) == 204) {
            prefs(ctx).edit().putString("registered", signature).apply();
        }
    }

    /** Removes this phone from the relay (Off, log out, account deletion). Call before the credentials are cleared. */
    @WorkerThread
    public static synchronized void unregister(@NonNull Context ctx) {
        if (prefs(ctx).getString("registered", null) == null) return;
        Prefs p = Prefs.get(ctx);
        byte[] userId = p.getUserId();
        KeyPair keyPair = p.getKeyPair();
        if (userId == null || keyPair == null) return;
        String path = "/v1/users/" + Hex.toHexString(userId) + "/devices/" + deviceId(ctx);
        int status = send(ctx, "DELETE", path, null, userId, keyPair);
        if (status == 204 || status == 404) {
            prefs(ctx).edit().remove("registered").apply();
        }
    }

    /** Forget this phone's relay state entirely (after log out). The device ID is kept. */
    @AnyThread
    public static void clear(@NonNull Context ctx) {
        prefs(ctx).edit().remove("registered").remove("fcmToken").remove("upEndpoint").apply();
    }

    @NonNull
    private static String deviceId(@NonNull Context ctx) {
        String id = prefs(ctx).getString("deviceId", null);
        if (id == null) {
            byte[] b = new byte[16];
            new SecureRandom().nextBytes(b);
            id = Hex.toHexString(b);
            prefs(ctx).edit().putString("deviceId", id).apply();
        }
        return id;
    }

    // endregion

    // region Waking friends

    /** Which outgoing messages should wake the recipient's phone, and how (same as the iPhone app). */
    @Nullable @AnyThread
    public static String wakeKind(@Nullable CommType type) {
        if (type == null) return null;
        switch (type) {
            case LocationUpdateRequest: return "live-request";
            case FriendRequest:
            case LocationSharingGrant:
            case TemporarySharingGrant:
            case TemporarySharingStop:
            case InviteRedemption: return "message";
            default: return null;
        }
    }

    /**
     * Asks the relay to wake a friend's phones after a message reached their Zood inbox. Best effort: the message is
     * already safe in Zood. With delivery Off this phone never contacts the relay, so it doesn't wake others either.
     */
    @AnyThread
    public static void wake(@NonNull Context ctx, @NonNull byte[] recipientId, @NonNull String kind, @Nullable EncryptedData envelope) {
        if (delivery(ctx).equals(OFF)) return;
        App.runInBackground(() -> {
            Prefs p = Prefs.get(ctx);
            byte[] userId = p.getUserId();
            KeyPair keyPair = p.getKeyPair();
            if (userId == null || keyPair == null) return;
            try {
                JSONObject body = new JSONObject().put("kind", kind);
                if (envelope != null && kind.equals("message")) {
                    body.put("envelope", new JSONObject()
                            .put("cipherText", Base64.encodeToString(envelope.cipherText, Base64.NO_WRAP))
                            .put("nonce", Base64.encodeToString(envelope.nonce, Base64.NO_WRAP))
                            .put("sentDate", System.currentTimeMillis() / 1000));
                }
                send(ctx, "POST", "/v1/users/" + Hex.toHexString(recipientId) + "/wake", body.toString(), userId, keyPair);
            } catch (JSONException ignored) {
            }
        });
    }

    // endregion

    // region Signed requests

    @WorkerThread
    private static int send(@NonNull Context ctx, @NonNull String method, @NonNull String path, @Nullable String json,
                            @NonNull byte[] userId, @NonNull KeyPair keyPair) {
        try {
            byte[] relayKey = relayPublicKey(ctx);
            byte[] body = json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8);
            Request.Builder b = new Request.Builder().url(BASE_URL + path)
                    .header("X-Amidst-User", Hex.toHexString(userId))
                    .header("X-Amidst-Proof", proof(method, path, body, relayKey, keyPair));
            if (method.equals("PUT") || method.equals("DELETE")) {
                // The relay's host only hands GET and POST to PHP, so PUT and DELETE travel as POST with an override
                // header. The proof still signs the real method, so the header can't turn one request into another.
                b.header("X-HTTP-Method-Override", method)
                        .post(json == null ? RequestBody.create(null, new byte[0]) : RequestBody.create(JSON, body));
            } else {
                b.method(method, json == null ? null : RequestBody.create(JSON, body));
            }
            try (Response r = http.newCall(b.build()).execute()) {
                if (r.code() == 401) prefs(ctx).edit().remove("relayKeyAt").apply(); // refetch the relay key next time
                return r.code();
            }
        } catch (IOException | RuntimeException e) {
            L.w("push relay " + method + " failed: " + e.getClass().getSimpleName());
            return 0;
        }
    }

    @WorkerThread @NonNull
    private static byte[] relayPublicKey(@NonNull Context ctx) throws IOException {
        SharedPreferences sp = prefs(ctx);
        String cached = sp.getString("relayKey", null);
        if (cached != null && System.currentTimeMillis() - sp.getLong("relayKeyAt", 0) < 7 * 86_400_000L) {
            return Base64.decode(cached, Base64.NO_WRAP);
        }
        try (Response r = http.newCall(new Request.Builder().url(BASE_URL + "/v1/relay").build()).execute()) {
            if (r.code() != 200 || r.body() == null) throw new IOException("relay key " + r.code());
            String key = new JSONObject(r.body().string()).getString("publicKey");
            if (Base64.decode(key, Base64.NO_WRAP).length != 32) throw new IOException("bad relay key");
            sp.edit().putString("relayKey", key).putLong("relayKeyAt", System.currentTimeMillis()).apply();
            return Base64.decode(key, Base64.NO_WRAP);
        } catch (JSONException e) {
            throw new IOException("bad relay info");
        }
    }

    /** crypto_box of "METHOD path unix-seconds base64(sha256(body)) base64(16 random bytes)" to the relay's key. */
    @NonNull
    private static String proof(@NonNull String method, @NonNull String path, @NonNull byte[] body, @NonNull byte[] relayKey,
                                @NonNull KeyPair keyPair) throws IOException {
        try {
            byte[] requestId = new byte[16];
            new SecureRandom().nextBytes(requestId);
            String statement = method + " " + path + " " + (System.currentTimeMillis() / 1000) + " "
                    + Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(body), Base64.NO_WRAP) + " "
                    + Base64.encodeToString(requestId, Base64.NO_WRAP);
            EncryptedData boxed = Sodium.publicKeyEncrypt(statement.getBytes(StandardCharsets.UTF_8), relayKey, keyPair.secretKey);
            if (boxed == null) throw new IOException("could not sign the request");
            return Base64.encodeToString(boxed.nonce, Base64.NO_WRAP) + "." + Base64.encodeToString(boxed.cipherText, Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    // endregion
}
