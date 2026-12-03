package xyz.zood.george;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import io.pijun.george.App;
import io.pijun.george.Prefs;
import io.pijun.george.api.OscarClient;
import io.pijun.george.database.DB;
import io.pijun.george.database.FriendRecord;
import io.pijun.george.service.TimedShareService;

public class SharingOverviewFragment extends Fragment {
    private ListView list;
    private final Runnable temporaryChanged = this::refresh;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_sharing_overview, container, false);
        list = root.findViewById(R.id.sharing_recipients);
        root.findViewById(R.id.sharing_back).setOnClickListener(view -> getParentFragmentManager().popBackStack());
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        TemporaryFriendShares.addListener(temporaryChanged);
        refresh();
        return root;
    }

    @Override
    public void onDestroyView() {
        TemporaryFriendShares.removeListener(temporaryChanged);
        list = null;
        super.onDestroyView();
    }

    private void refresh() {
        ListView target = list;
        App.runInBackground(() -> {
            var friends = DB.get().getFriendsToShareWith();
            var temporary = new ArrayList<FriendRecord>();
            for (FriendRecord friend : DB.get().getFriends()) {
                var share = TemporaryFriendShares.get(friend, true);
                if (share != null && share.visible(System.currentTimeMillis())) temporary.add(friend);
            }
            App.runOnUiThread(() -> {
                if (list != target || target == null) return;
                bind(friends, temporary, TimedShareService.get() != null && TimedShareService.IsRunning);
            });
        });
    }

    void bind(List<FriendRecord> friends, List<FriendRecord> temporary, boolean hasLink) {
        Context context = requireContext();
        var rows = new ArrayList<String>();
        for (FriendRecord friend : friends) rows.add(Nicknames.displayName(friend.user));
        for (FriendRecord friend : temporary) rows.add(getString(R.string.sharing_temporary_recipient, Nicknames.displayName(friend.user)));
        if (hasLink) rows.add(getString(R.string.sharing_active_link));
        if (rows.isEmpty()) rows.add(getString(R.string.sharing_no_recipients));
        list.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, rows));
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < friends.size()) stopFriend(friends.get(position));
            else if (position < friends.size() + temporary.size()) {
                TemporaryShareDialog.manage(context, temporary.get(position - friends.size()), this::refresh);
            } else if (hasLink) {
                confirm(getString(R.string.confirm_stop_timed_sharing), () -> {
                    context.stopService(new Intent(context, TimedShareService.class));
                    list.postDelayed(this::refresh, 350);
                });
            }
        });
    }

    private void stopFriend(FriendRecord friend) {
        Context context = requireContext().getApplicationContext();
        Prefs prefs = Prefs.get(context);
        var token = prefs.getAccessToken();
        var keys = prefs.getKeyPair();
        if (token == null || keys == null) return;

        confirm(getString(R.string.sharing_stop_friend, Nicknames.displayName(friend.user)),
                () -> App.runInBackground(() -> new FriendshipManager(context, DB.get(),
                        OscarClient.getQueue(context), token, keys).stopSharingWith(friend,
                        success -> App.runOnUiThread(this::refresh))));
    }

    private void confirm(String title, Runnable action) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.sharing_stop, (dialog, which) -> action.run()).show();
    }
}
