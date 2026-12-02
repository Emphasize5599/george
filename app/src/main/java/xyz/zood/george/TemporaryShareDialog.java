package xyz.zood.george;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import io.pijun.george.App;
import io.pijun.george.database.FriendRecord;

public final class TemporaryShareDialog {
    private TemporaryShareDialog() {}

    public static void show(Context context, FriendRecord friend, Runnable refresh) {
        var share = TemporaryFriendShares.get(friend, true);
        if (share != null && share.visible(System.currentTimeMillis())) {
            confirmStop(context, friend, refresh);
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

    static void showEditor(Context context, String name, boolean selectedForTour, ShareAction start) {
        View form = LayoutInflater.from(context).inflate(R.layout.dialog_temporary_friend_share, null);
        var live = (MaterialButton) form.findViewById(R.id.temporary_live_end);
        var retention = (MaterialButton) form.findViewById(R.id.temporary_retention_end);
        View retentionRow = form.findViewById(R.id.temporary_retention_row);
        long[] end = {selectedForTour ? System.currentTimeMillis() + 1_800_000 : 0};
        long[] visible = {end[0] + TemporaryFriendShares.DAY};
        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.temporary_share_title))
                .setMessage(context.getString(R.string.temporary_share_intro, name))
                .setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.temporary_share_start, null)
                .show();
        var startButton = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        startButton.setTextColor(androidx.core.content.ContextCompat.getColorStateList(context, R.color.share_editor_positive));
        Runnable update = () -> {
            if (end[0] > 0) {
                live.setText(format(context, end[0]));
                retention.setText(format(context, visible[0]));
            }
            retentionRow.setVisibility(end[0] > 0 ? View.VISIBLE : View.GONE);
            startButton.setEnabled(end[0] > System.currentTimeMillis());
        };
        live.setOnClickListener(view -> TimedShareFragment.pickEndTime(context,
                end[0] == 0 ? System.currentTimeMillis() + 1_800_000 : end[0], chosen -> {
                    long retentionDuration = end[0] == 0 ? TemporaryFriendShares.DAY : visible[0] - end[0];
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
            if (end[0] <= System.currentTimeMillis()) {
                update.run();
                return;
            }
            start.run(end[0], visible[0] - end[0]);
            dialog.dismiss();
        });
        update.run();
    }

    private static void confirmStop(Context context, FriendRecord friend, Runnable refresh) {
        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.sharing_stop_friend, Nicknames.displayName(friend.user)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.sharing_stop, (confirmation, which) -> App.runInBackground(() -> {
                    TemporaryFriendShares.stop(friend);
                    App.runOnUiThread(refresh::run);
                })).show();
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setTextColor(context.getColor(R.color.action_destructive));
    }

    private static String format(Context context, long time) {
        return DateUtils.formatDateTime(context, time,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME);
    }

    interface ShareAction { void run(long end, long retention); }
}
