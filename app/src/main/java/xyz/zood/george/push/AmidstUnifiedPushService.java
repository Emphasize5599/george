package xyz.zood.george.push;

import androidx.annotation.NonNull;

import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.PushService;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;

import io.pijun.george.L;

/** UnifiedPush (libre push through a distributor such as ntfy). Used by both the GitHub and Play builds. */
public class AmidstUnifiedPushService extends PushService {

    @Override
    public void onNewEndpoint(@NonNull PushEndpoint endpoint, @NonNull String instance) {
        PushRelay.onUnifiedPushEndpoint(this, endpoint.getUrl());
    }

    @Override
    public void onMessage(@NonNull PushMessage message, @NonNull String instance) {
        PushMessages.handleJson(this, message.getContent());
    }

    @Override
    public void onRegistrationFailed(@NonNull FailedReason reason, @NonNull String instance) {
        L.w("UnifiedPush registration failed: " + reason);
    }

    @Override
    public void onUnregistered(@NonNull String instance) {
        PushRelay.onUnifiedPushEndpoint(this, null);
    }
}
