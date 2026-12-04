package xyz.zood.george.widget;

import android.content.Context;

import xyz.zood.george.BuildConfig;
import xyz.zood.george.push.PushRelay;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.style.ImageSpan;
import android.text.style.UnderlineSpan;
import android.text.format.DateUtils;
import android.widget.PopupWindow;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Locale;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.SwitchCompat;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import io.pijun.george.App;
import io.pijun.george.L;
import io.pijun.george.UiRunnable;
import io.pijun.george.UpdateStatusTracker;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;
import xyz.zood.george.DeviceStatusProbe;
import xyz.zood.george.FriendDevices;
import xyz.zood.george.LinkedContacts;
import xyz.zood.george.R;
import xyz.zood.george.geocoding.RevGeocoding;
import xyz.zood.george.geocoding.ReverseGeocodingCache;

public class InfoPanel {

    private static final long REFRESH_INTERVAL = 15 * DateUtils.SECOND_IN_MILLIS;
    /** How long the green "Updated" check shows before fading into the regular update time. */
    private static final long UPDATED_CHECK_DURATION = 3 * DateUtils.SECOND_IN_MILLIS;

    private final Context context;
    private ImageView platformIcon;
    private final Runnable namesChanged = this::updateDisplayName;

    private void updateDisplayName() {
        if (currFriend != null) {
            username.setText(xyz.zood.george.Nicknames.displayName(currFriend.user));
            friendAvatar.setDisplayName(xyz.zood.george.Nicknames.avatarName(currFriend.user));
        }
    }

    private final InlineNameEditor nicknameEditor;
    @Nullable private String initialNickname;
    private final android.widget.FrameLayout nicknameEditorHost;

    private void editNickname() {
        FriendRecord friend = getFriend();
        if (friend == null || nicknameEditorHost.getVisibility() == View.VISIBLE) return;
        initialNickname = xyz.zood.george.Nicknames.displayName(friend.user);
        username.setVisibility(View.GONE);
        nicknameEditorHost.setVisibility(View.VISIBLE);
        nicknameEditor.open(initialNickname);
    }

    private void closeNicknameEditor() {
        if (initialNickname != null) {
            initialNickname = null;
            listener.onInfoPanelNicknameDraftChanged(getFriendId(), null);
        }
        nicknameEditor.close();
        nicknameEditorHost.setVisibility(View.GONE);
        username.setVisibility(View.VISIBLE);
    }

    private final Listener listener;

    private FriendRecord currFriend;
    private FriendLocation currLoc;
    // Needs to be incremented in show() and hide() because both methods can cause a change of the
    // friend and its location object
    private long showId = 1;

    // Views
    @NonNull private final TextView address;
    @NonNull private final TextView battery;
    @NonNull private final ImageView batteryIcon;
    @NonNull private final ImageView bearing;
    @NonNull private final ImageView motion;
    @NonNull private final ImageButton overflowButton;
    @NonNull private final ConstraintLayout panel;
    @Nullable private SpringAnimation panelSlide;
    @NonNull private final Button refreshButton;
    @NonNull private final TextView unsupportedLabel;
    @NonNull private final ProgressBar refreshProgressBar;
    @NonNull private final SwitchCompat shareSwitch;
    @NonNull private final TextView shareSwitchLabel;
    @NonNull private final com.google.android.material.button.MaterialButton temporaryShareButton;
    @NonNull private final TextView incomingTemporaryStatus;
    @NonNull private final TextView outgoingTemporaryStatus;
    private boolean incomingTemporaryLive;
    private boolean outgoingTemporaryVisible;
    @NonNull private final TextView username;
    @NonNull private final io.pijun.george.view.AvatarView friendAvatar;
    // Family Locator: one status line under the address ("Requesting…", "Updated 5 min. ago",
    // "Unsupported (?)"), plus the anchored help opened by the info button.
    @NonNull private final View statusRow;
    @NonNull private final View statusLine;
    @NonNull private final View unsupportedLine;
    @NonNull private final ImageView statusIcon;
    @NonNull private final TextView statusText;
    @NonNull private final View unsupportedInfo;
    @Nullable private PopupWindow refreshHelp;
    @Nullable private PopupWindow overflowMenu;
    @Nullable private String refreshHelpBody;

    // Set by applyRequestCapability(): the friend's phone has said it can't answer Refresh requests,
    // and whether we're still re-checking that before saying so.
    private boolean requestsUnsupported;
    // The last text shown in the status row, so a change can fade in instead of snapping.
    @Nullable private CharSequence lastStatus;

