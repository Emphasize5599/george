package xyz.zood.george;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

/**
 * Every Android permission Amidst uses, each with its own toggle. Settings › Permissions shows it with a Back
 * button; onboarding shows it full screen between choosing Register/Sign In and the account form, like iOS.
 */
public class PermissionsFragment extends Fragment {
    private static final String ONBOARDING = "onboarding_registration";
    private final ActivityResultLauncher<String[]> request =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), this::onResult);
    private final PermissionRows rows = new PermissionRows(this, request);

    public interface Listener { void onPermissionsReviewed(boolean registration); }

    /** The onboarding step; Continue calls the activity's {@link Listener}. */
    public static PermissionsFragment forOnboarding(boolean registration) {
        var fragment = new PermissionsFragment();
        var arguments = new Bundle();
        arguments.putBoolean(ONBOARDING, registration);
        fragment.setArguments(arguments);
        return fragment;
    }

    private void onResult(java.util.Map<String, Boolean> result) { rows.onResult(result); }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_permissions, container, false);
        root.findViewById(R.id.permissions_back).setOnClickListener(view -> getParentFragmentManager().popBackStack());
        rows.build((LinearLayout) root.findViewById(R.id.permission_rows));
        Bundle arguments = getArguments();
        if (arguments != null && arguments.containsKey(ONBOARDING)) {
            boolean registration = arguments.getBoolean(ONBOARDING);
            ((android.widget.TextView) root.findViewById(R.id.permissions_intro)).setText(R.string.setup_permissions_intro);
            View next = root.findViewById(R.id.permissions_continue);
            next.setVisibility(View.VISIBLE);
            next.setOnClickListener(view -> {
                if (requireActivity() instanceof Listener) ((Listener) requireActivity()).onPermissionsReviewed(registration);
            });
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        rows.refresh();
    }

    @Override
    public void onDestroyView() {
        rows.clear();
        super.onDestroyView();
    }
}
