package xyz.zood.george;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.Arrays;
import java.util.Date;

import io.pijun.george.App;

/**
 * Every notification Amidst posts about a friend. Each one names the person (their nickname if we know one,
 * otherwise their @username) and says exactly what happened, so nothing reads like a generic "new activity".
 * Keep this list in step with the events Amidst handles: see "Notifications" in AGENTS.md, and the iOS
 * counterpart in Shared/FriendNotificationText.swift.
 */
public final class FriendNotifications {
    static final String OPEN_REQUESTS = "amidst.open_friend_requests";
    public static final String REQUESTS_CHANNEL = "friend_requests";
    static final String ACTIVITY_CHANNEL = "friend_activity";
    static final String BATTERY_CHANNEL = "friend_low_battery";

    /** One notification per person and kind of event: a newer event of the same kind replaces the older one. */
    private static final String TAG_REQUEST = "friend_request";
    private static final String TAG_SHARING = "friend_sharing";
    private static final String TAG_TEMPORARY = "friend_temporary_share";
    private static final String TAG_INVITE = "friend_invite";
    private static final String TAG_BATTERY = "friend_low_battery";
    private static final String GROUP = "amidst.friends";

    private FriendNotifications() {}

    public static void createChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(REQUESTS_CHANNEL,
                context.getString(R.string.friend_request_alerts), NotificationManager.IMPORTANCE_DEFAULT));
        manager.createNotificationChannel(new NotificationChannel(ACTIVITY_CHANNEL,
                context.getString(R.string.friend_activity_alerts), NotificationManager.IMPORTANCE_DEFAULT));
        manager.createNotificationChannel(new NotificationChannel(BATTERY_CHANNEL,
                context.getString(R.string.low_battery_alerts), NotificationManager.IMPORTANCE_DEFAULT));
    }

    /** A stranger asked to connect, with or without sharing their location. */
    static void friendRequest(Context context, byte[] userId, String name, boolean includesLocation) {
        post(context, REQUESTS_CHANNEL, TAG_REQUEST, userId, name,
                context.getString(includesLocation ? R.string.notify_request_with_location : R.string.notify_request),
                true);
    }

    /** A friend started sharing their location with us, including accepting our request. */
    static void sharingStarted(Context context, byte[] userId, String name) {
        post(context, ACTIVITY_CHANNEL, TAG_SHARING, userId, name,
                context.getString(R.string.notify_sharing_started), false);
    }

    /** Someone used one of our invite links and is now a friend. */
    static void inviteAccepted(Context context, byte[] userId, String name) {
        post(context, ACTIVITY_CHANNEL, TAG_INVITE, userId, name,
                context.getString(R.string.notify_invite_used), false);
    }

    static void temporaryShareStarted(Context context, byte[] userId, String name, long endsAt) {
        String until = DateFormat.getTimeFormat(context).format(new Date(endsAt));
        post(context, ACTIVITY_CHANNEL, TAG_TEMPORARY, userId, name,
                context.getString(R.string.notify_temporary_started, until), false);
    }

    static void temporaryShareStopped(Context context, byte[] userId, String name) {
        post(context, ACTIVITY_CHANNEL, TAG_TEMPORARY, userId, name,
                context.getString(R.string.notify_temporary_stopped), false);
    }

    static void lowBattery(Context context, byte[] userId, String name, int level) {
        post(context, BATTERY_CHANNEL, TAG_BATTERY, userId, context.getString(R.string.low_battery_alerts),
                context.getString(R.string.notify_low_battery, name, level), false);
    }

    /** Removes request notifications once nothing is pending (approved, denied, or signed out). */
    public static void clearRequests(Context context) {
        cancel(context, TAG_REQUEST);
    }

    /** Removes everything this class posted, for sign-out. */
    public static void clearAll(Context context) {
        for (String tag : new String[]{TAG_REQUEST, TAG_SHARING, TAG_TEMPORARY, TAG_INVITE, TAG_BATTERY}) {
            cancel(context, tag);
        }
    }

    private static void cancel(Context context, String tag) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (StatusBarNotification posted : manager.getActiveNotifications()) {
            if (tag.equals(posted.getTag())) manager.cancel(posted.getTag(), posted.getId());
        }
    }

    private static void post(Context context, String channel, String tag, byte[] userId, String title, String text,
                             boolean openRequests) {
        if (App.isInForeground) return; // the map and requests list already show it
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        createChannels(context);
        int id = Arrays.hashCode(userId);
        Intent intent = MainActivity.newIntent(context)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (openRequests) intent.putExtra(OPEN_REQUESTS, true);
        PendingIntent open = PendingIntent.getActivity(context, (tag + id).hashCode(), intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        var notification = new NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_position_service)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setGroup(GROUP)
                // Names stay off a locked screen unless the user allows sensitive content there.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(new NotificationCompat.Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_position_service)
                        .setContentTitle(context.getString(R.string.app_name))
                        .setContentText(context.getString(publicText(tag)))
                        .build())
                .setContentIntent(open)
                .setAutoCancel(true);
        context.getSystemService(NotificationManager.class).notify(tag, id, notification.build());
    }

    @StringRes
    private static int publicText(@NonNull String tag) {
        switch (tag) {
            case TAG_REQUEST: return R.string.notify_public_request;
            case TAG_BATTERY: return R.string.notify_public_battery;
            default: return R.string.notify_public_activity;
        }
    }
}
