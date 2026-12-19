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
 * The permission toggles shared by the sign-up permission dialog and Settings › Permissions. A toggle that is off always
 * asks Android; only when Android answers at once without showing its prompt (it stops asking after repeated refusals)
 * does it open Amidst's page in Settings. A toggle that is on opens that page, since apps can't revoke on their own.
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
                    // Approximate location is enough for Android to offer "Allow all the time".
                    if (!Permissions.checkAnyForegroundLocationPermission(context)) {
                        android.widget.Toast.makeText(context, R.string.setup_permission_location_first, android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        // Android 11+ answers this request by opening Amidst's own Location page, where
                        // "Allow all the time" is; Android 10 shows it in the prompt.
                        launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
                    }
                });
        if (Build.VERSION.SDK_INT >= 33) addPermission(rows, Manifest.permission.POST_NOTIFICATIONS,
                R.string.notifications, R.string.setup_permission_notifications_reason);
        // Android's counterpart to iOS Background App Refresh: unrestricted battery use.
        add(rows, R.string.setup_permission_battery, R.string.setup_permission_battery_reason,
                () -> !BatterySettings.needsUnrestrictedUsage(context),
                () -> BatterySettings.requestUnrestrictedUsage(context));
        addPermission(rows, Manifest.permission.ACTIVITY_RECOGNITION, R.string.setup_permission_activity,
                R.string.setup_permission_activity_reason);
        addPermission(rows, Manifest.permission.READ_CONTACTS, R.string.setup_permission_contacts,
                R.string.setup_permission_contacts_reason);
        refresh();
    }

    /** When the last request was sent; an answer within this window came without a prompt. */
    private long askedAt;
    private static final long INSTANT_ANSWER_MS = 600;

    /** Call from the host's permission-result callback. */
    public void onResult(@NonNull java.util.Map<String, Boolean> result) {
        boolean instant = android.os.SystemClock.elapsedRealtime() - askedAt < INSTANT_ANSWER_MS;
        Boolean background = result.get(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        Boolean fine = result.get(Manifest.permission.ACCESS_FINE_LOCATION);
        Boolean coarse = result.get(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Boolean.FALSE.equals(background)) {
            // Android 11+ opens Amidst's Location page itself; an instant denial means it stopped doing so.
            if (instant) {
                toast(R.string.setup_permission_background_settings);
                openSettings();
            }
        } else if (Boolean.FALSE.equals(fine) && Boolean.TRUE.equals(coarse)) {
            // "Approximate" on Android 12+: say why the toggle stays off. Android won't offer Precise again on its
            // own after a refusal, so then Settings is the way.
            if (instant && !host.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                toast(R.string.setup_permission_precise_settings);
                openSettings();
            } else {
                toast(R.string.setup_permission_precise);
            }
        } else if (instant) {
            for (var entry : result.entrySet()) {
                if (!entry.getValue() && !host.shouldShowRequestPermissionRationale(entry.getKey())) {
                    toast(R.string.setup_permission_settings);
                    openSettings();
                    break;
                }
            }
        }
        refresh();
    }

    public void refresh() { for (Runnable refresher : refreshers) refresher.run(); }

    public void clear() { refreshers.clear(); }

    private void requestForegroundLocation() {
        launch(Permissions.getForegroundLocationPermissions());
    }

    private void launch(String... permissions) {
        askedAt = android.os.SystemClock.elapsedRealtime();
        request.launch(permissions);
    }

    private void addPermission(LinearLayout rows, String permission, int title, int reason) {
        add(rows, title, reason,
                () -> ContextCompat.checkSelfPermission(host.requireContext(), permission) == PackageManager.PERMISSION_GRANTED,
                () -> launch(permission));
    }

    private void toast(int text) {
        android.widget.Toast.makeText(host.requireContext(), text, android.widget.Toast.LENGTH_LONG).show();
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
