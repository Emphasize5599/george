package xyz.zood.george;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PointF;
import android.location.Location;
import android.os.Bundle;

import androidx.lifecycle.DefaultLifecycleObserver;

import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapView;

import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;

/** Map and marker operations shared by the two Android renderers. */
interface FriendMap extends DefaultLifecycleObserver {
    /** Play builds return Google Maps. The GitHub flavor's stub returns null, and this uses MapLibre. */
    static FriendMap create(MapView placeholder) {
        FriendMap google = GoogleFriendMap.createIfConfigured(placeholder);
        return google == null ? new LibreFriendMap(placeholder) : google;
    }

    interface Listener {
        void onReady();
        void onCameraChanged();
        void onPan();
        void onMapTapped();
        void onMarkerTapped(long friendId);
    }

    interface Pin {
        long getFriendId();
        LatLng getLatLng();
        FriendLocation getLocation();
        void onAvatarUpdated(Bitmap icon);
        void updateLocation(FriendLocation location);
        void setErrorCircleVisible(boolean visible);
    }

    void start(Bundle state, Listener listener);
    void onLowMemory();
    void saveState(Bundle state);
    boolean isReady();
    CameraPosition getCameraPosition();

    /** Width of the map world, in view pixels, at zoom zero. */
    double worldWidthAtZoomZero();

    default double preferredTilt() { return 0; }

    /** Camera target south of a pin so it sits in the unobstructed area above the card. */
    default LatLng targetAboveCard(LatLng pin, double zoom, double liftPixels) {
        double worldWidth = worldWidthAtZoomZero() * Math.pow(2, zoom);
        double latitude = Math.toRadians(Math.max(-85.051129, Math.min(85.051129, pin.getLatitude())));
        double mercator = Math.log(Math.tan(Math.PI / 4 + latitude / 2));
        mercator = Math.max(-Math.PI, mercator - liftPixels * 2 * Math.PI / worldWidth);
        double targetLatitude = Math.toDegrees(Math.atan(Math.sinh(mercator)));
        return new LatLng(targetLatitude, pin.getLongitude());
    }
    PointF screenPoint(LatLng coordinate);
    void moveCameraBy(float dx, float dy);

    default void alignPin(LatLng pin, float x, float y) {
        PointF current = screenPoint(pin);
        float dx = current.x - x;
        float dy = current.y - y;
        if (Math.hypot(dx, dy) > 2) moveCameraBy(dx, dy);
    }

    void moveCamera(CameraPosition position);
    void animateCamera(CameraPosition position, Runnable finished);

    default void animateCamera(CameraPosition position) {
        animateCamera(position, null);
    }

    default void animateCenter(LatLng center) {
        animateCamera(new CameraPosition.Builder(getCameraPosition()).target(center).build());
    }

    Pin get(long friendId);
    void put(Context context, Bitmap icon, FriendRecord friend, FriendLocation location);
    void removeFriend(long friendId);
    void setSelected(long friendId);
    void hideErrorCircle();
    LatLng myLocation();
    void updateMyLocation(Context context, Location location);
}
