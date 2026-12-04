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

/** Settings › Permissions: every Android permission Amidst uses, each with its own toggle. */
public class PermissionsFragment extends Fragment {
    private final ActivityResultLauncher<String[]> request =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> refreshRows());
    private final PermissionRows rows = new PermissionRows(this, request);

    private void refreshRows() { rows.refresh(); }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_permissions, container, false);
        root.findViewById(R.id.permissions_back).setOnClickListener(view -> getParentFragmentManager().popBackStack());
        rows.build((LinearLayout) root.findViewById(R.id.permission_rows));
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
