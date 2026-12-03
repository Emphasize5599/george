package xyz.zood.george;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.util.TypedValue;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import io.pijun.george.App;
import io.pijun.george.database.FriendRecord;

public final class TemporaryShareDialog {
    private TemporaryShareDialog() {}

    public static void show(Context context, FriendRecord friend, Runnable refresh) {
        var share = TemporaryFriendShares.get(friend, true);
        if (share != null && share.visible(System.currentTimeMillis())) {
            confirmStop(context, friend, share, refresh);
            return;
        }
        showEditor(context, Nicknames.displayName(friend.user), false, (end, retain) -> {
            App.runInBackground(() -> {
                boolean started = TemporaryFriendShares.start(friend, end, retain);
                App.runOnUiThread(() -> {
                    if (!started) Toast.makeText(context, R.string.temporary_share_failed, Toast.LENGTH_LONG).show();
                    refresh.run();
                });
            });
        });
    }

    static void manage(Context context, FriendRecord friend, Runnable refresh) {
        var share = TemporaryFriendShares.get(friend, true);
        if (share == null) refresh.run();
        else confirmStop(context, friend, share, refresh);
    }

    static void showEditor(Context context, String name, boolean selectedForTour, ShareAction start) {
        View form = LayoutInflater.from(context).inflate(R.layout.dialog_temporary_friend_share, null);
        var live = (MaterialButton) form.findViewById(R.id.temporary_live_end);
        var retention = (MaterialButton) form.findViewById(R.id.temporary_retention_end);
        View retentionRow = form.findViewById(R.id.temporary_retention_row);
        TextView retentionLabel = form.findViewById(R.id.temporary_retention_label);
        MaterialButton startButton = form.findViewById(R.id.temporary_start);
        long[] duration = {0};
        long[] end = {selectedForTour ? System.currentTimeMillis() + 1_800_000 : 0};
        long[] visible = {end[0] + TemporaryFriendShares.DAY};
        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.temporary_share_title))
                .setMessage(context.getString(R.string.temporary_share_intro, name))
                .setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Runnable update = () -> {
            if (end[0] > 0) {
                live.setText(duration[0] > 0 ? formatDuration(context, duration[0]) : format(context, end[0]));
                retentionLabel.setText(duration[0] > 0
                        ? R.string.temporary_share_retention_estimated : R.string.temporary_share_retention_end);
                retention.setText(format(context, visible[0]));
            }
            retentionRow.setVisibility(end[0] > 0 ? View.VISIBLE : View.GONE);
            startButton.setEnabled(duration[0] > 0 || end[0] > System.currentTimeMillis());
        };
        live.setOnClickListener(view -> TimedShareFragment.showTimeEditor(context,
                duration[0] > 0 ? System.currentTimeMillis() + duration[0]
                        : end[0] == 0 ? System.currentTimeMillis() + 1_800_000 : end[0],
                end[0] == 0 || duration[0] > 0, (chosen, selectedDuration) -> {
                    long retentionDuration = end[0] == 0 ? TemporaryFriendShares.DAY : visible[0] - end[0];
                    duration[0] = selectedDuration;
                    end[0] = chosen;
                    visible[0] = chosen + retentionDuration;
                    update.run();
                }));
        retention.setOnClickListener(view -> TimedShareFragment.pickEndTime(context, visible[0], chosen -> {
            if (chosen < end[0]) {
                Toast.makeText(context, R.string.temporary_share_retention_invalid, Toast.LENGTH_SHORT).show();
                return;
            }
            visible[0] = chosen;
            update.run();
        }));
        startButton.setOnClickListener(view -> {
            long now = System.currentTimeMillis();
            long shareEnd = duration[0] > 0 ? now + duration[0] : end[0];
            if (shareEnd <= now) {
                update.run();
                return;
            }
            start.run(shareEnd, visible[0] - end[0]);
            dialog.dismiss();
        });
        update.run();
    }

    private static void confirmStop(Context context, FriendRecord friend, TemporaryFriendShares.Share share,
                                    Runnable refresh) {
        long now = System.currentTimeMillis();
        if (!share.visible(now)) {
            refresh.run();
            return;
        }
        boolean live = share.live(now);
        int action = live ? R.string.temporary_share_end : R.string.temporary_share_hide_last;
        var container = new LinearLayout(context);
        int inset = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 24,
                context.getResources().getDisplayMetrics()));
        container.setPadding(inset, 0, inset, 0);
        var stop = new MaterialButton(context);
        stop.setText(action);
        stop.setAllCaps(false);
        stop.setTextColor(context.getColor(R.color.action_on_fill));
        stop.setBackgroundTintList(ColorStateList.valueOf(context.getColor(R.color.action_destructive)));
        container.addView(stop, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(action)
                .setMessage(Nicknames.displayName(friend.user))
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        stop.setOnClickListener(view -> {
            dialog.dismiss();
            App.runInBackground(() -> {
                TemporaryFriendShares.stop(friend, share, live);
                App.runOnUiThread(refresh::run);
            });
        });
        var handler = new Handler(Looper.getMainLooper());
        Runnable expire = dialog::dismiss;
        dialog.setOnDismissListener(ignored -> handler.removeCallbacks(expire));
        handler.postDelayed(expire, (live ? share.end : share.visibleUntil) - now);
    }

    private static String formatDuration(Context context, long duration) {
        int minutes = (int) (duration / DateUtils.MINUTE_IN_MILLIS);
        return context.getString(R.string.temporary_share_duration_value, minutes / 60, minutes % 60);
    }

    private static String format(Context context, long time) {
        return DateUtils.formatDateTime(context, time,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME);
    }

    interface ShareAction { void run(long end, long retention); }
}
