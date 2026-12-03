package xyz.zood.george;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.GoogleMapOptions;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MapColorScheme;

import io.pijun.george.Utils;

/** Noninteractive Google map. The Play flavor does not preview MapLibre. */
final class CentralParkPreview extends FrameLayout {
    private final ImageView settings;
    private final ImageView locate;
    private final MapView mapView;
    private GoogleMap map;
    private boolean dark;

    CentralParkPreview(Context context, LifecycleOwner lifecycle) {
        super(context);
        setContentDescription(context.getString(R.string.central_park_preview));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (!BuildConfig.GOOGLE_MAPS_CONFIGURED) {
            throw new IllegalStateException("This Play build has no Maps SDK key, so it cannot open Google Maps.");
        }
        var options = new GoogleMapOptions()
                .compassEnabled(false)
                .zoomControlsEnabled(false)
                .mapToolbarEnabled(false)
                .rotateGesturesEnabled(false)
                .scrollGesturesEnabled(false)
                .tiltGesturesEnabled(false)
                .zoomGesturesEnabled(false)
                .camera(new CameraPosition(new LatLng(40.778, -73.969), 13.7f, 0f, 0f));
        mapView = new MapView(context, options);
        mapView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(mapView, new LayoutParams(-1, -1));
        mapView.onCreate(null);
        lifecycle.getLifecycle().addObserver(new MapLifecycle(mapView));
        mapView.getMapAsync(ready -> {
            map = ready;
            var ui = map.getUiSettings();
            ui.setAllGesturesEnabled(false);
            ui.setCompassEnabled(false);
            ui.setMapToolbarEnabled(false);
            applyScheme();
        });

        var controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        var position = new LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        position.setMargins(dp(10), dp(10), dp(10), dp(10));
        addView(controls, position);
        settings = addControl(controls, R.drawable.ic_settings_24dp);
        locate = addControl(controls, R.drawable.ic_my_location_black_24dp);
    }

    void setAppearance(int appearance) {
        dark = appearance == AppCompatDelegate.MODE_NIGHT_YES
                || (appearance == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM && Utils.isNightMode(getContext()));
        applyScheme();
        tintControl(settings);
        tintControl(locate);
    }

    private void applyScheme() {
        if (map == null) return;
        map.setMapColorScheme(dark ? MapColorScheme.DARK : MapColorScheme.LIGHT);
    }

    private ImageView addControl(LinearLayout controls, int icon) {
        var view = new ImageView(getContext());
        view.setImageResource(icon);
        view.setPadding(dp(9), dp(9), dp(9), dp(9));
        var size = new LinearLayout.LayoutParams(dp(40), dp(40));
        size.bottomMargin = dp(8);
        controls.addView(view, size);
        return view;
    }

    private void tintControl(ImageView view) {
        var surface = new GradientDrawable();
        surface.setCornerRadius(dp(12));
        surface.setColor(dark ? Color.rgb(34, 42, 52) : Color.WHITE);
        view.setBackground(surface);
        view.setColorFilter(dark ? Color.rgb(136, 198, 240) : Color.rgb(24, 86, 130));
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private static final class MapLifecycle implements DefaultLifecycleObserver {
        private final MapView map;

        MapLifecycle(MapView map) { this.map = map; }

        @Override public void onStart(@NonNull LifecycleOwner owner) { map.onStart(); }
        @Override public void onResume(@NonNull LifecycleOwner owner) { map.onResume(); }
        @Override public void onPause(@NonNull LifecycleOwner owner) { map.onPause(); }
        @Override public void onStop(@NonNull LifecycleOwner owner) { map.onStop(); }
        @Override public void onDestroy(@NonNull LifecycleOwner owner) { map.onDestroy(); }
    }
}
