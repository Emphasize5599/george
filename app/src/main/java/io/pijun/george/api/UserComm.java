package io.pijun.george.api;

import android.location.Location;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.lang.annotation.Retention;
import java.util.Arrays;
import java.util.Objects;

import androidx.annotation.CheckResult;
import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringDef;
import io.pijun.george.Constants;
import io.pijun.george.L;
import io.pijun.george.database.MovementType;
import xyz.zood.george.service.LiveRequestService;

import static java.lang.annotation.RetentionPolicy.SOURCE;

public class UserComm {

    public CommType type;
    @Nullable public String nickname;
    public byte[] dropBox;

    public byte[] avatar;

    // location_info
    public double latitude;
    public double longitude;
    public long time;
    @Nullable
    public Float accuracy;
    @Nullable public Float speed;
    @Nullable public Float bearing;
    @Nullable public String movement;
    @Nullable public Integer batteryLevel;
    @Nullable public Boolean batteryCharging;
    @Nullable public Boolean locationEnabled;
    @Nullable public Long temporaryEndsAt;
    @Nullable public Long temporaryVisibleUntil;

    // location_update_request_received
    @LocationUpdateRequestAction public String locationUpdateRequestAction;

    // debug
    public String debugData;

    // for device_info comm type
    @SuppressWarnings("WeakerAccess")
    public DeviceInfo deviceInfo;

    // Fork extension (Family Locator): which platform sent this, and whether it holds a live socket so it can
    // answer location update requests. Stock Zood ignores unknown fields, so these are safe to send to anyone.
    public static final String PLATFORM_ANDROID = "android";
    public static final String PLATFORM_IOS = "ios";
    @Nullable public String platform;
    @Nullable public Boolean liveRequests;
    @Nullable public byte[] replyToBox;
    @Nullable public Boolean friendRemoved;
    /** Set on a one-time invite. The inviter redeems it instead of showing a friend request. */
    @Nullable public byte[] inviteToken;
    @Nullable public Boolean inviteAccepted;

    @Retention(SOURCE)
    @StringDef({
            LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON,
            LOCATION_UPDATE_REQUEST_ACTION_STARTING,
            LOCATION_UPDATE_REQUEST_ACTION_FINISHED
    })
    public @interface LocationUpdateRequestAction {}
    public static final String LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON = "too_soon";
    public static final String LOCATION_UPDATE_REQUEST_ACTION_STARTING = "starting";
    public static final String LOCATION_UPDATE_REQUEST_ACTION_FINISHED = "finished";

    private UserComm() {}

    public static UserComm newTemporaryShare(CommType type, byte[] box, long start,
                                             @Nullable Long end, @Nullable Long visibleUntil) {
        UserComm comm = new UserComm();
        comm.type = type;
        comm.dropBox = box;
        comm.time = start;
        comm.temporaryEndsAt = end;
        comm.temporaryVisibleUntil = visibleUntil;
        return comm;
    }

    public static boolean locationEnabled() {
        var context = io.pijun.george.App.getApp();
        var manager = context.getSystemService(android.location.LocationManager.class);
        return manager != null && androidx.core.location.LocationManagerCompat.isLocationEnabled(manager)
                && xyz.zood.george.Permissions.checkForegroundLocationPermission(context);
    }

    private static boolean canAnswerLocationRequests() {
        return (LiveRequestService.isRunning() || io.pijun.george.App.isInForeground)
                && xyz.zood.george.Permissions.checkForegroundLocationPermission(io.pijun.george.App.getApp());
    }

    public static UserComm newNicknameUpdate() {
        UserComm comm = new UserComm();
        comm.type = CommType.NicknameUpdate;
        comm.nickname = xyz.zood.george.Nicknames.own();
        if (comm.nickname == null) {
            comm.nickname = "";
        }
        return comm;
    }

