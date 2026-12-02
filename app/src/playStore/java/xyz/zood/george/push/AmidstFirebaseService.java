package xyz.zood.george.push;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Play build only: high-priority data messages from the relay (no readable content; see PushMessages). */
public class AmidstFirebaseService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        PushRelay.onGoogleToken(getApplicationContext(), token);
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        PushMessages.handle(getApplicationContext(), message.getData().get("kind"), message.getData().get("senderId"));
    }
}
