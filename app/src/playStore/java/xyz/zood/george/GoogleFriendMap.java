package xyz.zood.george;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PointF;
import android.location.Location;
import android.os.Bundle;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.GoogleMapOptions;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.Circle;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;

import java.util.HashMap;
import java.util.Map;

import io.pijun.george.Utils;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;
import io.pijun.george.view.MyLocationView;

final class GoogleFriendMap implements FriendMap {
    private static final String STATE_KEY = "amidst-google-map";
    private final MapView view;
    private boolean cameraGesture;
    private boolean myMarkerRaised;

    @Override public double preferredTilt() {
        return view.getContext().getSharedPreferences("map_camera", Context.MODE_PRIVATE)
                .getFloat("tilt", 45f);
    }
    private final Map<Long, GooglePin> friends = new HashMap<>();
    private GoogleMap map;
    private Marker myMarker;
    private Circle myAccuracy;
    private boolean destroyed;

    private GoogleFriendMap(MapView view) {
        this.view = view;
    }

    /** Always the native Google map. A Play build does not fall back to MapLibre. */
    static FriendMap createIfConfigured(org.maplibre.android.maps.MapView placeholder) {
        if (!BuildConfig.GOOGLE_MAPS_CONFIGURED) {
            throw new IllegalStateException("This Play build has no Maps SDK key, so it cannot open Google Maps.");
        }
        Context context = placeholder.getContext();
        var options = new GoogleMapOptions().compassEnabled(false).zoomControlsEnabled(false)
                .mapToolbarEnabled(false).rotateGesturesEnabled(true).tiltGesturesEnabled(true);
        MapView view = new MapView(context, options);
        var parent = (ViewGroup) placeholder.getParent();
        int index = parent.indexOfChild(placeholder);
        var params = placeholder.getLayoutParams();
        parent.removeViewAt(index);
        view.setId(placeholder.getId());
        parent.addView(view, index, params);
        placeholder.onDestroy();
        return new GoogleFriendMap(view);
    }

    @Override public void start(Bundle state, Listener listener) {
        view.onCreate(state == null ? null : state.getBundle(STATE_KEY));
        view.getMapAsync(ready -> {
            if (destroyed) return;
            map = ready;
            map.setMapColorScheme(Utils.isNightMode(view.getContext())
                    ? com.google.android.gms.maps.model.MapColorScheme.DARK
                    : com.google.android.gms.maps.model.MapColorScheme.LIGHT);
            map.setBuildingsEnabled(true);
            map.setOnCameraMoveListener(listener::onCameraChanged);
            map.setOnCameraIdleListener(() -> {
                if (cameraGesture) {
                    cameraGesture = false;
                    view.getContext().getSharedPreferences("map_camera", Context.MODE_PRIVATE)
                            .edit().putFloat("tilt", map.getCameraPosition().tilt).apply();
                }
                listener.onCameraChanged();
            });
            map.setOnCameraMoveStartedListener(reason -> {
                cameraGesture = reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE;
                if (cameraGesture) listener.onPan();
            });
            map.setOnMapClickListener(point -> listener.onMapTapped());
            map.setOnMarkerClickListener(marker -> {
                if (!(marker.getTag() instanceof Long)) return false;
                listener.onMarkerTapped((Long) marker.getTag());
                return true;
            });
            listener.onReady();
            // Retain the saved center and zoom, but use the separate 3D tilt preference.
            moveCamera(new CameraPosition.Builder(getCameraPosition()).tilt(preferredTilt()).build());
        });
    }

    @Override public void onStart(@NonNull LifecycleOwner owner) { view.onStart(); }
    @Override public void onResume(@NonNull LifecycleOwner owner) { view.onResume(); }
    @Override public void onPause(@NonNull LifecycleOwner owner) { view.onPause(); }
    @Override public void onStop(@NonNull LifecycleOwner owner) { view.onStop(); }
    @Override public void onDestroy(@NonNull LifecycleOwner owner) {
        destroyed = true;
        friends.clear();
        myMarker = null;
        myAccuracy = null;
        map = null;
        view.onDestroy();
    }
    @Override public void onLowMemory() { view.onLowMemory(); }
    @Override public void saveState(Bundle state) {
        var mapState = new Bundle();
        view.onSaveInstanceState(mapState);
        state.putBundle(STATE_KEY, mapState);
    }
    @Override public boolean isReady() { return map != null && !destroyed; }

    @Override public double worldWidthAtZoomZero() {
        return 256 * view.getResources().getDisplayMetrics().density;
    }
    @Override public CameraPosition getCameraPosition() {
        var camera = map.getCameraPosition();
        return new CameraPosition.Builder()
                .target(new LatLng(camera.target.latitude, camera.target.longitude))
                .zoom(camera.zoom).bearing(camera.bearing).tilt(camera.tilt).build();
    }

