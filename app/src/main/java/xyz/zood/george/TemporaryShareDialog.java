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
        TextView retentionDefault = form.findViewById(R.id.temporary_retention_default);
        MaterialButton startButton = form.findViewById(R.id.temporary_start);
        long[] duration = {0};
        long[] end = {selectedForTour ? System.currentTimeMillis() + 1_800_000 : 0};
        long[] retentionEnd = {0};
        long[] retentionDuration = {0};
        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.temporary_share_title))
                .setMessage(context.getString(R.string.temporary_share_intro, name))
                .setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Runnable update = () -> {
            if (end[0] > 0) {
                live.setText(duration[0] > 0 ? formatDuration(context, duration[0])
                        : DisplayDate.format(context, end[0]));
                if (retentionDuration[0] > 0) {
                    retention.setText(formatDuration(context, retentionDuration[0]));
                } else if (retentionEnd[0] > 0) {
                    retention.setText(DisplayDate.format(context, retentionEnd[0]));
                } else {
                    retention.setText(R.string.temporary_share_choose);
                }
                retentionDefault.setVisibility(retentionEnd[0] == 0 && retentionDuration[0] == 0
                        ? View.VISIBLE : View.GONE);
            }
            retentionRow.setVisibility(end[0] > 0 ? View.VISIBLE : View.GONE);
            startButton.setEnabled(duration[0] > 0 || end[0] > System.currentTimeMillis());
        };
        live.setOnClickListener(view -> TimedShareFragment.showTimeEditor(context,
                duration[0] > 0 ? System.currentTimeMillis() + duration[0]
                        : end[0] == 0 ? System.currentTimeMillis() + 1_800_000 : end[0],
                end[0] == 0 || duration[0] > 0, (chosen, selectedDuration) -> {
                    duration[0] = selectedDuration;
                    end[0] = chosen;
                    if (retentionEnd[0] < chosen) retentionEnd[0] = 0;
                    update.run();
                }));
        retention.setOnClickListener(view -> {
            long shareEnd = duration[0] > 0 ? System.currentTimeMillis() + duration[0] : end[0];
            long initial = Math.max(retentionEnd[0], shareEnd + retentionDuration[0]);
            TimedShareFragment.showTimeEditor(context, initial, retentionEnd[0] == 0, shareEnd,
                    (chosen, selectedDuration) -> {
                        retentionDuration[0] = selectedDuration;
                        retentionEnd[0] = selectedDuration == 0 && chosen > shareEnd ? chosen : 0;
                        update.run();
                    });
        });
        startButton.setOnClickListener(view -> {
            long now = System.currentTimeMillis();
            long shareEnd = duration[0] > 0 ? now + duration[0] : end[0];
            if (shareEnd <= now) {
                update.run();
                return;
            }
            long extendBy = retentionEnd[0] == 0 ? retentionDuration[0] : retentionEnd[0] - shareEnd;
            if (extendBy < 0) {
                Toast.makeText(context, R.string.temporary_share_retention_invalid, Toast.LENGTH_SHORT).show();
                return;
            }
            start.run(shareEnd, extendBy);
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
        int days = minutes / 1440;
        return days == 0 ? context.getString(R.string.temporary_share_duration_value, minutes / 60, minutes % 60)
                : context.getString(R.string.temporary_share_duration_with_days, days, (minutes / 60) % 24, minutes % 60);
    }

    interface ShareAction { void run(long end, long retention); }
}
