package io.pijun.george;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.UiThread;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;

import io.pijun.george.view.ProfileListItemViewHolder;
import io.pijun.george.view.RecyclerViewAdapterItem;
import xyz.zood.george.R;
import xyz.zood.george.widget.SettingsListItemViewHolder;

public class SettingsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int LOG_OUT_ID = 2;
    private static final int BILLING_PLAN_ID = 3;
    private static final int MANAGE_FAMILY_MEMBERS = 4;
    private static final int ABOUT_ID = 5;
    private static final int HELP_AND_FEEDBACK_ID = 6;
    private static final int INVITE_A_FRIEND = 7;
    private static final int NOTIFICATIONS = 8;
    private static final int PRIVACY_POLICY = 9;
    private static final int THEME = 10;
    private static final int FOLDER_GRID = 13;
    private static final int DEFAULT_SHARING = 14;
    private static final int NOTIFICATION_DELIVERY = 15;
    private static final int LOW_BATTERY_ALERTS = 16;
    private static final int SHARING_OVERVIEW = 17;
    private static final int DEVICE_PERMISSIONS = 18;

    private final ArrayList<RecyclerViewAdapterItem> adapterItems = new ArrayList<>();

    @NonNull
    private final SettingsAdapter.Listener listener;

    SettingsAdapter(@NonNull Listener listener) {
        this.listener = listener;
        rebuildRecycler();
        setHasStableIds(true);
    }

    //region RecyclerView overrides
    @Override
    public int getItemCount() {
        return adapterItems.size();
    }

    @Override
    public int getItemViewType(int position) {
        return adapterItems.get(position).viewType;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        View v = inflater.inflate(viewType, parent, false);
        if (viewType == R.layout.settings_list_item) {
            return new SettingsListItemViewHolder(v);
        } else if (viewType == R.layout.profile_list_item) {
            return new ProfileListItemViewHolder(v);
        }

        throw new RuntimeException("Unknown view type");
    }

    @Override @UiThread
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        RecyclerViewAdapterItem item = adapterItems.get(position);
        switch ((int) item.id) {
            case LOG_OUT_ID: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.log_out);
                h.textView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onLogOutAction();
                    }
                });
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_logout_24dp,
                        0,
                        0,
                        0);
                break;
            }
            case ABOUT_ID: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.about);
                h.textView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onAboutAction();
                    }
                });
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_info_24dp,
                        0,
                        0,
                        0);
                break;
            }
            case BILLING_PLAN_ID: {
                break;
            }
            case INVITE_A_FRIEND: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.invite_a_friend);
                h.textView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onInviteFriendAction();
                    }
                });
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_person_add_24dp,
                        0,
                        0,
                        0);
                break;
            }
            case NOTIFICATIONS: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.notifications);
                h.textView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onNotificationsClicked();
                    }
                });
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_outlined_notifications_24dp,
                        0,
                        0,
                        0);
                break; // without this the row fell through and showed "Privacy policy" instead
            }
            case LOW_BATTERY_ALERTS: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.low_battery_alerts);
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_outlined_notifications_24dp, 0, 0, 0);
                h.textView.setOnClickListener(view -> listener.onLowBatteryAlerts());
                break;
            }
            case DEVICE_PERMISSIONS: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.setup_permissions);
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_outlined_privacy_tip_24dp, 0, 0, 0);
                h.textView.setOnClickListener(view -> listener.onDevicePermissions());
                break;
            }
            case SHARING_OVERVIEW: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.sharing_overview);
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_my_location_black_24dp, 0, 0, 0);
                h.textView.setOnClickListener(view -> listener.onSharingOverview());
                break;
            }
            case NOTIFICATION_DELIVERY: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.notification_delivery);
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_outlined_notifications_24dp, 0, 0, 0);
                h.textView.setOnClickListener(view -> listener.onNotificationDeliveryAction());
                break;
            }
            case PRIVACY_POLICY: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.privacy_policy);
                h.textView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onPrivacyPolicyClicked();
                    }
                });
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_outlined_privacy_tip_24dp,
                        0,
                        0,
                        0);
                break;
            }
            case THEME: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.theme);
                h.textView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onThemeAction();
                    }
                });
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_dark_mode_24dp,
                        0,
                        0,
                        0);
                break;
            }
            case FOLDER_GRID: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.friend_folder_grid);
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_folder_24dp, 0, 0, 0);
                h.textView.setOnClickListener(view -> listener.onFolderGridAction());
                break;
            }
            case DEFAULT_SHARING: {
                SettingsListItemViewHolder h = (SettingsListItemViewHolder) holder;
                h.textView.setText(R.string.location_setup);
                h.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_my_location_black_24dp, 0, 0, 0);
                h.textView.setOnClickListener(view -> listener.onDefaultSharingAction());
                break;
            }
        }
    }
    //endregion

    private void rebuildRecycler() {
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, DEFAULT_SHARING));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, DEVICE_PERMISSIONS));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, SHARING_OVERVIEW));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, NOTIFICATIONS));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, LOW_BATTERY_ALERTS));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, NOTIFICATION_DELIVERY));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, THEME));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, FOLDER_GRID));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, PRIVACY_POLICY));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, ABOUT_ID));
        adapterItems.add(new RecyclerViewAdapterItem(R.layout.settings_list_item, INVITE_A_FRIEND));
    }

    interface Listener {
        @UiThread void onAboutAction();
        @UiThread void onFolderGridAction();
        @UiThread void onDefaultSharingAction();
        @UiThread void onInviteFriendAction();
        @UiThread void onLogOutAction();
        @UiThread void onNotificationsClicked();
        @UiThread void onNotificationDeliveryAction();
        @UiThread void onLowBatteryAlerts();
        @UiThread void onSharingOverview();
        @UiThread void onDevicePermissions();
        @UiThread void onPrivacyPolicyClicked();
        @UiThread void onThemeAction();
    }

}