    private static com.google.android.gms.maps.model.CameraPosition googleCamera(CameraPosition camera) {
        return new com.google.android.gms.maps.model.CameraPosition(
                coordinates(camera.target.getLatitude(), camera.target.getLongitude()),
                (float) Math.max(0, camera.zoom), (float) Math.max(0, Math.min(90, camera.tilt)),
                (float) Math.max(0, camera.bearing));
    }

    @Override public PointF screenPoint(LatLng coordinate) {
        var point = map.getProjection().toScreenLocation(coordinates(coordinate.getLatitude(), coordinate.getLongitude()));
        return new PointF(point.x, point.y);
    }
    @Override public void moveCameraBy(float dx, float dy) {
        map.moveCamera(CameraUpdateFactory.scrollBy(dx, dy));
    }
    @Override public void moveCamera(CameraPosition position) {
        map.moveCamera(CameraUpdateFactory.newCameraPosition(googleCamera(position)));
    }

    @Override public void animateCamera(CameraPosition position, Runnable finished) {
        var update = CameraUpdateFactory.newCameraPosition(googleCamera(position));
        if (finished == null) map.animateCamera(update);
        else map.animateCamera(update, new GoogleMap.CancelableCallback() {
            @Override public void onCancel() { finished.run(); }
            @Override public void onFinish() { finished.run(); }
        });
    }

    @Override public Pin get(long friendId) { return friends.get(friendId); }

    @Override public void put(Context context, Bitmap icon, FriendRecord friend, FriendLocation location) {
        if (friends.containsKey(friend.id)) return;
        var point = coordinates(location.latitude, location.longitude);
        Marker marker = map.addMarker(new MarkerOptions().position(point).anchor(.5f, .5f).zIndex(1f)
                .icon(BitmapDescriptorFactory.fromBitmap(icon)));
        if (marker == null) return;
        marker.setTag(friend.id);
        Circle accuracy = map.addCircle(new CircleOptions().center(point)
                .radius(radius(location)).strokeWidth(0).fillColor(context.getColor(R.color.error_circle_fill))
                .visible(false));
        friends.put(friend.id, new GooglePin(location, marker, accuracy));
    }

    @Override public void removeFriend(long friendId) {
        var pin = friends.remove(friendId);
        if (pin == null) return;
        pin.marker.remove();
        pin.accuracy.remove();
    }

    @Override public void setSelected(long friendId) {
        myMarkerRaised = friendId == 0;
        if (myMarker != null) myMarker.setZIndex(myMarkerRaised ? 3f : 0f);
        for (var pin : friends.values()) pin.marker.setZIndex(pin.getFriendId() == friendId ? 2f : 1f);
    }

    @Override public void hideErrorCircle() {
        for (var pin : friends.values()) pin.setErrorCircleVisible(false);
    }

    @Override public LatLng myLocation() {
        if (myMarker == null) return null;
        var point = myMarker.getPosition();
        return new LatLng(point.latitude, point.longitude);
    }

    @Override public void updateMyLocation(Context context, Location location) {
        var point = coordinates(location.getLatitude(), location.getLongitude());
        double radius = location.hasAccuracy() ? Math.max(0, location.getAccuracy()) : 0;
        if (myMarker == null) {
            myMarker = map.addMarker(new MarkerOptions().position(point).anchor(.5f, .5f).zIndex(myMarkerRaised ? 3f : 0f)
                    .icon(BitmapDescriptorFactory.fromBitmap(MyLocationView.getBitmap(context))));
            if (myMarker == null) return;
            myMarker.setTag(0L);
            myAccuracy = map.addCircle(new CircleOptions().center(point).strokeWidth(0)
                    .fillColor(context.getColor(R.color.error_circle_fill)).radius(radius));
        } else {
            myMarker.setPosition(point);
            myAccuracy.setCenter(point);
            myAccuracy.setRadius(radius);
        }
    }

    private static com.google.android.gms.maps.model.LatLng coordinates(double latitude, double longitude) {
        return new com.google.android.gms.maps.model.LatLng(latitude, longitude);
    }

    private static double radius(FriendLocation location) {
        return location.accuracy == null || !Float.isFinite(location.accuracy) ? 0 : Math.max(0, location.accuracy);
    }

    private static final class GooglePin implements Pin {
        private FriendLocation location;
        private final Marker marker;
        private final Circle accuracy;

        GooglePin(FriendLocation location, Marker marker, Circle accuracy) {
            this.location = location;
            this.marker = marker;
            this.accuracy = accuracy;
        }

        @Override public long getFriendId() { return location.friendId; }
        @Override public LatLng getLatLng() { return new LatLng(location.latitude, location.longitude); }
        @Override public FriendLocation getLocation() { return location; }
        @Override public void onAvatarUpdated(Bitmap icon) { marker.setIcon(BitmapDescriptorFactory.fromBitmap(icon)); }
        @Override public void updateLocation(FriendLocation location) {
            this.location = location;
            var point = coordinates(location.latitude, location.longitude);
            marker.setPosition(point);
            accuracy.setCenter(point);
            accuracy.setRadius(radius(location));
        }
        @Override public void setErrorCircleVisible(boolean visible) { accuracy.setVisible(visible); }
    }
}
