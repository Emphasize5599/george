package xyz.zood.george;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.LocationManager;

import androidx.core.location.LocationManagerCompat;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.CopyOnWriteArraySet;

import io.pijun.george.App;
import io.pijun.george.Constants;
import io.pijun.george.Hex;
import io.pijun.george.LocationUtils;
import io.pijun.george.Prefs;
import io.pijun.george.Sodium;
import io.pijun.george.api.CommType;
import io.pijun.george.api.OscarClient;
import io.pijun.george.api.UserComm;
import io.pijun.george.crypto.EncryptedData;
import io.pijun.george.database.DB;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;

public final class TemporaryFriendShares {
    public static final long DAY = 86_400_000L;
    private static final CopyOnWriteArraySet<Runnable> listeners = new CopyOnWriteArraySet<>();

    private TemporaryFriendShares() {}

    public static final class Share {
        public final byte[] box;
        public final long start;
        public final long end;
        public final long visibleUntil;
        private final boolean stopped;
        private final UserComm fix;

        Share(byte[] box, long start, long end, long visibleUntil, boolean stopped, UserComm fix) {
            this.box = box;
            this.start = start;
            this.end = end;
            this.visibleUntil = visibleUntil;
            this.stopped = stopped;
            this.fix = fix;
        }

        public boolean hasLocation() { return fix != null; }
        public boolean visible(long now) { return !stopped && now < visibleUntil; }
        public boolean live(long now) { return visible(now) && now < end; }
    }

    private static SharedPreferences storage() {
        Context context = App.getApp();
        byte[] account = Prefs.get(context).getUserId();
        return account == null ? null : context.getSharedPreferences(
                "temporary_shares_" + Hex.toHexString(account), Context.MODE_PRIVATE);
    }

    private static String key(FriendRecord friend, boolean outgoing) {
        return (outgoing ? "out." : "in.") + Hex.toHexString(friend.user.userId);
    }

    public static Share get(FriendRecord friend, boolean outgoing) {
        SharedPreferences storage = storage();
        if (storage == null) return null;
        String value = storage.getString(key(friend, outgoing), null);
        return OscarClient.sGson.fromJson(value, Share.class);
    }

    private static void save(SharedPreferences storage, FriendRecord friend, boolean outgoing, Share share) {
        storage.edit().putString(key(friend, outgoing), OscarClient.sGson.toJson(share)).apply();
        for (Runnable listener : listeners) App.runOnUiThread(listener::run);
    }

    public static void addListener(Runnable listener) { listeners.add(listener); }
    public static void removeListener(Runnable listener) { listeners.remove(listener); }

    public static synchronized boolean start(FriendRecord friend, long end, long retention) {
        Context context = App.getApp();
        String token = Prefs.get(context).getAccessToken();
        var keys = Prefs.get(context).getKeyPair();
        SharedPreferences storage = storage();
        long now = System.currentTimeMillis();
        FriendRecord current = DB.get().getFriendById(friend.id);
        Share previous = get(friend, true);
        if (token == null || keys == null || storage == null || current == null || current.sendingBoxId != null
                || !Arrays.equals(friend.user.userId, current.user.userId)
                || previous != null && (previous.visible(now) || previous.stopped)
                || FriendRequests.isBlocked(friend.user.userId) || end <= now || retention < 0
                || !UserComm.locationEnabled()) return false;

        byte[] box = new byte[Constants.DROP_BOX_ID_LENGTH];
        new SecureRandom().nextBytes(box);
        Share share = new Share(box, now, end, end + retention, false, null);
        UserComm grant = UserComm.newTemporaryShare(CommType.TemporarySharingGrant, box, now, end, end + retention);
        if (OscarClient.immediatelySendMessage(friend.user, token, keys, grant, true, false) != null
                || storage != storage()) return false;
        current = DB.get().getFriendById(friend.id);
        if (current == null || current.sendingBoxId != null || FriendRequests.isBlocked(friend.user.userId)) {
            sendStop(friend, share, token, keys);
            return false;
        }
        save(storage, friend, true, share);

        LocationManager manager = context.getSystemService(LocationManager.class);
        if (manager != null && LocationManagerCompat.isLocationEnabled(manager)) {
            String provider = LocationUtils.getBestProvider(manager);
            if (provider != null) {
                try {
                    LocationManagerCompat.getCurrentLocation(manager, provider, (android.os.CancellationSignal) null, App.getExecutor(), location -> {
                        if (location != null) LocationUtils.upload(location);
                    });
                } catch (SecurityException | IllegalArgumentException ignored) {
                    // The next normal location update can still be uploaded if permission is restored.
                }
            }
        }
        return true;
    }

    public static synchronized void stop(FriendRecord friend, Share expected, boolean endingLiveShare) {
        SharedPreferences storage = storage();
        Share share = get(friend, true);
        long now = System.currentTimeMillis();
        if (storage == null || share == null || !share.visible(now)
                || !Arrays.equals(share.box, expected.box) || share.live(now) != endingLiveShare) return;
        save(storage, friend, true, new Share(share.box, share.start, share.end, share.visibleUntil, true, null));
        retryStop(friend);
    }

