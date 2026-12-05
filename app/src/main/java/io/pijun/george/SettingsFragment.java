package io.pijun.george;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.squareup.picasso.Picasso;

import java.io.File;

import xyz.zood.george.AvatarManager;
import xyz.zood.george.FriendshipManager;
import xyz.zood.george.FriendBarFragment;
import xyz.zood.george.NoticesFragment;
import xyz.zood.george.R;
import xyz.zood.george.ThemeDialog;
import xyz.zood.george.databinding.FragmentSettingsBinding;

public class SettingsFragment extends Fragment implements SettingsAdapter.Listener, AvatarManager.Listener {

    private FragmentSettingsBinding binding;
    private SettingsAdapter adapter;
    private final androidx.activity.result.ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {});


    public static SettingsFragment newInstance() {
        return new SettingsFragment();
    }

    // applySystemUIInsets applies the system view insets. It should only be called once after the fragment's view is created.
    private void applySystemUIInsets(FragmentSettingsBinding binding) {
        int bottomPadding = binding.list.getPaddingBottom();
        binding.list.setClipToPadding(false);
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsView, (v, insets) -> {
            int statusBarHeight;
            statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;

            ConstraintLayout.LayoutParams sbLP = (ConstraintLayout.LayoutParams) binding.statusBarPlaceholder.getLayoutParams();
            sbLP.height = statusBarHeight;
            binding.statusBarPlaceholder.setLayoutParams(sbLP);

            int navigationBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            binding.list.setPadding(binding.list.getPaddingLeft(), binding.list.getPaddingTop(),
                    binding.list.getPaddingRight(), bottomPadding + navigationBarHeight);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    //region Lifecycle
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        adapter = new SettingsAdapter(this);
        AvatarManager.addListener(this);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        binding.list.setAdapter(adapter);
        binding.back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                getParentFragmentManager().popBackStack();
            }
        });

        Prefs prefs = Prefs.get(requireContext());
        String username = prefs.getUsername();
        binding.avatar.setUsername(ownNickname(username));
        Context ctx = requireContext();
        File myImg = AvatarManager.getMyAvatar(ctx);
        Picasso.with(ctx).load(myImg).into(binding.avatar);
        String ownNickname = xyz.zood.george.Nicknames.own();
        String handle = xyz.zood.george.Usernames.display(username);
        binding.username.setText(ownNickname != null ? ownNickname : handle);
        binding.detail.setText(handle);
        binding.detail.setVisibility(ownNickname != null ? View.VISIBLE : View.GONE);
        binding.profileItem.setOnClickListener(view -> showSettingsPage(new xyz.zood.george.AccountFragment()));

        applySystemUIInsets(binding);

        return binding.getRoot();
    }

    @Override
    public void onDestroy() {
        AvatarManager.removeListener(this);

        super.onDestroy();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        binding = null;
    }

    //endregion

    //region SettingsAdapter.Listener methods

    @Override
    public void onAboutAction() {
        showSettingsPage(new NoticesFragment());
    }

    /**
     * How this phone hears about activity while Amidst isn't open: Google (Play build), UnifiedPush (libre, through a
     * distributor app such as ntfy), or Off. See xyz.zood.george.push.PushRelay.
     */
    @Override
    public void onNotificationDeliveryAction() {
        Context context = requireContext();
        java.util.List<String> values = new java.util.ArrayList<>();
        java.util.List<String> labels = new java.util.ArrayList<>();
        if (xyz.zood.george.push.GooglePush.isAvailable()) {
            values.add(xyz.zood.george.push.PushRelay.GOOGLE);
            labels.add(getString(R.string.notification_delivery_google));
        }
        values.add(xyz.zood.george.push.PushRelay.UNIFIEDPUSH);
        labels.add(getString(R.string.notification_delivery_unifiedpush));
        values.add(xyz.zood.george.push.PushRelay.OFF);
        labels.add(getString(R.string.notification_delivery_off));
        int checked = values.indexOf(xyz.zood.george.push.PushRelay.delivery(context));
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.notification_delivery)
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, (dialog, which) -> {
                    dialog.dismiss();
                    chooseDelivery(values.get(which));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void chooseDelivery(@NonNull String delivery) {
        Context context = requireContext().getApplicationContext();
        if (!delivery.equals(xyz.zood.george.push.PushRelay.UNIFIEDPUSH)) {
            xyz.zood.george.push.PushRelay.setDelivery(context, delivery);
            return;
        }
        // Use the distributor already chosen, or the only/default one; Android asks when there are several.
        org.unifiedpush.android.connector.UnifiedPush.tryUseCurrentOrDefaultDistributor(requireActivity(), success -> {
            if (success) {
                xyz.zood.george.push.PushRelay.setDelivery(context, delivery);
            } else {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.notification_delivery_unifiedpush)
                        .setMessage(R.string.notification_delivery_no_distributor)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
            }
            return kotlin.Unit.INSTANCE;
        });
    }

    @Override
    public void onLowBatteryAlerts(boolean enabled) {
        Context context = requireContext();
        xyz.zood.george.LowBatteryAlerts.setEnabled(context, enabled);
        if (enabled && android.os.Build.VERSION.SDK_INT >= 33
                && androidx.core.content.ContextCompat.checkSelfPermission(context,
                android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Override
    public void onSharingOverview() {
        showSettingsPage(new xyz.zood.george.SharingOverviewFragment());
    }

    @Override
    public void onDevicePermissions() {
        showSettingsPage(new xyz.zood.george.PermissionsFragment());
    }

    public void onPrivacyPolicyClicked() {
        String url = "https://github.com/Emphasize5599/family-locator-ios/blob/main/Docs/PRIVACY.md?view=policy";
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setData(Uri.parse(url));
        startActivity(i);
    }

    @Override
    public void onFolderGridAction() {
        FriendBarFragment.chooseGridSize(requireContext());
    }

    private void showSettingsPage(Fragment fragment) {
        FragmentManager mgr = getParentFragmentManager();
        mgr.beginTransaction()
                .setCustomAnimations(R.animator.new_enter_from_right,
                        R.animator.new_exit_to_left,
                        R.animator.new_enter_from_left,
                        R.animator.new_exit_to_right)
                .replace(R.id.fragment_host, fragment)
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void onThemeAction() {
        ThemeDialog.newInstance().show(getParentFragmentManager(), null);
    }

    //endregion

    //region AvatarManager.Listener

    @Override
    public void onAvatarUpdated(@Nullable String username) {
        if (username != null) {
            // we're only interested in updates to our personal avatar
            return;
        }

        Context ctx = getContext();
        if (ctx == null || binding == null) {
            return;
        }

        File myImg = AvatarManager.getMyAvatar(ctx);
        Picasso.with(ctx).load(myImg).into(binding.avatar);
    }

    //endregion

    private static String ownNickname(String username) {
        String nickname = xyz.zood.george.Nicknames.own();
        return nickname != null ? nickname : username;
    }
}
