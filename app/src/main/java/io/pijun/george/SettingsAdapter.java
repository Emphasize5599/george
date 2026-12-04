package io.pijun.george;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;

import io.pijun.george.view.RecyclerViewAdapterItem;
import xyz.zood.george.LowBatteryAlerts;
import xyz.zood.george.NewFriendSharing;
import xyz.zood.george.R;
import xyz.zood.george.service.LiveRequestService;

/**
 * Settings, in the same sections as iOS: General (Permissions submenu, alerts, delivery), Location Sharing,
 * Appearance, Friend Bar, Privacy &amp; Support and About. The account row sits above the list.
 */
public class SettingsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int ABOUT_ID = 5;
    private static final int PRIVACY_POLICY = 9;
    private static final int THEME = 10;
    private static final int FOLDER_GRID = 13;
    private static final int NOTIFICATION_DELIVERY = 15;
    private static final int LOW_BATTERY_ALERTS = 16;
    private static final int SHARING_OVERVIEW = 17;
    private static final int DEVICE_PERMISSIONS = 18;
    private static final int SHARE_WITH_NEW_FRIENDS = 19;
    private static final int LIVE_REQUESTS = 20;
    // Section headers use ids above 100: the header's string resource is looked up from the id.
    private static final int HEADER_GENERAL = 101;
    private static final int HEADER_LOCATION_SHARING = 102;
    private static final int HEADER_APPEARANCE = 103;
    private static final int HEADER_FRIEND_BAR = 104;
    private static final int HEADER_PRIVACY_SUPPORT = 105;
    private static final int HEADER_ABOUT = 106;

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
    public long getItemId(int position) {
        return adapterItems.get(position).id;
    }

    @Override
    public int getItemViewType(int position) {
        return adapterItems.get(position).viewType;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(viewType, parent, false);
        return new RecyclerView.ViewHolder(v) {};
    }

    @Override @UiThread
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        int id = (int) adapterItems.get(position).id;
        Context context = holder.itemView.getContext();
        switch (id) {
            case HEADER_GENERAL: header(holder, R.string.settings_section_general); break;
            case HEADER_LOCATION_SHARING: header(holder, R.string.settings_section_location_sharing); break;
            case HEADER_APPEARANCE: header(holder, R.string.settings_section_appearance); break;
            case HEADER_FRIEND_BAR: header(holder, R.string.settings_section_friend_bar); break;
            case HEADER_PRIVACY_SUPPORT: header(holder, R.string.settings_section_privacy_support); break;
            case HEADER_ABOUT: header(holder, R.string.about); break;
            case DEVICE_PERMISSIONS:
                page(holder, R.string.setup_permissions, R.drawable.ic_outlined_privacy_tip_24dp, listener::onDevicePermissions);
                break;
            case LOW_BATTERY_ALERTS:
                toggle(holder, R.string.low_battery_alerts, R.drawable.ic_outlined_notifications_24dp,
                        LowBatteryAlerts.isEnabled(context), listener::onLowBatteryAlerts);
                break;
            case NOTIFICATION_DELIVERY:
                row(holder, R.string.notification_delivery, R.drawable.ic_outlined_notifications_24dp, listener::onNotificationDeliveryAction);
                break;
            case SHARING_OVERVIEW:
                page(holder, R.string.sharing_overview, R.drawable.ic_my_location_black_24dp, listener::onSharingOverview);
                break;
            case SHARE_WITH_NEW_FRIENDS:
                toggle(holder, R.string.share_with_new_friends, R.drawable.ic_person_add_24dp,
                        NewFriendSharing.isEnabled(context), enabled -> NewFriendSharing.setEnabled(context, enabled));
                break;
            case LIVE_REQUESTS:
                toggle(holder, R.string.live_requests, R.drawable.ic_refresh_24dp,
                        LiveRequestService.isEnabled(context), enabled -> LiveRequestService.setEnabled(context, enabled));
                break;
            case THEME:
                row(holder, R.string.theme, R.drawable.ic_dark_mode_24dp, listener::onThemeAction);
                break;
            case FOLDER_GRID:
                row(holder, R.string.friend_folder_grid, R.drawable.ic_folder_24dp, listener::onFolderGridAction);
                break;
            case PRIVACY_POLICY:
                row(holder, R.string.privacy_policy, R.drawable.ic_outlined_privacy_tip_24dp, listener::onPrivacyPolicyClicked);
                break;
            case ABOUT_ID:
                page(holder, R.string.notices_and_trademarks, R.drawable.ic_info_24dp, listener::onAboutAction);
                break;
        }
    }
    //endregion

    private static void header(RecyclerView.ViewHolder holder, @StringRes int title) {
        ((TextView) holder.itemView).setText(title);
    }

    private static void row(RecyclerView.ViewHolder holder, @StringRes int title, @DrawableRes int icon, Runnable action) {
        row(holder, title, icon, false, action);
    }

    /** A row that opens its own page shows a chevron, like iOS navigation rows; dialogs and links don't. */
    private static void page(RecyclerView.ViewHolder holder, @StringRes int title, @DrawableRes int icon, Runnable action) {
        row(holder, title, icon, true, action);
    }

    private static void row(RecyclerView.ViewHolder holder, @StringRes int title, @DrawableRes int icon, boolean opensPage, Runnable action) {
        TextView view = (TextView) holder.itemView;
        view.setText(title);
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, opensPage ? R.drawable.ic_chevron_right_24dp : 0, 0);
        view.setOnClickListener(v -> action.run());
    }

    private static void toggle(RecyclerView.ViewHolder holder, @StringRes int title, @DrawableRes int icon,
                               boolean checked, java.util.function.Consumer<Boolean> changed) {
        MaterialSwitch view = (MaterialSwitch) holder.itemView;
        view.setOnCheckedChangeListener(null);
        view.setText(title);
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        view.setChecked(checked);
        view.setOnCheckedChangeListener((button, isChecked) -> changed.accept(isChecked));
    }

    private void add(int layout, int id) {
        adapterItems.add(new RecyclerViewAdapterItem(layout, id));
    }

    private void rebuildRecycler() {
        int header = R.layout.settings_section_header;
        int row = R.layout.settings_list_item;
        int toggle = R.layout.settings_switch_item;
        add(header, HEADER_GENERAL);
        add(row, DEVICE_PERMISSIONS);
        add(toggle, LOW_BATTERY_ALERTS);
        add(row, NOTIFICATION_DELIVERY);
        add(header, HEADER_LOCATION_SHARING);
        add(row, SHARING_OVERVIEW);
        add(toggle, SHARE_WITH_NEW_FRIENDS);
        add(toggle, LIVE_REQUESTS);
        add(header, HEADER_APPEARANCE);
        add(row, THEME);
        add(header, HEADER_FRIEND_BAR);
        add(row, FOLDER_GRID);
        add(header, HEADER_PRIVACY_SUPPORT);
        add(row, PRIVACY_POLICY);
        add(header, HEADER_ABOUT);
        add(row, ABOUT_ID);
    }

    interface Listener {
        @UiThread void onAboutAction();
        @UiThread void onFolderGridAction();
        @UiThread void onNotificationDeliveryAction();
        @UiThread void onLowBatteryAlerts(boolean enabled);
        @UiThread void onSharingOverview();
        @UiThread void onDevicePermissions();
        @UiThread void onPrivacyPolicyClicked();
        @UiThread void onThemeAction();
    }

}
