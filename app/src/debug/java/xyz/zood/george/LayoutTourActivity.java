package xyz.zood.george;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import io.pijun.george.App;
import io.pijun.george.Constants;
import io.pijun.george.Prefs;
import io.pijun.george.api.UserComm;
import io.pijun.george.database.DB;
import io.pijun.george.SettingsFragment;
import io.pijun.george.UpdateStatusTracker;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;
import io.pijun.george.database.TourFixtures;
import io.pijun.george.database.UserRecord;
import xyz.zood.george.widget.InfoPanel;
import xyz.zood.george.viewmodels.MainViewModel;

/**
 * Debug-only fixture host for a dedicated tour emulator. No keys or access token are created.
 *
 * Scenes (adb shell am start -n <package>/xyz.zood.george.LayoutTourActivity --es scene <name>):
 * settings (default), settings-bottom, permissions, requests, friend, friend-long-name, friend-linked, friend-requesting, friend-unsupported, friend-keyboard, bar, avatar-crop.
 */
public class LayoutTourActivity extends AppCompatActivity {

    @Nullable private byte[] tourLinkFriend;
    private final androidx.activity.result.ActivityResultLauncher<Void> tourPicker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.PickContact(), uri -> {
                byte[] friend = tourLinkFriend;
                android.util.Log.i("TourContactLink", "picker result uri=" + uri + " friend=" + (friend != null));
                if (uri == null || friend == null) return;
                new Thread(() -> {
                    boolean linked = LinkedContacts.linkPickedContact(friend, uri);
                    android.util.Log.i("TourContactLink", "picker uri=" + uri + " linked=" + linked
                            + " name=" + LinkedContacts.name(friend) + " photo=" + LinkedContacts.photoFile(friend).exists());
                }).start();
            });

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.enableEdgeToEdge(getWindow());
        // Never replace an account on an emulator/device that is already signed in.
        if (io.pijun.george.AuthenticationManager.isLoggedIn(this)) {
            finish();
            return;
        }
        String scene = getIntent().getStringExtra("scene");
        Prefs.get(this).setUsername("familydemo");
        byte[] fixtureAccount = new byte[16];
        // Keep this fixture's bar order independent of the folder tour's saved arrangement.
        if ("friend-keyboard".equals(scene)) java.util.Arrays.fill(fixtureAccount, (byte) 50);
        // Store screenshots: their own account, so their bar order and folder never mix with other tours.
        if (scene != null && scene.startsWith("store-")) java.util.Arrays.fill(fixtureAccount, (byte) 60);
        Prefs.get(this).setUserId(fixtureAccount);

        if ("notifications".equals(scene)) {
            showNotificationFixtures();
            return;
        }
        if ("map-provider".equals(scene)) {
            showMapProvider(state);
            return;
        }
        if (scene != null && scene.startsWith("store-")) {
            StoreTour.show(this, scene, state);
            return;
        }

        if (scene != null && scene.startsWith("friend")) {
            showFriendCard(scene);
            return;
        }

        FrameLayout host = new FrameLayout(this);
        host.setId(R.id.fragment_host);
        host.setBackgroundColor(getColor(R.color.background));
        setContentView(host);
        if (scene != null && scene.startsWith("share-editor")) {
            host.post(() -> TimedShareFragment.showTimeEditor(this, System.currentTimeMillis() + 1_200_000L, false, (end, duration) -> {}));
            return;
        }
        if (scene != null && scene.startsWith("temporary-share")) {
            host.post(() -> TemporaryShareDialog.showEditor(this, "Alex", scene.endsWith("selected"), (end, retention) -> {}));
            return;
        }
        if ("sharing-overview".equals(scene)) {
            var overview = new TourSharingOverviewFragment();
            getSupportFragmentManager().beginTransaction().replace(R.id.fragment_host, overview).commit();
            return;
        }
        if ("bar".equals(scene)) {
            showFriendBar(host, state);
            return;
        }
        if ("avatar-crop".equals(scene)) {
            if (state == null) showAvatarCrop();
            return;
        }
        if ("requests".equals(scene)) {
            // Two fixture requests for the fixture account only: one sharing its location, one not.
            if (state == null) {
                NewFriendSharing.setEnabled(this, true);
                var requests = new java.util.ArrayList<FriendRequests.Request>();
                for (int i = 0; i < 2; i++) {
                    var request = new FriendRequests.Request();
                    request.user = new io.pijun.george.database.Snapshot.User();
                    request.user.userId = new byte[16];
                    java.util.Arrays.fill(request.user.userId, (byte) (70 + i));
                    request.user.username = i == 0 ? "taylordemo" : "jordandemo";
                    request.user.publicKey = new byte[32];
                    request.nickname = i == 0 ? "Taylor" : null;
                    request.boxId = i == 0 ? null : new byte[16];
                    requests.add(request);
                }
                getSharedPreferences("friend_requests", MODE_PRIVATE).edit()
                        .putString(io.pijun.george.Hex.toHexString(fixtureAccount),
                                io.pijun.george.api.OscarClient.sGson.toJson(requests.toArray(new FriendRequests.Request[0])))
                        .commit();
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_host, FriendRequestsFragment.newInstance(false))
                        .commit();
            }
            return;
        }
        if ("permissions".equals(scene)) {
            if (state == null) getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_host, new PermissionsFragment())
                    .commit();
            return;
        }
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_host, new SettingsFragment())
                    .commitNow();
        }
        if ("settings-bottom".equals(scene)) {
            host.postDelayed(() -> {
                androidx.recyclerview.widget.RecyclerView list = findViewById(R.id.list);
                if (list != null && list.getAdapter() != null) list.scrollToPosition(list.getAdapter().getItemCount() - 1);
            }, 300);
        }
    }

    private void showNotificationFixtures() {
        var status = new android.widget.TextView(this);
        status.setText("Fictional notification test");
        setContentView(status);
        status.post(() -> {
            moveTaskToBack(true);
            App.runInBackground(this::runNotificationFixtures);
        });
    }

    private void runNotificationFixtures() {
        if (!awaitNotificationCondition(() -> !App.isInForeground)) {
            android.util.Log.e("AmidstNotificationTest", "FAIL could not background the fixture");
            return;
        }
        FriendNotifications.createChannels(this);
        FriendNotifications.clearAll(this);
        byte[] sender = new byte[16];
        sender[0] = 1;
        var manager = getSystemService(android.app.NotificationManager.class);
        var checks = new java.util.ArrayList<String>();
        FriendNotifications.friendRequest(this, sender, "@tourfriend", false);
        checkNotification(manager, checks, "request without location", getString(R.string.notify_request));
        FriendNotifications.clearRequests(this);
        checks.add((awaitNotificationCondition(() -> manager.getActiveNotifications().length == 0) ? "ok " : "FAIL ") + "request cleared");
        FriendNotifications.friendRequest(this, sender, "@tourfriend", true);
        checkNotification(manager, checks, "re-add with location", getString(R.string.notify_request_with_location));
        FriendNotifications.sharingStarted(this, sender, "@tourfriend");
        checkNotification(manager, checks, "sharing started", getString(R.string.notify_sharing_started));
        FriendNotifications.inviteAccepted(this, sender, "@tourfriend");
        checkNotification(manager, checks, "invite accepted", getString(R.string.notify_invite_used));
        long end = System.currentTimeMillis() + 60_000;
        FriendNotifications.temporaryShareStarted(this, sender, "@tourfriend", end);
        checkNotification(manager, checks, "temporary share started", getString(R.string.notify_temporary_started,
                android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(end))));
        FriendNotifications.temporaryShareStopped(this, sender, "@tourfriend");
        checkNotification(manager, checks, "temporary share stopped", getString(R.string.notify_temporary_stopped));
        FriendNotifications.lowBattery(this, sender, "@tourfriend", 10);
        checkNotification(manager, checks, "low battery", getString(R.string.notify_low_battery, "@tourfriend", 10));
        String report = String.join("\n", checks);
        android.util.Log.i("AmidstNotificationTest", report);
        FriendNotifications.clearAll(this);
    }

    private static boolean awaitNotificationCondition(java.util.function.BooleanSupplier condition) {
        for (int attempt = 0; attempt < 50; attempt++) {
            if (condition.getAsBoolean()) return true;
            android.os.SystemClock.sleep(100);
        }
        return false;
    }

    private static void checkNotification(android.app.NotificationManager manager, java.util.List<String> checks,
                                          String label, String expected) {
        boolean found = awaitNotificationCondition(() ->
                java.util.Arrays.stream(manager.getActiveNotifications()).anyMatch(item -> {
            var extras = item.getNotification().extras;
            CharSequence body = extras.getCharSequence(android.app.Notification.EXTRA_TEXT);
            CharSequence title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
            return expected.contentEquals(body == null ? "" : body)
                    && ("@tourfriend".contentEquals(title == null ? "" : title) || expected.contains("@tourfriend"));
        }));
        checks.add((found ? "ok " : "FAIL ") + label);
    }

    private void showMapProvider(@Nullable Bundle state) {
        org.maplibre.android.MapLibre.getInstance(this);
        var host = new FrameLayout(this);
        var placeholder = new org.maplibre.android.maps.MapView(this);
        placeholder.setId(View.generateViewId());
        host.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
        setContentView(host);
        var renderer = FriendMap.create(placeholder);
        getLifecycle().addObserver(renderer);
        renderer.start(state, new FriendMap.Listener() {
            @Override public void onReady() {
                var point = new org.maplibre.android.geometry.LatLng(37.8199, -122.4783);
                renderer.moveCamera(new org.maplibre.android.camera.CameraPosition.Builder()
                        .target(point).zoom(14).build());
                var friend = TourFixtures.friend("alexdemo");
                var icon = io.pijun.george.view.AvatarRenderer.getFriendBitmap(
                        LayoutTourActivity.this, friend.user, R.dimen.thirtySix);
                renderer.put(LayoutTourActivity.this, icon, friend, TourFixtures.location());
                android.util.Log.i("AmidstMapTour", renderer.getClass().getSimpleName() + " ready");
            }

            @Override public void onCameraChanged() {}
            @Override public void onPan() {}
            @Override public void onMapTapped() { renderer.hideErrorCircle(); }
            @Override public void onMarkerTapped(long friendId) {
                var pin = renderer.get(friendId);
                if (pin == null) return;
                renderer.setSelected(friendId);
                pin.setErrorCircleVisible(true);
                android.util.Log.i("AmidstMapTour", "Fictional friend marker tapped");
            }
        });
    }

    public static class TourSharingOverviewFragment extends SharingOverviewFragment {
        @Override public void onViewCreated(@NonNull View view, @Nullable Bundle bundle) {
            super.onViewCreated(view, bundle);
            view.postDelayed(() -> {
                if (!isAdded() || getView() != view) return;
                bind(java.util.List.of(TourFixtures.friend("alexdemo")),
                        java.util.List.of(TourFixtures.friend("marisoldemo")), true);
            }, 550);
        }
    }

    private void showAvatarCrop() {
        var image = android.graphics.Bitmap.createBitmap(960, 640, android.graphics.Bitmap.Config.ARGB_8888);
        var canvas = new android.graphics.Canvas(image);
        var paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        canvas.drawColor(Color.rgb(43, 110, 126));
        paint.setColor(Color.rgb(226, 170, 92));
        canvas.drawCircle(370, 320, 225, paint);
        paint.setColor(Color.rgb(112, 79, 146));
        canvas.drawRect(520, 110, 890, 560, paint);
        var file = new java.io.File(getCacheDir(), "tour-avatar.png");
        try (var output = new java.io.FileOutputStream(file)) {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Unable to write synthetic avatar", error);
        } finally {
            image.recycle();
        }
        startActivity(AvatarCropperActivity.newIntent(this, android.net.Uri.fromFile(file)));
    }

    private void showFriendBar(FrameLayout host, Bundle state) {
        FrameLayout bar = new FrameLayout(this);
        bar.setId(R.id.friends_bar_fragment);
        int height = getResources().getDimensionPixelSize(R.dimen.sixtyFour);
        host.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height, android.view.Gravity.CENTER));
        if (state != null) return;
        seedFriendBar(() -> getSupportFragmentManager().beginTransaction()
                .add(R.id.friends_bar_fragment, new FriendBarFragment()).commit());
    }

    private void seedFriendBar(Runnable onReady) {
        App.runInBackground(() -> {
            try {
                String[] names = {"alex", "blair", "casey", "devon", "eli", "frankie", "gray", "harper", "jamie"};
                for (int i = 0; i < names.length; i++) {
                    UserRecord user = tourUser(i + 20, names[i]);
                    if (DB.get().getFriendByUserId(user.id) == null) {
                        DB.get().startSharingWith(user, new byte[Constants.DROP_BOX_ID_LENGTH]);
                    }
                }
                for (int i = 0; i < 2; i++) {
                    UserRecord sender = tourUser(40 + i, i == 0 ? "taylor" : "quin");
                    if (DB.get().getFriendByUserId(sender.id) != null) continue;
                    UserComm grant = UserComm.newLocationSharingGrant(new byte[Constants.DROP_BOX_ID_LENGTH]);
                    grant.nickname = i == 0 ? "Taylor" : null;
                    FriendRequests.receive(sender, grant);
                    if (DB.get().getFriendByUserId(sender.id) != null) {
                        throw new IllegalStateException("An unapproved sender appeared in the friends list");
                    }
                }
            } catch (java.io.IOException | DB.DBException error) {
                throw new IllegalStateException("Unable to seed synthetic friend bar", error);
            }
            runOnUiThread(() -> {
                if (!isFinishing()) onReady.run();
            });
        });
    }

    private UserRecord tourUser(int number, String name) throws DB.DBException {
        byte[] id = new byte[Constants.USER_ID_LENGTH];
        java.util.Arrays.fill(id, (byte) number);
        UserRecord existing = DB.get().getUser(id);
        return existing == null ? DB.get().addUser(id, name, new byte[Constants.PUBLIC_KEY_LENGTH]) : existing;
    }

    /**
     * Inflates the real main-screen layout, but swaps the map and the embedded fragments for empty
     * placeholders, so the friend card can be shown without an account, keys or network.
     */
    private void showFriendCard(@NonNull String scene) {
        LayoutInflater inflater = LayoutInflater.from(getApplicationContext()).cloneInContext(this);
        inflater.setFactory2(new LayoutInflater.Factory2() {
            @Nullable
            @Override
            public View onCreateView(@Nullable View parent, @NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
                if (name.equals("fragment") || name.endsWith("MapView")) {
                    FrameLayout placeholder = new FrameLayout(context, attrs);
                    placeholder.setBackgroundColor(Color.rgb(170, 211, 223));
                    return placeholder;
                }
                // Everything else goes through AppCompat, so tints and Material widgets match the app.
                return getDelegate().createView(parent, name, context, attrs);
            }

            @Nullable
            @Override
            public View onCreateView(@NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
                return onCreateView(null, name, context, attrs);
            }
        });
        View root = inflater.inflate(R.layout.fragment_main, (ViewGroup) null, false);
        setContentView(root);
        if ("friend-keyboard".equals(scene)) {
            MainFragment.applySystemUIInsets(root, root.findViewById(R.id.banners));
            seedFriendBar(() -> {
                FriendRecord last = DB.get().getFriends().stream()
                        .filter(friend -> "jamie".equals(friend.user.username)).findFirst().orElseThrow();
                getSupportFragmentManager().beginTransaction()
                        .add(R.id.friends_bar_fragment, new FriendBarFragment()).commit();
                populateFriendCard(scene, root, last);
            });
            return;
        }

        String username = scene.equals("friend-long-name") ? "alexander_golden_gate_family_demo" : "alexdemo";
        FriendRecord friend = TourFixtures.friend(username);
        if ("friend-status".equals(scene)) {
            FriendDevices.recordLocationStatus(this, friend.user.userId, false);
            populateFriendCard(scene, root, friend, TourFixtures.lowBatteryLocation());
        } else {
            populateFriendCard(scene, root, friend);
        }
    }

    private void populateFriendCard(String scene, View root, FriendRecord friend) {
        populateFriendCard(scene, root, friend, TourFixtures.location());
    }

    void populateFriendCard(String scene, View root, FriendRecord friend, FriendLocation location) {
        String realContact = getIntent().getStringExtra("contact");
        String photoRawContact = getIntent().getStringExtra("add-photo-to-raw-contact");
        if (photoRawContact != null) {
            // Debug: give a test contact a photo (a plain colored square) so the link can be checked with one.
            android.graphics.Bitmap square = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888);
            square.eraseColor(android.graphics.Color.rgb(0x2E, 0x7D, 0x32));
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            square.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bytes);
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(android.provider.ContactsContract.Data.RAW_CONTACT_ID, Long.parseLong(photoRawContact));
            values.put(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE);
            values.put(android.provider.ContactsContract.CommonDataKinds.Photo.PHOTO, bytes.toByteArray());
            getContentResolver().insert(android.provider.ContactsContract.Data.CONTENT_URI, values);
        }
        if (realContact != null) {
            // Debug check of the real linking code: `--es contact <contact lookup URI>` (the kind of URI the
            // system contact picker returns) runs exactly what picking that contact does.
            boolean linked = LinkedContacts.linkPickedContact(friend.user.userId, android.net.Uri.parse(realContact));
            android.util.Log.i("TourContactLink", "linked=" + linked + " name=" + LinkedContacts.name(friend.user.userId)
                    + " nickname=" + Nicknames.local(friend.user.userId)
                    + " photo=" + LinkedContacts.photoFile(friend.user.userId).exists());
        } else if (scene.equals("friend-linked")) {
            LinkedContacts.link(friend.user.userId, "Alex Rivera", "content://fixture/contact");
        } else {
            LinkedContacts.unlink(friend.user.userId);
        }
        UserComm capability = UserComm.newDeviceStatus();
        capability.platform = UserComm.PLATFORM_IOS;
        capability.liveRequests = !scene.equals("friend-unsupported");
        FriendDevices.record(this, friend.user.userId, capability);
        if (scene.equals("friend-unsupported")) DeviceStatusProbe.onStatusReceived(friend.user.userId, false);
        if (scene.equals("friend-requesting")) {
            UpdateStatusTracker.startRequest(friend.id);
        }

        ConstraintLayout panel = root.findViewById(R.id.info_panel);
        var viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        InfoPanel infoPanel = new InfoPanel(panel, this, new InfoPanel.Listener() {
            @Override public void onInfoPanelCloseRequested() {}
            @Override public void onInfoPanelNicknameDraftChanged(long friendId, @Nullable String draft) {
                viewModel.setNicknameDraft(friendId, draft);
            }
            @Override public void onInfoPanelLocationRequested(@NonNull FriendRecord f) {
                UpdateStatusTracker.startRequest(f.id);
            }
            @Override public void onInfoPanelRemoveFriend(@NonNull FriendRecord f) {}
            @Override public void onInfoPanelOpenInMaps(@NonNull String displayName, @NonNull FriendLocation l) {}
            @Override public void onInfoPanelLinkContact(@NonNull FriendRecord f) {
                // Debug: the real system contact picker, then the real linking code.
                tourLinkFriend = f.user.userId;
                if (getIntent().getBooleanExtra("system-picker", false)) {
                    tourPicker.launch(null);
                } else {
                    ContactChooser.show(LayoutTourActivity.this, uri -> {
                        byte[] friend = f.user.userId;
                        new Thread(() -> {
                            boolean linked = LinkedContacts.linkPickedContact(friend, uri);
                            android.util.Log.i("TourContactLink", "chooser uri=" + uri + " linked=" + linked
                                    + " name=" + LinkedContacts.name(friend) + " photo=" + LinkedContacts.photoFile(friend).exists());
                        }).start();
                    });
                }
            }
            @Override public void onInfoPanelShareToggled(@NonNull FriendRecord f, boolean share) {}
            @Override public void onInfoPanelViewSafetyNumber(@NonNull FriendRecord f) {
                SafetyNumberFragment.newInstance("familydemo", new byte[32], f.user.username, f.user.publicKey,
                        Nicknames.displayName(f.user)).show(getSupportFragmentManager(), "tour-safety-number");
            }
        });
        UpdateStatusTracker.addListener(infoPanel::updateRefreshProgressBarState);
        // The real screen hides the timed-share button while a friend's card is open.
        root.findViewById(R.id.timed_share_fab).setVisibility(View.GONE);
        panel.setTranslationX(0);
        infoPanel.show(friend, location);
        if ("friend-keyboard".equals(scene)) {
            viewModel.getFriendTileClick().observe(this, event -> {
                var click = event.getEventIfNotHandled();
                if (click == null) return;
                if (!click.fromFolder && click.friend.id == infoPanel.getFriendId()) infoPanel.hide();
                else infoPanel.show(click.friend, location);
            });
        }
    }
}