    @NonNull
    @CheckResult
    public static UserComm newAvatarRequest() {
        UserComm c = new UserComm();
        c.type = CommType.AvatarRequest;
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newAvatarUpdate(@NonNull byte[] avatarData) {
        UserComm c = new UserComm();
        c.type = CommType.AvatarUpdate;
        c.avatar = avatarData;
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newDebug(@NonNull String data) {
        UserComm c = new UserComm();
        c.type = CommType.Debug;
        c.debugData = data;
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newDeviceInfo(@NonNull DeviceInfo deviceInfo) {
        UserComm c = new UserComm();
        c.type = CommType.DeviceInfo;
        c.deviceInfo = deviceInfo;
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newLocationSharingGrant(@NonNull byte[] boxId) {
        return newLocationSharingGrant(boxId, null);
    }

    @NonNull @CheckResult
    public static UserComm newLocationSharingGrant(@NonNull byte[] boxId, @Nullable byte[] replyToBox) {
        return newLocationSharingGrant(boxId, replyToBox, null);
    }

    @NonNull @CheckResult
    public static UserComm newLocationSharingGrant(@NonNull byte[] boxId, @Nullable byte[] replyToBox,
                                                   @Nullable byte[] inviteToken) {
        UserComm c = new UserComm();
        c.type = CommType.LocationSharingGrant;
        c.dropBox = boxId;
        c.replyToBox = replyToBox;
        if (inviteToken != null && inviteToken.length == Constants.DROP_BOX_ID_LENGTH) c.inviteToken = inviteToken;
        c.time = System.currentTimeMillis();
        return c;
    }

    public boolean repliesToSharingOffer(@Nullable byte[] boxId) {
        return type == CommType.LocationSharingGrant && replyToBox != null
                && replyToBox.length == Constants.DROP_BOX_ID_LENGTH && java.util.Arrays.equals(replyToBox, boxId);
    }

    @NonNull @CheckResult
    public static UserComm newLocationSharingRevocation() {
        UserComm c = new UserComm();
        c.type = CommType.LocationSharingRevocation;
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newFriendRequest(@Nullable byte[] avatar) {
        return newFriendRequest(avatar, null);
    }

    @NonNull @CheckResult
    public static UserComm newFriendRequest(@Nullable byte[] avatar, @Nullable byte[] inviteToken) {
        UserComm comm = new UserComm();
        comm.type = CommType.FriendRequest;
        comm.avatar = avatar;
        if (inviteToken != null && inviteToken.length == Constants.DROP_BOX_ID_LENGTH) comm.inviteToken = inviteToken;
        return comm;
    }

    @NonNull @CheckResult
    public static UserComm newFriendRemoval() {
        UserComm comm = newLocationSharingRevocation();
        comm.friendRemoved = true;
        return comm;
    }

    @NonNull @CheckResult
    public static UserComm newLocationUpdateRequest() {
        UserComm c = new UserComm();
        c.type = CommType.LocationUpdateRequest;
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newLocationUpdateRequestReceived(@LocationUpdateRequestAction String action) {
        UserComm c = new UserComm();
        c.type = CommType.LocationUpdateRequestReceived;
        c.locationUpdateRequestAction = action;
        c.platform = PLATFORM_ANDROID;
        c.liveRequests = canAnswerLocationRequests();
        return c;
    }

    @NonNull @CheckResult
    public static UserComm newLocationInfo(@NonNull Location l, @Nullable MovementType movement, @IntRange(from=0, to=100) Integer batteryLevel, @NonNull Boolean batteryCharging) {
        UserComm c = new UserComm();
        c.type = CommType.LocationInfo;
        c.locationEnabled = true;
        c.latitude = l.getLatitude();
        c.longitude = l.getLongitude();
        c.time = l.getTime();
        if (l.hasAccuracy()) {
            c.accuracy = l.getAccuracy();
        }
        if (l.hasSpeed()) {
            c.speed = l.getSpeed();
        }
        if (l.hasBearing() && l.getBearing() != 0.0f) {
            c.bearing = l.getBearing();
        }
        c.movement = movement == null ? null : movement.val;
        c.batteryLevel = batteryLevel;
        c.batteryCharging = batteryCharging;
        c.platform = PLATFORM_ANDROID;
        c.liveRequests = canAnswerLocationRequests();

        return c;
    }

    public static UserComm newScream() {
        UserComm c = new UserComm();
        c.type = CommType.Scream;

        return c;
    }

    @NonNull @CheckResult
    public static UserComm newDeviceStatusRequest() {
        UserComm c = new UserComm();
        c.type = CommType.DeviceStatusRequest;
        return c;
    }

    /** Our current ability to answer location requests, for a friend who asked. */
    @NonNull @CheckResult
    public static UserComm newDeviceStatus() {
        UserComm c = new UserComm();
        c.type = CommType.DeviceStatus;
        c.locationEnabled = locationEnabled();
        c.platform = PLATFORM_ANDROID;
        c.liveRequests = canAnswerLocationRequests();
        return c;
    }

    public static UserComm newScreamBegan() {
        UserComm c = new UserComm();
        c.type = CommType.ScreamBegan;

        return c;
    }

    public static UserComm newInviteRedemption(byte[] token, @Nullable Boolean accepted) {
        UserComm comm = new UserComm();
        comm.type = CommType.InviteRedemption;
        comm.inviteToken = token;
        comm.inviteAccepted = accepted;
        return comm;
    }

    @SuppressWarnings({"RedundantIfStatement", "BooleanMethodIsAlwaysInverted"})
    public boolean isValid() {
        if (type == null) {
            return false;
        }
        switch (type) {
            case TemporarySharingGrant:
                return dropBox != null && dropBox.length == Constants.DROP_BOX_ID_LENGTH && time > 0
                        && temporaryEndsAt != null && temporaryEndsAt > time
                        && temporaryVisibleUntil != null && temporaryVisibleUntil >= temporaryEndsAt;
            case TemporarySharingStop:
                return dropBox != null && dropBox.length == Constants.DROP_BOX_ID_LENGTH && time > 0;
            case InviteRedemption:
                return inviteToken != null && inviteToken.length == Constants.USER_ID_LENGTH
                        && dropBox == null && replyToBox == null;
            case FriendRequest:
                return dropBox == null && replyToBox == null;
            case AvatarRequest:
                return true;
            case AvatarUpdate:
                if (avatar == null) {
                    return false;
                }
                return true;
            case BrowseDevices:
                return true;
            case Debug:
                if (debugData == null) {
                    return false;
                }
                return true;
            case DeviceInfo:
                if (deviceInfo == null) {
                    return false;
                }
                return true;
            case LocationSharingGrant:
                //noinspection RedundantIfStatement
                if (dropBox == null || dropBox.length != Constants.DROP_BOX_ID_LENGTH) {
                    return false;
                }
                return true;
            case LocationSharingRevocation:
                return true;
            case LocationInfo:
                if (latitude < -90 || latitude > 90) {
                    return false;
                }
                if (longitude < -180 || longitude > 180) {
                    return false;
                }
                if (time <= 0) {
                    return false;
                }
                if (batteryLevel != null) {
                    if (batteryLevel < -1 || batteryLevel > 100) {
                        return false;
                    }
                }
                return true;
            case LocationUpdateRequest:
                return true;
            case LocationUpdateRequestReceived:
                if (locationUpdateRequestAction == null) {
                    return false;
                }
                if (!locationUpdateRequestAction.equals(LOCATION_UPDATE_REQUEST_ACTION_STARTING) &&
                        !locationUpdateRequestAction.equals(LOCATION_UPDATE_REQUEST_ACTION_TOO_SOON) &&
                        !locationUpdateRequestAction.equals(LOCATION_UPDATE_REQUEST_ACTION_FINISHED)) {
                    return false;
                }
                return true;
            case Scream:
                return true;
            case ScreamBegan:
                return true;
            case NicknameUpdate:
                return nickname != null;
            case DeviceStatusRequest:
                return true;
            case DeviceStatus:
                return true;
            default:
                L.i("encountered unknown commtype. probably from a different client version");
                return false;
        }
    }

    @CheckResult
    public static UserComm fromJSON(byte[] bytes) {
        InputStreamReader isr = new InputStreamReader(new ByteArrayInputStream(bytes));
        return OscarClient.sGson.fromJson(isr, UserComm.class);
    }

    @CheckResult
    @NonNull
    public byte[] toJSON() {
        // Piggyback profile changes on encrypted traffic so dormant clients catch up on their next update.
        nickname = xyz.zood.george.Nicknames.own();
        if (nickname == null) {
            nickname = "";
        }
        String s = OscarClient.sGson.toJson(this);
        return s.getBytes(Constants.utf8);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        UserComm userComm = (UserComm) o;
        return Double.compare(userComm.latitude, latitude) == 0 &&
                Double.compare(userComm.longitude, longitude) == 0 &&
                time == userComm.time &&
                type == userComm.type &&
                Arrays.equals(dropBox, userComm.dropBox) &&
                Arrays.equals(avatar, userComm.avatar) &&
                Objects.equals(accuracy, userComm.accuracy) &&
                Objects.equals(speed, userComm.speed) &&
                Objects.equals(bearing, userComm.bearing) &&
                Objects.equals(movement, userComm.movement) &&
                Objects.equals(batteryLevel, userComm.batteryLevel) &&
                Objects.equals(batteryCharging, userComm.batteryCharging) &&
                Objects.equals(locationUpdateRequestAction, userComm.locationUpdateRequestAction) &&
                Objects.equals(debugData, userComm.debugData);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(type, latitude, longitude, time, accuracy, speed, bearing, movement, batteryLevel, batteryCharging, locationUpdateRequestAction, debugData, deviceInfo);
        result = 31 * result + Arrays.hashCode(dropBox);
        result = 31 * result + Arrays.hashCode(avatar);
        return result;
    }
}
