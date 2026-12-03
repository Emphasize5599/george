package xyz.zood.george;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class PermissionSetupDialog extends DialogFragment {
    private static final String MODE = "registration";
    private final java.util.List<Runnable> refreshers = new java.util.ArrayList<>();
    private final androidx.activity.result.ActivityResultLauncher<String[]> request =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> refresh());

    public interface Listener { void onPermissionsReviewed(boolean registration); }

    public static PermissionSetupDialog create(boolean registration) {
        var dialog = new PermissionSetupDialog();
        Bundle arguments = new Bundle();
        arguments.putBoolean(MODE, registration);
        dialog.setArguments(arguments);
        return dialog;
    }

    public static PermissionSetupDialog forSettings() {
        var dialog = new PermissionSetupDialog();
        dialog.setArguments(new Bundle());
        return dialog;
    }

    @Override @NonNull
    public android.app.Dialog onCreateDialog(Bundle state) {
        var context = requireContext();
        var rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(24), dp(8), dp(24), dp(8));
        add(rows, R.string.setup_permission_location, R.string.setup_permission_location_reason,
                () -> Permissions.checkForegroundLocationPermission(context),
                () -> requestForegroundLocation());
        add(rows, R.string.setup_permission_background, R.string.setup_permission_background_reason,
                () -> Permissions.checkBackgroundLocationPermission(context),
                () -> {
                    if (!Permissions.checkForegroundLocationPermission(context)) {
                        android.widget.Toast.makeText(context, R.string.setup_permission_location_first, android.widget.Toast.LENGTH_SHORT).show();
                    } else if (Build.VERSION.SDK_INT == 29) {
                        request.launch(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION});
                    } else { openSettings(); }
                });
        if (Build.VERSION.SDK_INT >= 33) addPermission(rows, Manifest.permission.POST_NOTIFICATIONS,
                R.string.notifications, R.string.setup_permission_notifications_reason);
        addPermission(rows, Manifest.permission.READ_CONTACTS, R.string.setup_permission_contacts,
                R.string.setup_permission_contacts_reason);
        addPermission(rows, Manifest.permission.ACTIVITY_RECOGNITION, R.string.setup_permission_activity,
                R.string.setup_permission_activity_reason);
        var scroll = new ScrollView(context);
        scroll.addView(rows);
        refresh();
        return new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.setup_permissions)
                .setMessage(R.string.setup_permissions_intro)
                .setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(requireArguments().containsKey(MODE) ? R.string.continue_label : android.R.string.ok,
                        (dialog, which) -> {
                            if (requireArguments().containsKey(MODE) && requireActivity() instanceof Listener) {
                                ((Listener) requireActivity()).onPermissionsReviewed(requireArguments().getBoolean(MODE));
                            }
                        })
                .create();
    }

    @Override public void onResume() { super.onResume(); refresh(); }
    @Override public void onDestroyView() { refreshers.clear(); super.onDestroyView(); }

    private void requestForegroundLocation() {
        var remembered = requireContext().getSharedPreferences("permission_setup", 0);
        String fine = Manifest.permission.ACCESS_FINE_LOCATION;
        if (remembered.getBoolean(fine, false) && !shouldShowRequestPermissionRationale(fine)) {
            openSettings();
        } else {
            remembered.edit().putBoolean(fine, true).apply();
            request.launch(Permissions.getForegroundLocationPermissions());
        }
    }

    private void addPermission(LinearLayout rows, String permission, int title, int reason) {
        add(rows, title, reason,
                () -> ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED,
                () -> {
                    var remembered = requireContext().getSharedPreferences("permission_setup", 0);
                    if (remembered.getBoolean(permission, false) && !shouldShowRequestPermissionRationale(permission)) {
                        openSettings();
                    } else {
                        remembered.edit().putBoolean(permission, true).apply();
                        request.launch(new String[]{permission});
                    }
                });
    }

    private void add(LinearLayout rows, int title, int reason, java.util.function.BooleanSupplier granted, Runnable enable) {
        var toggle = new SwitchCompat(requireContext());
        toggle.setText(title);
        toggle.setMinHeight(dp(44));
        var detail = new TextView(requireContext());
        detail.setText(reason);
        detail.setPadding(0, 0, 0, dp(8));
        detail.setTextColor(requireContext().getColor(R.color.text_secondary));
        rows.addView(toggle);
        rows.addView(detail);
        refreshers.add(() -> toggle.setChecked(granted.getAsBoolean()));
        toggle.setOnClickListener(view -> {
            boolean allowed = granted.getAsBoolean();
            toggle.setChecked(allowed);
            if (allowed) openSettings(); else enable.run();
        });
    }

    private void refresh() { for (Runnable refresher : refreshers) refresher.run(); }

    private void openSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", requireContext().getPackageName(), null)));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