    private static synchronized void retryStop(FriendRecord friend) {
        SharedPreferences storage = storage();
        Share share = get(friend, true);
        if (storage == null || share == null || !share.stopped) return;
        var prefs = Prefs.get(App.getApp());
        var keys = prefs.getKeyPair();
        String token = prefs.getAccessToken();
        if (token != null && keys != null && sendStop(friend, share, token, keys)) {
            storage.edit().remove(key(friend, true)).apply();
        }
    }

    private static boolean sendStop(FriendRecord friend, Share share, String token, io.pijun.george.crypto.KeyPair keys) {
        UserComm revoke = UserComm.newTemporaryShare(CommType.TemporarySharingStop, share.box, share.start, null, null);
        return OscarClient.immediatelySendMessage(friend.user, token, keys, revoke, true, false) == null;
    }

    public static synchronized void receive(FriendRecord friend, UserComm message) {
        SharedPreferences storage = storage();
        if (storage == null || FriendRequests.isBlocked(friend.user.userId)) return;
        long now = System.currentTimeMillis();
        Share previous = get(friend, false);
        if (message.time > now + 60_000L || previous != null && message.time < previous.start) return;
        if (message.type == CommType.TemporarySharingStop) {
            if (previous != null && message.time == previous.start && !Arrays.equals(previous.box, message.dropBox)) return;
            save(storage, friend, false, new Share(message.dropBox, message.time, message.time, message.time, true, null));
            if (previous != null && !previous.stopped && previous.end > now) {
                FriendNotifications.temporaryShareStopped(App.getApp(), friend.user.userId, Nicknames.displayName(friend.user));
            }
        } else if (message.temporaryVisibleUntil > now && (previous == null || message.time > previous.start)) {
            Share share = new Share(message.dropBox, message.time, message.temporaryEndsAt, message.temporaryVisibleUntil, false, null);
            save(storage, friend, false, share);
            if (message.temporaryEndsAt > now) {
                FriendNotifications.temporaryShareStarted(App.getApp(), friend.user.userId,
                        Nicknames.displayName(friend.user), message.temporaryEndsAt);
            }
            App.runInBackground(() -> fetch(friend, share));
        }
    }

    public static void fetch(FriendRecord friend, Share share) {
        String token = Prefs.get(App.getApp()).getAccessToken();
        if (token == null || !share.visible(System.currentTimeMillis())) return;
        try {
            var response = OscarClient.newInstance(token).pickUpPackage(Hex.toHexString(share.box)).execute();
            if (response.isSuccessful() && response.body() != null) acceptPackage(friend, share.box, response.body(), token);
        } catch (IOException ignored) {
            // A later socket delivery or opening the map again can recover the latest package.
        }
    }

    public static synchronized void acceptPackage(FriendRecord friend, byte[] box, EncryptedData data, String token) {
        SharedPreferences storage = storage();
        long now = System.currentTimeMillis();
        Share share = get(friend, false);
        var prefs = Prefs.get(App.getApp());
        var keys = prefs.getKeyPair();
        if (storage == null || keys == null || !token.equals(prefs.getAccessToken()) || DB.get().getFriendById(friend.id) == null || share == null
                || !share.visible(now) || !Arrays.equals(share.box, box) || FriendRequests.isBlocked(friend.user.userId)) return;
        byte[] plain = Sodium.publicKeyDecrypt(data.cipherText, data.nonce, friend.user.publicKey, keys.secretKey);
        if (plain == null) return;
        UserComm fix;
        try {
            fix = UserComm.fromJSON(plain);
        } catch (RuntimeException invalid) {
            return;
        }
        if (fix == null || fix.type != CommType.LocationInfo || !fix.isValid() || fix.time < share.start
                || fix.time >= share.end || fix.time > now + 60_000L || !Double.isFinite(fix.latitude)
                || !Double.isFinite(fix.longitude) || share.fix != null && fix.time <= share.fix.time) return;
        save(storage, friend, false, new Share(share.box, share.start, share.end, share.visibleUntil, false, fix));
    }

    static synchronized void forget(FriendRecord friend) {
        SharedPreferences storage = storage();
        if (storage != null) storage.edit().remove(key(friend, false)).remove(key(friend, true)).apply();
    }

    public static void refresh(FriendRecord friend) {
        Share incoming = get(friend, false);
        long now = System.currentTimeMillis();
        if (incoming != null && !incoming.stopped && incoming.visibleUntil <= now && incoming.fix != null) {
            clearExpiredFix(friend, incoming);
        } else if (incoming != null && incoming.visible(now) && (incoming.live(now) || incoming.fix == null)) {
            fetch(friend, incoming);
        }
        Share outgoing = get(friend, true);
        if (outgoing != null && outgoing.stopped) retryStop(friend);
    }

    private static synchronized void clearExpiredFix(FriendRecord friend, Share expired) {
        SharedPreferences storage = storage();
        Share current = get(friend, false);
        if (storage != null && current != null && current.start == expired.start) {
            save(storage, friend, false, new Share(current.box, current.start, current.end,
                    current.visibleUntil, current.stopped, null));
        }
    }

    public static FriendLocation displayLocation(FriendRecord friend, FriendLocation regular) {
        Share share = get(friend, false);
        if (share == null || !share.visible(System.currentTimeMillis()) || share.fix == null
                || regular != null && share.fix.time <= regular.time || FriendRequests.isBlocked(friend.user.userId)) return regular;
        return FriendLocation.fromComm(friend.id, share.fix);
    }
}
