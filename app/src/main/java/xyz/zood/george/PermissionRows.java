package xyz.zood.george;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The permission toggles shared by the sign-up permission dialog and Settings › Permissions. A toggle asks the first
 * time; after that it opens Android's settings for Amidst, since apps can't revoke or re-ask on their own.
 */
public final class PermissionRows {
    private final Fragment host;
    private final ActivityResultLauncher<String[]> request;
    private final List<Runnable> refreshers = new ArrayList<>();

    public PermissionRows(@NonNull Fragment host, @NonNull ActivityResultLauncher<String[]> request) {
        this.host = host;
        this.request = request;
    }

    public void build(@NonNull LinearLayout rows) {
        var context = host.requireContext();
        add(rows, R.string.setup_permission_location, R.string.setup_permission_location_reason,
                () -> Permissions.checkForegroundLocationPermission(context),
                this::requestForegroundLocation);
        add(rows, R.string.setup_permission_background, R.string.setup_permission_background_reason,
                () -> Permissions.checkBackgroundLocationPermission(context),
                () -> {
                    if (!Permissions.checkForegroundLocationPermission(context)) {
                        android.widget.Toast.makeText(context, R.string.setup_permission_location_first, android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        // Android 11+ answers this request by opening Amidst's own Location page, where
                        // "Allow all the time" is; Android 10 shows it in the prompt.
                        backgroundAskedAt = android.os.SystemClock.elapsedRealtime();
                        request.launch(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION});
                    }
                });
        if (Build.VERSION.SDK_INT >= 33) addPermission(rows, Manifest.permission.POST_NOTIFICATIONS,
                R.string.notifications, R.string.setup_permission_notifications_reason);
        addPermission(rows, Manifest.permission.READ_CONTACTS, R.string.setup_permission_contacts,
                R.string.setup_permission_contacts_reason);
        addPermission(rows, Manifest.permission.ACTIVITY_RECOGNITION, R.string.setup_permission_activity,
                R.string.setup_permission_activity_reason);
        // Android's counterpart to iOS Background App Refresh: unrestricted battery use.
        add(rows, R.string.setup_permission_battery, R.string.setup_permission_battery_reason,
                () -> !BatterySettings.needsUnrestrictedUsage(context),
                () -> BatterySettings.requestUnrestrictedUsage(context));
        refresh();
    }

    private long backgroundAskedAt;

    /** Call from the host's permission-result callback. */
    public void onResult(@NonNull java.util.Map<String, Boolean> result) {
        Boolean background = result.get(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        // An instant denial means Android stopped showing the request after earlier refusals; the only way left
        // is Amidst's page in Settings, so say where the option is.
        if (Boolean.FALSE.equals(background) && android.os.SystemClock.elapsedRealtime() - backgroundAskedAt < 600) {
            android.widget.Toast.makeText(host.requireContext(), R.string.setup_permission_background_settings,
                    android.widget.Toast.LENGTH_LONG).show();
            openSettings();
        }
        refresh();
    }

    public void refresh() { for (Runnable refresher : refreshers) refresher.run(); }

    public void clear() { refreshers.clear(); }

    private void requestForegroundLocation() {
        var remembered = host.requireContext().getSharedPreferences("permission_setup", 0);
        String fine = Manifest.permission.ACCESS_FINE_LOCATION;
        if (remembered.getBoolean(fine, false) && !host.shouldShowRequestPermissionRationale(fine)) {
            openSettings();
        } else {
            remembered.edit().putBoolean(fine, true).apply();
            request.launch(Permissions.getForegroundLocationPermissions());
        }
    }

    private void addPermission(LinearLayout rows, String permission, int title, int reason) {
        add(rows, title, reason,
                () -> ContextCompat.checkSelfPermission(host.requireContext(), permission) == PackageManager.PERMISSION_GRANTED,
                () -> {
                    var remembered = host.requireContext().getSharedPreferences("permission_setup", 0);
                    if (remembered.getBoolean(permission, false) && !host.shouldShowRequestPermissionRationale(permission)) {
                        openSettings();
                    } else {
                        remembered.edit().putBoolean(permission, true).apply();
                        request.launch(new String[]{permission});
                    }
                });
    }

    private void add(LinearLayout rows, int title, int reason, BooleanSupplier granted, Runnable enable) {
        var context = host.requireContext();
        var toggle = new MaterialSwitch(context);
        toggle.setText(title);
        toggle.setTextAppearance(R.style.Zood_Body1);
        toggle.setTextColor(context.getColor(R.color.text_body));
        toggle.setMinHeight(dp(40));
        toggle.setPadding(0, dp(8), 0, 0);
        var detail = new TextView(context);
        detail.setText(reason);
        detail.setPadding(0, 0, dp(64), dp(16));
        detail.setTextColor(context.getColor(R.color.text_secondary));
        rows.addView(toggle);
        rows.addView(detail);
        refreshers.add(() -> toggle.setChecked(granted.getAsBoolean()));
        toggle.setOnClickListener(view -> {
            boolean allowed = granted.getAsBoolean();
            toggle.setChecked(allowed);
            if (allowed) openSettings(); else enable.run();
        });
    }

    private void openSettings() {
        host.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", host.requireContext().getPackageName(), null)));
    }

    private int dp(int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }
}
