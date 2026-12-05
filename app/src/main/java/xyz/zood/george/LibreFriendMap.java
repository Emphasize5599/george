package xyz.zood.george;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PointF;
import android.location.Location;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.lifecycle.LifecycleOwner;

import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.plugins.annotation.SymbolManager;
import org.maplibre.android.style.sources.GeoJsonOptions;

import io.pijun.george.Utils;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;

final class LibreFriendMap extends MapLibreMapLifecycleObserver implements FriendMap {
    private final MapView view;
    private MapLibreMap map;
    private FriendSymbolTracker friends;
    private MyLocationSymbol myPin;
    private boolean destroyed;

    LibreFriendMap(MapView view) {
        super(view);
        this.view = view;
    }

    @Override public void start(Bundle state, Listener listener) {
        view.onCreate(state);
        view.getMapAsync(ready -> {
            if (destroyed) return;
            map = ready;
            String styleUrl = Utils.isNightMode(view.getContext())
                    ? MainFragment.DARK_MAP_STYLE : MainFragment.LIGHT_MAP_STYLE;
            map.setStyle(styleUrl, style -> {
                if (destroyed) return;
                var options = new GeoJsonOptions().withTolerance(0.05f);
                var symbols = new SymbolManager(view, map, style, null, null, options);
                symbols.setIconAllowOverlap(true);
                symbols.setTextAllowOverlap(true);
                friends = new FriendSymbolTracker(symbols, map, style);
                myPin = new MyLocationSymbol(symbols, map, style);
                symbols.addClickListener(symbol -> {
                    if (symbol.equals(myPin.getSymbol())) listener.onMarkerTapped(0);
                    else {
                        FriendSymbol pin = friends.get(symbol);
                        if (pin != null) listener.onMarkerTapped(pin.getFriendId());
                    }
                    return true;
                });
                // Register after the symbol listener so marker taps don't also dismiss the card.
                map.addOnMapClickListener(point -> { listener.onMapTapped(); return false; });
                map.addOnCameraMoveStartedListener(reason -> {
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) listener.onPan();
                });
                map.addOnCameraMoveListener(listener::onCameraChanged);
                map.addOnCameraIdleListener(listener::onCameraChanged);
                listener.onReady();
            });
        });
    }

    @Override public void onDestroy(@NonNull LifecycleOwner owner) {
        destroyed = true;
        super.onDestroy(owner);
    }
    @Override public void onLowMemory() { view.onLowMemory(); }
    @Override public void saveState(Bundle state) { view.onSaveInstanceState(state); }
    @Override public boolean isReady() { return !destroyed && friends != null; }
    @Override public double worldWidthAtZoomZero() {
        return 512 * view.getResources().getDisplayMetrics().density;
    }
    @Override public CameraPosition getCameraPosition() { return map.getCameraPosition(); }
    @Override public PointF screenPoint(LatLng coordinate) {
        return map.getProjection().toScreenLocation(coordinate);
    }
    @Override public void moveCameraBy(float dx, float dy) {
        CameraPosition camera = map.getCameraPosition();
        var projection = map.getProjection();
        PointF center = projection.toScreenLocation(camera.target);
        center.offset(dx, dy);
        LatLng target = projection.fromScreenLocation(center);
        moveCamera(new CameraPosition.Builder(camera).target(target).build());
    }
    @Override public void moveCamera(CameraPosition position) {
        map.moveCamera(CameraUpdateFactory.newCameraPosition(position));
    }
    @Override public void animateCamera(CameraPosition position, Runnable finished) {
        var update = CameraUpdateFactory.newCameraPosition(position);
        if (finished == null) map.animateCamera(update);
        else map.animateCamera(update, new MapLibreMap.CancelableCallback() {
            @Override public void onCancel() { finished.run(); }
            @Override public void onFinish() { finished.run(); }
        });
    }
    @Override public Pin get(long friendId) { return friends.get(friendId); }
    @Override public void put(Context context, Bitmap icon, FriendRecord friend, FriendLocation location) {
        friends.put(context, icon, friend, location);
    }
    @Override public void removeFriend(long friendId) { friends.removeFriend(friendId); }
    @Override public void setSelected(long friendId) {
        friends.setSelected(friendId);
        myPin.setRaised(friendId == 0);
    }
    @Override public void hideErrorCircle() { friends.hideErrorCircle(); }
    @Override public LatLng myLocation() { return myPin.getLatLng(); }
    @Override public void updateMyLocation(Context context, Location location) { myPin.updateLocation(context, location); }
}
