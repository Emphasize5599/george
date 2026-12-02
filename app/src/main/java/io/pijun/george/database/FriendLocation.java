package io.pijun.george.database;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class FriendLocation {

    public final long friendId;
    public final double latitude;
    public final double longitude;
    public final long time;
    public final Float accuracy;
    public final Float speed;
    // The person's bearing, in degrees
    public final Float bearing;
    public final MovementType movement;
    public final Integer batteryLevel;
    public final Boolean batteryCharging;

    FriendLocation(long id, double lat, double lng, long time, Float accuracy, Float speed, Float bearing, MovementType movement, Integer batteryLevel, @Nullable Boolean batteryCharging) {
        this.friendId = id;
        this.latitude = lat;
        this.longitude = lng;
        this.time = time;
        this.accuracy = accuracy;
        this.speed = speed;
        this.bearing = bearing;
        this.movement = movement;
        this.batteryLevel = batteryLevel;
        this.batteryCharging = batteryCharging;
    }

    public static FriendLocation fromComm(long friendId, io.pijun.george.api.UserComm fix) {
        return new FriendLocation(friendId, fix.latitude, fix.longitude, fix.time, fix.accuracy,
                fix.speed, fix.bearing, MovementType.get(fix.movement), fix.batteryLevel, fix.batteryCharging);
    }

    public static final long RECENT_LOCATION_MS = 30 * 60_000L;

    public boolean isRecentlyReportedLowBattery(long now) {
        return batteryLevel != null && batteryLevel >= 0 && batteryLevel <= 20
                && Boolean.FALSE.equals(batteryCharging)
                && time >= now - RECENT_LOCATION_MS && time <= now + 60_000L;
    }

    public float getAccuracyRadiusInPixels(double zoomLevel) {
        // https://groups.google.com/g/google-maps-js-api-v3/c/hDRO4oHVSeM/m/osOYQYXg2oUJ
        double metersPerPixel = 156543.03392 * Math.cos(latitude * Math.PI / 180) / Math.pow(2, zoomLevel);
        return (float) (accuracy / metersPerPixel);
    }

    @Override
    @NonNull
    public String toString() {
        return "FriendLocation{" +
                "friendId=" + friendId +
                ", latitude=" + latitude +
                ", longitude=" + longitude +
                ", time=" + time +
                ", accuracy=" + accuracy +
                ", speed=" + speed +
                ", bearing=" + bearing +
                ", movement='" + movement + '\'' +
                ", batteryLevel=" + batteryLevel +
                ", batteryCharging=" + batteryCharging +
                '}';
    }

}
