package xyz.zood.george;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import io.pijun.george.App;

/** Presents one private notification for the pending inbox. */
public final class RequestNotifications {
    static final String OPEN_REQUESTS = "amidst.open_friend_requests";
    public static final String CHANNEL_ID = "friend_requests";
    private static final int NOTIFICATION_ID = 7601;

    private RequestNotifications() {}

    public static void createChannel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.friend_request_alerts), NotificationManager.IMPORTANCE_DEFAULT));
    }

    static void show(Context context) {
        if (App.isInForeground) return;
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        createChannel(context);
        Intent intent = MainActivity.newIntent(context)
                .putExtra(OPEN_REQUESTS, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, NOTIFICATION_ID, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_position_service)
                .setContentTitle(context.getString(R.string.friend_request_alerts))
                .setContentText(context.getString(R.string.friend_request_notification_text))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true);
        context.getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification.build());
    }

    public static void clear(Context context) {
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
    }
}