    @UiThread
    public InfoPanel(@NonNull ConstraintLayout root, @NonNull Context ctx, @NonNull Listener listener) {
        this.panel = root;
        this.listener = listener;
        this.context = ctx;
        panel.setClipToOutline(true);
        panel.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getContext().getResources().getDimension(R.dimen.eight));
            }
        });

        address = root.findViewById(R.id.address);
        if (address == null) {
            throw new IllegalArgumentException("'address' TextView is missing");
        }
        // The address is the "Open in Maps" link (it used to live in the ⋮ menu).
        address.setOnClickListener(v -> {
            FriendRecord friend = getFriend();
            if (friend != null && currLoc != null) {
                listener.onInfoPanelOpenInMaps(xyz.zood.george.Nicknames.displayName(friend.user), currLoc);
            }
        });

        battery = root.findViewById(R.id.battery);
        if (battery == null) {
            throw new IllegalArgumentException("'battery' TextView is missing");
        }
        battery.setCompoundDrawablePadding((int) ctx.getResources().getDimension(R.dimen.four));

        batteryIcon = root.findViewById(R.id.battery_icon);
        if (batteryIcon == null) {
            throw new IllegalArgumentException("'batteryIcon' is missing");
        }

        bearing = root.findViewById(R.id.bearing);
        if (bearing == null) {
            throw new IllegalArgumentException("'bearing' is missing");
        }

        motion = root.findViewById(R.id.motion);
        if (motion == null) {
            throw new IllegalArgumentException("'motion' is missing");
        }

        root.findViewById(R.id.info_close).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onInfoPanelCloseRequested();
            }
        });

        overflowButton = root.findViewById(R.id.info_overflow);
        if (overflowButton == null) {
            throw new IllegalArgumentException("'infoOverflow is missing");
        }
        overflowButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onInfoOverflowClicked();
            }
        });

        unsupportedLabel = root.findViewById(R.id.unsupported_label);
        refreshButton = root.findViewById(R.id.refresh_button);
        if (refreshButton == null) {
            throw new IllegalArgumentException("'refreshButton is missing");
        }
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onRefreshClicked();
            }
        });

        statusRow = root.findViewById(R.id.status_row);
        statusLine = root.findViewById(R.id.status_line);
        unsupportedLine = root.findViewById(R.id.unsupported_line);
        statusIcon = root.findViewById(R.id.status_icon);
        statusText = root.findViewById(R.id.status_text);
        unsupportedInfo = root.findViewById(R.id.unsupported_info);
        DeviceStatusProbe.addListener(deviceStatusListener);
        if (statusRow == null || statusLine == null || unsupportedLine == null || statusIcon == null
                || statusText == null || unsupportedInfo == null) {
            throw new IllegalArgumentException("status views are missing");
        }
        unsupportedInfo.setOnClickListener(this::showRefreshHelp);
        panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) {
                dismissRefreshHelp();
                if (overflowMenu != null) overflowMenu.dismiss();
            }
        });

        refreshProgressBar = root.findViewById(R.id.refresh_progress_bar);
        if (refreshProgressBar == null) {
            throw new IllegalArgumentException("'refreshProgressBar' is missing ");
        }

        shareSwitch = root.findViewById(R.id.share_switch);
        if (shareSwitch == null) {
            throw new IllegalArgumentException("'share_switch' SwitchCompat is missing");
        }

        shareSwitchLabel = root.findViewById(R.id.share_switch_label);
        if (shareSwitchLabel == null) {
            throw new IllegalArgumentException("'share_switch_label is missing");
        }

        incomingTemporaryStatus = root.findViewById(R.id.incoming_temporary_status);
        outgoingTemporaryStatus = root.findViewById(R.id.outgoing_temporary_status);
        temporaryShareButton = root.findViewById(R.id.temporary_share_button);
        temporaryShareButton.setOnClickListener(view -> {
            FriendRecord friend = currFriend;
            if (friend != null) xyz.zood.george.TemporaryShareDialog.show(context, friend,
                    this::updateTemporarySharing);
        });

        platformIcon = root.findViewById(R.id.friend_platform);
        root.findViewById(R.id.edit_nickname).setOnClickListener(view -> editNickname());
        xyz.zood.george.Nicknames.observe(namesChanged);
        username = root.findViewById(R.id.username);
        if (username == null) {
            throw new IllegalArgumentException("'username' TextView is missing");
        }
        friendAvatar = root.findViewById(R.id.friend_avatar);
        nicknameEditorHost = root.findViewById(R.id.nickname_editor);
        nicknameEditor = new InlineNameEditor(context, R.style.Zood_Headline6, R.string.nickname_optional, value -> {
            FriendRecord friend = getFriend();
            if (friend != null && !value.equals(initialNickname)) {
                xyz.zood.george.Nicknames.setLocal(friend.user.userId, value);
            }
            closeNicknameEditor();
            updateDisplayName();
        }, this::closeNicknameEditor);
        nicknameEditor.onDraftChanged(() -> {
            if (initialNickname != null) {
                listener.onInfoPanelNicknameDraftChanged(getFriendId(), nicknameEditor.draft());
            }
        });
        nicknameEditorHost.addView(nicknameEditor, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        username.setOnClickListener(view -> editNickname());
    }

    @UiThread
    private void updateRefreshButton() {
        applyRequestCapability();
        boolean sharing = currFriend != null && currFriend.receivingBoxId != null;
        setRefreshShown(sharing ? View.VISIBLE : View.INVISIBLE);
        refreshButton.setEnabled(sharing && !UpdateStatusTracker.isPending(currFriend.id));
    }

    // region Status row

    /**
     * Picks the one line shown under the address. Request progress wins over the plain update time,
     * because it's what the person is waiting on right after tapping Refresh.
     */
    @UiThread
    private void updateStatusRow(long now) {
        FriendRecord friend = currFriend;
        if (friend == null || (friend.receivingBoxId == null && currLoc == null)) {
            // Not sharing with us: the address line already says so.
            statusRow.setVisibility(View.GONE);
            lastStatus = null;
            return;
        }

        boolean showCheck = false;
        boolean showInfo = false;
        int infoLabel = R.string.on_demand_refresh_unsupported;
        @ColorRes int color = R.color.text_tertiary;
        CharSequence text;

        UpdateStatusTracker.State state = UpdateStatusTracker.getFriendState(friend.id);
        Long answeredAt = UpdateStatusTracker.getResponseTime(friend.id);
        boolean justUpdated = state == UpdateStatusTracker.State.RequestFulfilled
                && answeredAt != null && now - answeredAt < UPDATED_CHECK_DURATION;

        boolean locationDisabled = xyz.zood.george.FriendDevices.reportsLocationDisabled(context, friend.user.userId);
        friendAvatar.setStatusBadges(locationDisabled, currLoc != null && currLoc.isRecentlyReportedLowBattery(now));
        if (locationDisabled) {
            String disabled = context.getString(R.string.location_services_off);
            text = currLoc == null ? disabled : disabled + "\n" + updatedText(currLoc.time, now);
        } else if (justUpdated) {
            text = context.getString(R.string.updated);
            showCheck = true;
            color = R.color.zood_green;
            // Come back when the check has had its moment and fade into the regular time.
            long id = showId;
            App.runOnUiThread(() -> {
                if (showId == id) {
                    updateStatusRow(System.currentTimeMillis());
                }
            }, UPDATED_CHECK_DURATION - (now - answeredAt) + 50);
        } else if (state == UpdateStatusTracker.State.Requested) {
            text = context.getString(R.string.requesting_ellipsis);
        } else if (state == UpdateStatusTracker.State.RequestAcknowledged) {
            text = context.getString(R.string.getting_their_location_ellipsis);
        } else if (state == UpdateStatusTracker.State.RequestedAndUnresponsive) {
            String noUpdate = context.getString(R.string.no_new_location);
            text = currLoc == null ? noUpdate : noUpdate + "\n" + updatedText(currLoc.time, now);
            color = R.color.zood_orange;
            showInfo = true;
            infoLabel = R.string.refresh_no_response_help;
        } else if (state == UpdateStatusTracker.State.RequestDenied) {
            text = currLoc == null ? context.getString(R.string.no_new_location) : updatedText(currLoc.time, now);
            showInfo = true;
            infoLabel = R.string.refresh_no_response_help;
        } else if (requestsUnsupported) {
            text = currLoc == null ? "" : updatedText(currLoc.time, now);
            showInfo = true;
        } else if (currLoc != null) {
            text = updatedText(currLoc.time, now);
        } else {
            // Waiting for their first location: the address line already says so.
            statusRow.setVisibility(View.GONE);
            lastStatus = null;
            return;
        }

        statusRow.setVisibility(View.VISIBLE);
        statusIcon.setVisibility(showCheck ? View.VISIBLE : View.GONE);
        statusLine.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
        unsupportedLine.setVisibility(showInfo ? View.VISIBLE : View.GONE);
        unsupportedLabel.setText(infoLabel);
        if (showInfo) {
            refreshHelpBody = refreshHelpText(friend);
        } else {
            refreshHelpBody = null;
            dismissRefreshHelp();
        }
        statusText.setTextColor(ContextCompat.getColor(context, color));
        statusText.setText(text);
        CharSequence status = showInfo ? text + "\n" + context.getString(infoLabel) : text;
        if (lastStatus != null && !lastStatus.toString().contentEquals(status)) {
            statusRow.setAlpha(0f);
            statusRow.animate().alpha(1f).setDuration(250).start();
        }
        lastStatus = status;
    }

    /** "Updated 5 min. ago" today; an older update gets a date so it can't be mistaken for a recent one. */
    @NonNull
    private String updatedText(long time, long now) {
        var temporary = currFriend == null ? null : xyz.zood.george.TemporaryFriendShares.get(currFriend, false);
        boolean retainedLocation = currFriend != null && currFriend.receivingBoxId == null
                && temporary != null && !temporary.live(now);
        boolean lastKnown = retainedLocation || now - time > FriendLocation.RECENT_LOCATION_MS
                || (currFriend != null && xyz.zood.george.FriendDevices.reportsLocationDisabled(context, currFriend.user.userId));
        if (!lastKnown && time >= now - DateUtils.MINUTE_IN_MILLIS) {
            return context.getString(R.string.updated_just_now);
        }
        CharSequence when;
        if (DateUtils.isToday(time)) {
            when = DateUtils.getRelativeTimeSpanString(time, now,
                    DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE);
        } else {
            when = xyz.zood.george.DisplayDate.format(context, time);
        }
        return context.getString(lastKnown ? R.string.last_known_time : R.string.updated_time_msg, when);
    }

    // endregion

    // region Address

    /**
     * Shows the address as a Maps link: underlined in its normal color, with a small map glyph that
     * takes space on the first line only, so wrapped lines still start at the card's left padding.
     */
    @UiThread
    private void setAddressLink(@NonNull CharSequence text) {
        SpannableStringBuilder link = new SpannableStringBuilder();
        Drawable glyph = AppCompatResources.getDrawable(context, R.drawable.ic_map_20dp);
        if (glyph != null) {
            glyph = glyph.mutate();
            // About one line of text tall, never bigger.
            int size = Math.round(address.getTextSize());
            glyph.setBounds(0, 0, size, size);
            glyph.setTint(address.getCurrentTextColor());
            link.append(" ", new ImageSpan(glyph, ImageSpan.ALIGN_CENTER), 0);
            link.append(' ');
        }
        int start = link.length();
        link.append(text);
        link.setSpan(new UnderlineSpan(), start, link.length(), 0);
        address.setText(link);
        address.setClickable(true);
        address.setContentDescription(text + ". " + context.getString(R.string.open_address_in_maps));
    }

    /** A plain message in the address slot ("Waiting for location…"), which isn't a link. */
    @UiThread
    private void setAddressMessage(@StringRes int message) {
        address.setText(message);
        address.setClickable(false);
        address.setContentDescription(null);
    }

    // endregion

    @Nullable
    @UiThread
    public FriendRecord getFriend() {
        return currFriend;
    }

    @UiThread
    public long getFriendId() {
        if (currFriend != null) {
            return currFriend.id;
        }

        return -1;
    }

    @UiThread
    public void hide() {
        closeNicknameEditor();
        dismissRefreshHelp();
        showId++;   // needs to be incremented here as well
        currFriend = null;
        currLoc = null;

        slidePanel(-panel.getRight(), -1000);
    }

    private void slidePanel(float x, float velocity) {
        if (panelSlide != null) panelSlide.cancel();
        if (panel.getTranslationX() == x) return;
        SpringForce spring = new SpringForce(x)
                .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM);
        panelSlide = new SpringAnimation(panel, DynamicAnimation.TRANSLATION_X)
                .setSpring(spring).setStartVelocity(velocity);
        panelSlide.start();
    }

    @UiThread
    public boolean isHidden() {
        return panel.getTranslationX() != 0;
    }

    @UiThread
    private void onInfoOverflowClicked() {
        FriendRecord friend = getFriend();
        if (friend == null) return;
        if (overflowMenu != null) overflowMenu.dismiss();

        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(6), 0, dp(6));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(list);
        int width = Math.min(dp(270), panel.getWidth() - dp(16));
        PopupWindow popup = new PopupWindow(scroll, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(16));
        background.setColor(context.getColor(R.color.surface_high));
        popup.setBackgroundDrawable(background);
        popup.setElevation(dp(8));
        overflowMenu = popup;
        popup.setOnDismissListener(() -> {
            if (overflowMenu == popup) overflowMenu = null;
        });

        addOverflowAction(list, R.string.remove_and_block, R.drawable.ic_open_palm_24dp,
                () -> { popup.dismiss(); listener.onInfoPanelBlockFriend(friend); });
        addOverflowAction(list, R.string.remove_friend, R.drawable.ic_menu_person_remove,
                () -> { popup.dismiss(); listener.onInfoPanelRemoveFriend(friend); });
        addOverflowAction(list, R.string.view_safety_number, R.drawable.ic_menu_safety,
                () -> { popup.dismiss(); listener.onInfoPanelViewSafetyNumber(friend); });
        TextView usernameRow = menuRow(context.getString(R.string.view_username), R.drawable.ic_menu_at);
        list.addView(usernameRow);
        String handle = xyz.zood.george.Usernames.display(friend.user.username);
        TextView copyRow = menuRow(handle, R.drawable.ic_copy_username);
        copyRow.setPaddingRelative(dp(28), dp(7), dp(16), dp(7));
        copyRow.setVisibility(View.GONE);
        list.addView(copyRow);
        setUsernameExpansion(usernameRow, false);
        usernameRow.setOnClickListener(view -> {
            boolean expanded = copyRow.getVisibility() != View.VISIBLE;
            copyRow.setVisibility(expanded ? View.VISIBLE : View.GONE);
            setUsernameExpansion(usernameRow, expanded);
            // Re-place right away, so the longer menu never runs under the navigation bar.
            placeOverflowMenu(popup, list, width, true);
        });
        copyRow.setOnClickListener(view -> {
            android.content.ClipboardManager clipboard = context.getSystemService(android.content.ClipboardManager.class);
            if (clipboard != null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                    context.getString(R.string.copy_username), handle));
            if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.username_copied, Toast.LENGTH_SHORT).show();
        });
        boolean linked = LinkedContacts.name(friend.user.userId) != null;
        addOverflowAction(list, linked ? R.string.manage_linked_contact : R.string.link_contact, R.drawable.ic_menu_contact,
                () -> { popup.dismiss(); listener.onInfoPanelLinkContact(friend); });
        placeOverflowMenu(popup, list, width, false);
    }

    /**
     * Opens the menu above the ⋮ button (so it never covers the friend's details below it), or below when
     * there isn't room above. Space is measured inside the system bars, so no option sits under the status
     * bar or the navigation buttons; a menu taller than the room scrolls.
     */
    private void placeOverflowMenu(PopupWindow popup, LinearLayout list, int width, boolean update) {
        list.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        int wanted = list.getMeasuredHeight();
        View root = panel.getRootView();
        androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(root);
        androidx.core.graphics.Insets bars = insets == null ? androidx.core.graphics.Insets.NONE
                : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                        | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
        int[] rootOnScreen = new int[2];
        root.getLocationOnScreen(rootOnScreen);
        int[] anchor = new int[2];
        overflowButton.getLocationOnScreen(anchor);
        int gap = dp(4);
        int top = rootOnScreen[1] + bars.top + gap;
        int bottom = rootOnScreen[1] + root.getHeight() - bars.bottom - gap;
        int roomAbove = anchor[1] - gap - top;
        int roomBelow = bottom - (anchor[1] + overflowButton.getHeight() + gap);
        boolean above = wanted <= roomAbove || roomAbove >= roomBelow;
        int height = Math.min(wanted, Math.max(dp(96), above ? roomAbove : roomBelow));
        int y = above ? anchor[1] - gap - height : anchor[1] + overflowButton.getHeight() + gap;
        int right = anchor[0] + overflowButton.getWidth();
        int x = Math.max(rootOnScreen[0] + bars.left + gap,
                Math.min(right - width, rootOnScreen[0] + root.getWidth() - bars.right - gap - width));
        if (update) {
            popup.update(x, y, width, height);
        } else {
            popup.setHeight(height);
            popup.showAtLocation(root, android.view.Gravity.TOP | android.view.Gravity.START, x, y);
        }
    }

    private void setUsernameExpansion(TextView row, boolean expanded) {
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_menu_at, 0,
                expanded ? R.drawable.ic_menu_expand_less : R.drawable.ic_menu_expand_more, 0);
        androidx.core.view.ViewCompat.setStateDescription(row, context.getString(expanded ? R.string.menu_expanded : R.string.menu_collapsed));
    }

    private void addOverflowAction(LinearLayout list, int label, int icon, Runnable action) {
        TextView row = menuRow(context.getString(label), icon);
        if (label == R.string.remove_and_block || label == R.string.remove_friend) {
            int color = context.getColor(R.color.action_destructive);
            row.setTextColor(color);
            row.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));
        }
        row.setOnClickListener(view -> action.run());
        list.addView(row);
    }

    private TextView menuRow(String title, int icon) {
        TextView row = new TextView(context);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        row.setTextColor(context.getColor(R.color.text_primary));
        row.setText(title);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(48));
        row.setPaddingRelative(dp(16), dp(7), dp(16), dp(7));
        row.setCompoundDrawablePadding(dp(12));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        row.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(context.getColor(R.color.text_secondary)));
        TypedValue selectable = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true);
        row.setBackgroundResource(selectable.resourceId);
        row.setFocusable(true);
        return row;
    }

    /**
     * Shows, hides (keeping its space) or removes Refresh. When it's removed because on-demand refresh is
     * unsupported, the card condenses: the sharing switch moves up under the status line instead of
     * staying centered on an empty gap.
     */
    @UiThread
    private void setRefreshShown(int visibility) {
        if (refreshButton.getVisibility() == visibility) return;
        refreshButton.setVisibility(visibility);
        androidx.constraintlayout.widget.ConstraintSet set = new androidx.constraintlayout.widget.ConstraintSet();
        set.clone(panel);
        set.clear(R.id.share_switch, androidx.constraintlayout.widget.ConstraintSet.TOP);
        set.clear(R.id.share_switch, androidx.constraintlayout.widget.ConstraintSet.BOTTOM);
        set.clear(R.id.status_row, androidx.constraintlayout.widget.ConstraintSet.END);
        if (visibility == View.GONE) {
            // Condensed: the status lines sit to the left of the sharing switch, so "Unsupported (?)" ends
            // up in the card's bottom-left corner with the switch beside it.
            set.connect(R.id.share_switch, androidx.constraintlayout.widget.ConstraintSet.BOTTOM,
                    R.id.status_row, androidx.constraintlayout.widget.ConstraintSet.BOTTOM);
            set.connect(R.id.status_row, androidx.constraintlayout.widget.ConstraintSet.END,
                    R.id.share_switch_label, androidx.constraintlayout.widget.ConstraintSet.START, dp(8));
        } else {
            set.connect(R.id.status_row, androidx.constraintlayout.widget.ConstraintSet.END,
                    androidx.constraintlayout.widget.ConstraintSet.PARENT_ID, androidx.constraintlayout.widget.ConstraintSet.END, dp(16));
            set.connect(R.id.share_switch, androidx.constraintlayout.widget.ConstraintSet.TOP,
                    R.id.refresh_button, androidx.constraintlayout.widget.ConstraintSet.TOP);
            set.connect(R.id.share_switch, androidx.constraintlayout.widget.ConstraintSet.BOTTOM,
                    R.id.refresh_button, androidx.constraintlayout.widget.ConstraintSet.BOTTOM);
        }
        set.applyTo(panel);
    }

    private int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** Refresh stays available when the other device reports a limitation. */
    @UiThread
    private void applyRequestCapability() {
        FriendRecord friend = currFriend;
        FriendDevices.Device device = friend == null ? null : FriendDevices.get(context, friend.user.userId);
        platformIcon.setVisibility(device == null || device.platform == null ? View.GONE : View.VISIBLE);
        if (device != null && device.platform != null) {
            platformIcon.setImageResource(device.isIPhone() ? R.drawable.ic_platform_apple : R.drawable.ic_platform_android);
            platformIcon.setContentDescription(context.getString(device.isIPhone() ? R.string.apple_device : R.string.android_device));
        }
        boolean reportedUnavailable = friend != null && friend.receivingBoxId != null
                && device != null && device.cannotAnswerRequests();
        if (reportedUnavailable) DeviceStatusProbe.probeIfNeeded(context, friend);
        requestsUnsupported = reportedUnavailable && DeviceStatusProbe.isConfirmedUnavailable(friend.user.userId);

    }

    /** A friend's device status changed or a check finished: redraw Refresh / Unsupported for the open friend. */
    private final DeviceStatusProbe.Listener deviceStatusListener = new DeviceStatusProbe.Listener() {
        @Override
        public void onDeviceStatusChanged(@NonNull byte[] userId) {
            FriendRecord friend = currFriend;
            if (friend == null || !java.util.Arrays.equals(friend.user.userId, userId)) {
                return;
            }
            updateRefreshButton();
            updateStatusRow(System.currentTimeMillis());
        }
    };

    @UiThread
    private void onRefreshClicked() {
        final FriendRecord friend = getFriend();
        if (friend == null || friend.receivingBoxId == null || UpdateStatusTracker.isPending(friend.id)) return;
        listener.onInfoPanelLocationRequested(friend);
    }

    @UiThread
    public void refreshSharingGrant(@NonNull FriendRecord friend) {
        show(friend, currLoc);
    }

    @UiThread
    /** The friend's photo (contact or shared), or their initial while it loads or when they have none. */
    private void bindAvatar(@NonNull FriendRecord friend) {
        friendAvatar.setStatusBadges(false, false);
        friendAvatar.setUsername(xyz.zood.george.Nicknames.avatarName(friend.user));
        Object request = new Object();
        friendAvatar.setTag(request);
        Context appContext = context.getApplicationContext();
        int size = context.getResources().getDimensionPixelSize(R.dimen.friend_card_avatar);
        App.runInBackground(() -> {
            var photo = io.pijun.george.view.AvatarRenderer.loadFriendPhoto(appContext, friend.user, size);
            App.runOnUiThread(() -> {
                if (friendAvatar.getTag() == request) friendAvatar.setImage(photo);
            });
        });
    }

    public void show(@NonNull FriendRecord friend, @Nullable FriendLocation loc) {
        if (currFriend == null) slidePanel(0, 1000);

        if (currFriend == null || currFriend.id != friend.id) {
            friendAvatar.setImage(null);   // don't show the previous friend's photo while this one loads
            closeNicknameEditor();
            dismissRefreshHelp();
            lastStatus = null;  // a different friend: don't fade from the previous friend's status
        }
        currFriend = friend;
        currLoc = loc;
        showId++;

        // common stuff
        username.setText(xyz.zood.george.Nicknames.displayName(friend.user));
        bindAvatar(friend);
        applySharingState(friend);

        // If they're not sharing with us
        if (friend.receivingBoxId == null && loc == null) {
            // show the empty state and get out of here
            setAddressMessage(incomingTemporaryLive ? R.string.waiting_for_location_ellipsis : R.string.not_sharing_with_you);
            refreshProgressBar.setVisibility(View.INVISIBLE);
            setRefreshShown(View.INVISIBLE);
            dismissRefreshHelp();
            updateStatusRow(System.currentTimeMillis());
            bearing.setVisibility(View.GONE);
            motion.setVisibility(View.GONE);
            battery.setVisibility(View.INVISIBLE);
            batteryIcon.setVisibility(View.INVISIBLE);
            return;
        }

        // If we don't have location info yet (from a new friend)
        if (loc == null) {
            setAddressMessage(R.string.waiting_for_location_ellipsis);
            updateRefreshButton();
            updateRefreshProgressBarState(friend.id);
            bearing.setVisibility(View.GONE);
            motion.setVisibility(View.GONE);
            battery.setVisibility(View.INVISIBLE);
            batteryIcon.setVisibility(View.INVISIBLE);
            return;
        }

        // == They are sharing with us ==
        long now = System.currentTimeMillis();
        updateRefreshButton();
        updateStatusRow(now);

        // refresh status
        updateRefreshProgressBarState(loc.friendId);

        // friend activity info
        @DrawableRes int movement = 0;
        switch (loc.movement) {
            case Bicycle:
                movement = R.drawable.ic_sharp_bike_20dp;
                break;
            case OnFoot:
            case Running:
            case Walking:
                movement = R.drawable.ic_sharp_walk_20dp;
                break;
            case Vehicle:
                movement = R.drawable.ic_sharp_car_20dp;
                break;
            default:
                break;
        }
        if (movement != 0) {
            motion.setImageResource(movement);
            motion.setVisibility(View.VISIBLE);
        } else {
            motion.setImageBitmap(null);
            motion.setVisibility(View.GONE);
        }

        // friend bearing
        if (loc.bearing != null) {
            bearing.setVisibility(View.VISIBLE);
            bearing.setRotation(loc.bearing);
        } else {
            bearing.setVisibility(View.GONE);
        }

        // battery status
        if (loc.batteryLevel != null) {
            battery.setText(context.getString(R.string.battery_percent_msg, loc.batteryLevel));
            @DrawableRes int batteryImg;
            if (loc.batteryCharging != null && loc.batteryCharging) {
                if (loc.batteryLevel >= 95) {
                    batteryImg = R.drawable.ic_sharp_battery_charging_full_20dp;
                } else if (loc.batteryLevel >= 85) {
                    batteryImg = R.drawable.ic_sharp_battery_charging_90_20dp;
                } else if (loc.batteryLevel >= 70) {
                    batteryImg = R.drawable.ic_sharp_battery_charging_80_20dp;
                } else if (loc.batteryLevel >= 55) {
                    batteryImg = R.drawable.ic_sharp_battery_charging_60_20dp;
                } else if (loc.batteryLevel >= 40) {
                    batteryImg = R.drawable.ic_sharp_battery_charging_50_20dp;
                } else if (loc.batteryLevel >= 25) {
                    batteryImg = R.drawable.ic_sharp_battery_charging_30_20dp;
                } else {
                    batteryImg = R.drawable.ic_sharp_battery_charging_20_20dp;
                }
            } else {
                if (loc.batteryLevel >= 95) {
                    batteryImg = R.drawable.ic_sharp_battery_full_20dp;
                } else if (loc.batteryLevel >= 85) {
                    batteryImg = R.drawable.ic_sharp_battery_90_20dp;
                } else if (loc.batteryLevel >= 70) {
                    batteryImg = R.drawable.ic_sharp_battery_80_20dp;
                } else if (loc.batteryLevel >= 55) {
                    batteryImg = R.drawable.ic_sharp_battery_60_20dp;
                } else if (loc.batteryLevel >= 40) {
                    batteryImg = R.drawable.ic_sharp_battery_50_20dp;
                } else if (loc.batteryLevel >= 25) {
                    batteryImg = R.drawable.ic_sharp_battery_30_20dp;
                } else {
                    batteryImg = R.drawable.ic_sharp_battery_20_20dp;
                }
            }
            Drawable drawable = AppCompatResources.getDrawable(context, batteryImg);
            batteryIcon.setImageDrawable(drawable);
            battery.setVisibility(View.VISIBLE);
            batteryIcon.setVisibility(View.VISIBLE);
        } else {
            battery.setText(null);
            batteryIcon.setImageDrawable(null);
            battery.setVisibility(View.INVISIBLE);
            batteryIcon.setVisibility(View.INVISIBLE);
        }

        // the address
        RevGeocoding rg = ReverseGeocodingCache.get(loc.latitude, loc.longitude);
        if (rg != null) {
            setAddressLink(rg.getAddress());
        } else {
            setAddressMessage(R.string.loading_ellipsis);
            ReverseGeocodingCache.fetch(context, loc.latitude, loc.longitude, new ReverseGeocodingCache.OnCachedListener() {
                @Override
                public void onReverseGeocodingCached(@Nullable RevGeocoding rg) {
                    if (currLoc == null) {
                        return;
                    }
                    if (currLoc.latitude == loc.latitude && currLoc.longitude == loc.longitude) {
                        if (rg != null) {
                            setAddressLink(rg.getAddress());
                        } else {
                            setAddressLink(formatCoordinates(loc.latitude, loc.longitude));
                        }
                    }
                }
            });
        }

        App.runOnUiThread(new InfoPanelRefresher(showId), REFRESH_INTERVAL);
    }

    @NonNull
    private static String formatCoordinates(double lat, double lng) {
        // Always use a '.' decimal separator, so it can't be confused with the ',' between the values
        return String.format(Locale.US, "%.5f, %.5f", lat, lng);
    }

    @UiThread
    public void updateFriendRecord(@NonNull FriendRecord update) {
        if (currFriend == null) {
            return;
        }

        if (currFriend.id == update.id) {
            currFriend = update;
            // Refresh the switch and its label too; otherwise the label kept saying "Not sharing" after
            // sharing was turned on until the panel was closed and reopened.
            applySharingState(update);
        }
    }

    @UiThread
    private void applySharingState(@NonNull FriendRecord friend) {
        shareSwitch.setOnCheckedChangeListener(null);
        shareSwitch.setChecked(friend.sendingBoxId != null);
        shareSwitch.setOnCheckedChangeListener(shareCheckedChangeListener);
        updateTemporarySharing();
    }

    @UiThread
    public void updateTemporarySharing() {
        FriendRecord friend = currFriend;
        if (friend == null) return;
        long now = System.currentTimeMillis();
        var incoming = xyz.zood.george.TemporaryFriendShares.get(friend, false);
        var outgoing = xyz.zood.george.TemporaryFriendShares.get(friend, true);
        boolean live = incoming != null && incoming.live(now);
        if (incomingTemporaryLive != live) {
            incomingTemporaryLive = live;
            if (friend.receivingBoxId == null) {
                if (currLoc == null) {
                    setAddressMessage(live ? R.string.waiting_for_location_ellipsis : R.string.not_sharing_with_you);
                }
                updateStatusRow(now);
            }
        }
        boolean outgoingVisible = outgoing != null && outgoing.visible(now);
        boolean incomingVisible = incoming != null && incoming.visible(now)
                && (live || incoming.hasLocation());
        setTemporaryStatus(incomingTemporaryStatus, incomingVisible ? incoming : null, false, now);
        setTemporaryStatus(outgoingTemporaryStatus, outgoingVisible ? outgoing : null, true, now);
        shareSwitch.setVisibility(outgoingVisible ? View.GONE : View.VISIBLE);
        shareSwitchLabel.setVisibility(outgoingVisible ? View.GONE : View.VISIBLE);
        if (outgoingTemporaryVisible != outgoingVisible) {
            outgoingTemporaryVisible = outgoingVisible;
            var layout = (ConstraintLayout.LayoutParams) refreshButton.getLayoutParams();
            layout.topToBottom = outgoingVisible ? R.id.outgoing_temporary_status : R.id.temporary_share_button;
            layout.topMargin = outgoingVisible ? Math.round(8 * context.getResources().getDisplayMetrics().density) : 0;
            refreshButton.setLayoutParams(layout);
        }
        temporaryShareButton.setVisibility(friend.sendingBoxId == null ? View.VISIBLE : View.GONE);
        int label = !outgoingVisible ? R.string.temporary_share_title
                : outgoing.live(now) ? R.string.temporary_share_end : R.string.temporary_share_hide_last;
        CharSequence title = context.getText(label);
        if (!android.text.TextUtils.equals(temporaryShareButton.getText(), title)) {
            temporaryShareButton.setText(title);
            xyz.zood.george.Buttons.filled(temporaryShareButton,
                    outgoingVisible ? R.color.action_destructive : R.color.action_blue);
        }
    }

    private void setTemporaryStatus(TextView view, xyz.zood.george.TemporaryFriendShares.Share share,
                                    boolean outgoing, long now) {
        if (share == null) {
            view.setVisibility(View.GONE);
            return;
        }
        StringBuilder text = new StringBuilder(context.getString(outgoing
                ? R.string.temporary_share_yours : R.string.temporary_share_theirs));
        int headingLength = text.length();
        if (share.live(now)) {
            text.append('\n').append(context.getString(R.string.temporary_share_live_until,
                    xyz.zood.george.DisplayDate.format(context, share.end)));
        }
        if (share.visibleUntil > share.end) {
            text.append('\n').append(context.getString(R.string.temporary_share_last_until,
                    xyz.zood.george.DisplayDate.format(context, share.visibleUntil)));
        }
        if (!android.text.TextUtils.equals(view.getText(), text)) {
            var styled = new SpannableStringBuilder(text);
            styled.setSpan(new UnderlineSpan(), 0, headingLength, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            view.setText(styled);
        }
        view.setVisibility(View.VISIBLE);
    }

    @UiThread
    public void updateRefreshProgressBarState(long friendId) {
        UpdateStatusTracker.State status = UpdateStatusTracker.getFriendState(friendId);

        int vis;
        @ColorRes int colorId = 0;
        switch (status) {
            case NotRequested:
                vis = View.GONE;
                break;
            case Requested:
                vis = View.VISIBLE;
                colorId = R.color.zood_canary;
                break;
            case RequestAcknowledged:
                vis = View.VISIBLE;
                colorId = R.color.zood_blue;
                break;
            case RequestFulfilled:
                vis = View.GONE;
                break;
            default:
                vis = View.GONE;
                break;
        }
        if (colorId != 0) {
            DrawableCompat.setTint(refreshProgressBar.getIndeterminateDrawable(),
                    ContextCompat.getColor(context, colorId));
        }
        refreshProgressBar.setVisibility(vis);
        if (currFriend != null && currFriend.id == friendId) {
            updateRefreshButton();
            updateStatusRow(System.currentTimeMillis());
        }
    }

    private final CompoundButton.OnCheckedChangeListener shareCheckedChangeListener = new CompoundButton.OnCheckedChangeListener() {
        @Override
        public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
            if (currFriend == null) {
                L.i("Share switch changed, but no FriendRecord found");
                return;
            }

            listener.onInfoPanelShareToggled(currFriend, isChecked);
        }
    };

    private String refreshHelpText(FriendRecord friend) {
        var device = xyz.zood.george.FriendDevices.get(context, friend.user.userId);
        int recipientHelp = device == null || device.platform == null ? R.string.refresh_recipient_unknown
                : device.isIPhone() ? R.string.unsupported_iphone_body : R.string.unsupported_android_body;
        String recipient = context.getString(recipientHelp, xyz.zood.george.Nicknames.displayName(friend.user));
        int senderHelp = PushRelay.OFF.equals(PushRelay.delivery(context))
                ? (BuildConfig.FLAVOR.equals("github") ? R.string.refresh_sender_libre_off : R.string.refresh_sender_play_off)
                : (BuildConfig.FLAVOR.equals("github") ? R.string.refresh_sender_libre_push : R.string.refresh_sender_play_push);
        return recipient + "\n\n" + context.getString(senderHelp);
    }

    private void showRefreshHelp(View anchor) {
        if (refreshHelpBody == null) return;
        dismissRefreshHelp();
        View content = android.view.LayoutInflater.from(context).inflate(R.layout.refresh_help_popup, null);
        TextView message = content.findViewById(R.id.refresh_help_body);
        message.setText(refreshHelpBody);
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.min(Math.round(300 * density), panel.getWidth() - Math.round(16 * density));
        refreshHelp = new PopupWindow(content, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        refreshHelp.setBackgroundDrawable(context.getDrawable(R.drawable.bg_folder_preview));
        refreshHelp.setElevation(8 * density);
        refreshHelp.setOutsideTouchable(true);
        // Above the (?) button, measured first so none of the text is cut off, and kept on screen.
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        int height = content.getMeasuredHeight();
        refreshHelp.setHeight(height);
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        int margin = Math.round(8 * density);
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int x = Math.max(margin, Math.min(at[0] + anchor.getWidth() / 2 - width / 2, screenWidth - margin - width));
        int y = Math.max(margin, at[1] - height - Math.round(4 * density));
        refreshHelp.showAtLocation(anchor.getRootView(), android.view.Gravity.TOP | android.view.Gravity.START, x, y);
    }

    private void dismissRefreshHelp() {
        if (refreshHelp != null) {
            refreshHelp.dismiss();
            refreshHelp = null;
        }
    }

    public interface Listener {
        default void onInfoPanelNicknameDraftChanged(long friendId, @Nullable String draft) {}
        default void onInfoPanelBlockFriend(@NonNull FriendRecord friend) {}
        @UiThread
        void onInfoPanelCloseRequested();
        @UiThread
        void onInfoPanelLocationRequested(@NonNull FriendRecord friend);
        @UiThread
        void onInfoPanelRemoveFriend(@NonNull FriendRecord friend);
        /** Open the friend's last location in a maps app, labeled with the name shown on the card. */
        @UiThread
        void onInfoPanelOpenInMaps(@NonNull String displayName, @NonNull FriendLocation location);
        /** Link (or relink / unlink) the friend to one of this phone's contacts. */
        @UiThread
        void onInfoPanelLinkContact(@NonNull FriendRecord friend);
        @UiThread
        void onInfoPanelShareToggled(@NonNull FriendRecord friend, boolean shouldShare);
        @UiThread
        void onInfoPanelViewSafetyNumber(@NonNull FriendRecord friend);
    }

    private class InfoPanelRefresher implements UiRunnable {
        private final long id;

        private InfoPanelRefresher(long id) {
            this.id = id;
        }

        @Override
        public void run() {
            if (showId != id) {
                return;
            }

            // update the relative time, and refresh button
            long now = System.currentTimeMillis();
            updateRefreshButton();
            updateStatusRow(now);

            App.runOnUiThread(this, REFRESH_INTERVAL);
        }
    }

}
