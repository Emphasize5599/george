package xyz.zood.george;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class PermissionSetupDialog extends DialogFragment {
    private static final String MODE = "registration";
    private final PermissionRows permissionRows;
    private final androidx.activity.result.ActivityResultLauncher<String[]> request =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> refreshRows());

    public PermissionSetupDialog() {
        permissionRows = new PermissionRows(this, request);
    }

    private void refreshRows() { permissionRows.refresh(); }

    public interface Listener { void onPermissionsReviewed(boolean registration); }

    public static PermissionSetupDialog create(boolean registration) {
        var dialog = new PermissionSetupDialog();
        Bundle arguments = new Bundle();
        arguments.putBoolean(MODE, registration);
        dialog.setArguments(arguments);
        return dialog;
    }

    @Override @NonNull
    public android.app.Dialog onCreateDialog(Bundle state) {
        var context = requireContext();
        var rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(24), dp(8), dp(24), dp(8));
        permissionRows.build(rows);
        var scroll = new ScrollView(context);
        scroll.addView(rows);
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

    @Override public void onResume() { super.onResume(); permissionRows.refresh(); }
    @Override public void onDestroyView() { permissionRows.clear(); super.onDestroyView(); }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
