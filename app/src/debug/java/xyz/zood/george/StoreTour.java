package xyz.zood.george;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.plugins.annotation.SymbolManager;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.UUID;

import io.pijun.george.App;
import io.pijun.george.Constants;
import io.pijun.george.api.UserComm;
import io.pijun.george.database.DB;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;
import io.pijun.george.database.Snapshot;
import io.pijun.george.database.UserRecord;
import io.pijun.george.view.AvatarRenderer;
import xyz.zood.george.viewmodels.MainViewModel;

/**
 * Debug-only scenes for the Google Play screenshots: the real main screen over a live Central Park map, with the
 * same fictional people as the iPhone gallery (Sam, Amelia and Jonah, plus Lucia's request).
 *
 * Scenes: store-map, store-map-clear (the map with no bar, for the phone behind the gallery's enlarged bar),
 * store-folder (Family folder open), store-friend (Jonah's card; he's on an iPhone),
 * store-requests (Lucia's request) and store-timed (a timed share at 19 of 30 minutes). The screenshots are
 * composed into Play panels by tools/play-gallery.swift.
 */
final class StoreTour {

    private StoreTour() {}

    /** One fictional person: a fixed user id, username, display name, place in Central Park and portrait. */
    private static final class Person {
        final int seed; final String username; final String name; final double lat; final double lng;
        final String movement; final int battery; final String portrait; final boolean iPhone;
        Person(int seed, String username, String name, double lat, double lng, String movement, int battery,
               String portrait, boolean iPhone) {
            this.seed = seed; this.username = username; this.name = name; this.lat = lat; this.lng = lng;
            this.movement = movement; this.battery = battery; this.portrait = portrait; this.iPhone = iPhone;
        }
    }

    /** Sam leads every list, as in the iPhone gallery. */
    private static final Person[] PEOPLE = {
            new Person(42, "samreed", "Sam", 40.7714, -73.9748, "stationary", 47, "sam.jpg", false),
            new Person(40, "ameliachen", "Amelia", 40.7735, -73.9706, "walking", 83, "amelia.jpg", false),
            new Person(41, "jonahlee", "Jonah", 40.7750, -73.9725, "running", 62, "jonah.jpg", true),
    };

    static void show(@NonNull LayoutTourActivity activity, @NonNull String scene, @Nullable Bundle state) {
        MapLibre.getInstance(activity);
        if (scene.equals("store-requests")) {
            showRequests(activity, state);
            return;
        }
        seed(activity, scene.equals("store-folder"), records -> {
            // The real main screen, fragments and all, inflated once the people exist so the bar shows them.
            View root = activity.getLayoutInflater().inflate(R.layout.fragment_main, null, false);
            MainFragment.applySystemUIInsets(root, root.findViewById(R.id.banners));
            activity.setContentView(root);
            androidx.core.view.ViewCompat.requestApplyInsets(root);
            io.pijun.george.Utils.applySystemBarAppearance(activity.getWindow(), root);   // as MainFragment does
            // Like the iPhone gallery, the map's own buttons are left out so the people stand out.
            if (!scene.equals("store-timed")) root.findViewById(R.id.timed_share_fab).setVisibility(View.GONE);
            root.findViewById(R.id.settings).setVisibility(View.GONE);
            root.findViewById(R.id.my_location_fab).setVisibility(View.GONE);
            if (scene.equals("store-map-clear")) {
                // The gallery floats an enlarged bar over this screen, so the app's own bar is left out and the map
                // runs to the bottom edge under the gesture handle.
                activity.findViewById(R.id.friends_bar_fragment).setVisibility(View.GONE);
                View banners = root.findViewById(R.id.banners);
                androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                    banners.setPadding(0, insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top, 0, 0);
                    return androidx.core.view.WindowInsetsCompat.CONSUMED;
                });
                androidx.core.view.ViewCompat.requestApplyInsets(root);
            }
            showMap(activity, root, records);
            switch (scene) {
                case "store-folder":
                    // Open the folder the way a tap does, once the bar has laid out.
                    root.postDelayed(() -> {
                        RecyclerView bar = activity.findViewById(R.id.friends_bar_fragment); // the list takes the fragment tag's id
                        View first = null;
                        for (int i = 0; bar != null && i < bar.getChildCount() && first == null; i++) {
                            if (bar.getChildAt(i).hasOnClickListeners()) first = bar.getChildAt(i);
                        }
                        if (first != null) first.performClick();
                    }, 4000);
                    break;
                case "store-friend": {
                    FriendRecord jonah = records.get(2);
                    activity.populateFriendCard(scene, root, jonah, DB.get().getFriendLocation(jonah.id));
                    break;
                }
                case "store-timed":
                    MainViewModel viewModel = new ViewModelProvider(activity).get(MainViewModel.class);
                    // Optional --el share_minutes N shows a share with N minutes left (long shares widen the ring).
                    long minutesLeft = activity.getIntent().getLongExtra("share_minutes", 0);
                    long duration = minutesLeft > 0 ? (minutesLeft + 11) * DateUtils.MINUTE_IN_MILLIS + 30 * DateUtils.SECOND_IN_MILLIS
                            : 30 * DateUtils.MINUTE_IN_MILLIS + 30 * DateUtils.SECOND_IN_MILLIS;
                    viewModel.showTourTimedShare(System.currentTimeMillis() - 11 * DateUtils.MINUTE_IN_MILLIS, duration);
                    root.postDelayed(viewModel::notifyTimedShareClicked, 1500);
                    break;
                default:
                    break;
            }
        });
    }

    /** The live map over Central Park, with each person's avatar pin. */
    private static void showMap(LayoutTourActivity activity, View root, ArrayList<FriendRecord> records) {
        // A TextureView map composites like any other view, so the timed-share sheet can't fall behind its
        // GL surface in emulator captures. Same layout slot, id and style as the app's map.
        MapView surfaceMap = root.findViewById(R.id.map);
        ViewGroup parent = (ViewGroup) surfaceMap.getParent();
        int index = parent.indexOfChild(surfaceMap);
        ViewGroup.LayoutParams params = surfaceMap.getLayoutParams();
        parent.removeViewAt(index);
        MapView map = new MapView(activity, MapLibreMapOptions.createFromAttributes(activity, null)
                .textureMode(true).compassEnabled(false).foregroundLoadColor(activity.getColor(R.color.map_placeholder)));
        map.setId(R.id.map);
        parent.addView(map, index, params);
        map.onCreate(null);
        map.onStart();
        map.onResume();
        map.getMapAsync(mapLibre -> mapLibre.setStyle(MainFragment.LIGHT_MAP_STYLE, style -> {
            mapLibre.getUiSettings().setAttributionEnabled(false);
            mapLibre.getUiSettings().setLogoEnabled(false);
            mapLibre.setCameraPosition(new CameraPosition.Builder()
                    .target(new LatLng(40.7735, -73.9722)).zoom(14.7).build());
            SymbolManager symbols = new SymbolManager(map, mapLibre, style);
            symbols.setIconAllowOverlap(true);
            FriendSymbolTracker tracker = new FriendSymbolTracker(symbols, mapLibre, style);
            for (FriendRecord friend : records) {
                Bitmap icon = AvatarRenderer.getFriendBitmap(activity, friend.user, R.dimen.thirtySix);
                tracker.put(activity, icon, friend, DB.get().getFriendLocation(friend.id));
            }
        }));
    }

    private static void showRequests(LayoutTourActivity activity, @Nullable Bundle state) {
        FrameLayout host = new FrameLayout(activity);
        host.setId(R.id.fragment_host);
        host.setBackgroundColor(activity.getColor(R.color.background));
        activity.setContentView(host);
        if (state != null) return;
        App.runInBackground(() -> {
            try {
                UserRecord lucia = user(44, "luciaortiz");
                if (DB.get().getFriendByUserId(lucia.id) == null) {
                    UserComm grant = UserComm.newLocationSharingGrant(new byte[Constants.DROP_BOX_ID_LENGTH]);
                    grant.nickname = "Lucia Ortiz";
                    grant.avatar = asset(activity, "lucia.jpg");
                    FriendRequests.receive(lucia, grant);
                }
            } catch (Exception error) {
                throw new IllegalStateException("Unable to seed the store request", error);
            }
            activity.runOnUiThread(() -> activity.getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_host, FriendRequestsFragment.newInstance(false)).commit());
        });
    }

    private interface Seeded { void ready(ArrayList<FriendRecord> records); }

    /** Adds Sam, Amelia and Jonah as two-way friends with locations, names, portraits and devices. */
    private static void seed(LayoutTourActivity activity, boolean withFolder, Seeded onReady) {
        App.runInBackground(() -> {
            ArrayList<FriendRecord> records = new ArrayList<>();
            try {
                long now = System.currentTimeMillis();
                for (Person person : PEOPLE) {
                    UserRecord user = user(person.seed, person.username);
                    if (DB.get().getFriendByUserId(user.id) == null) {
                        byte[] sending = new byte[Constants.DROP_BOX_ID_LENGTH];
                        Arrays.fill(sending, (byte) (person.seed + 10));
                        byte[] receiving = new byte[Constants.DROP_BOX_ID_LENGTH];
                        Arrays.fill(receiving, (byte) (person.seed + 20));
                        DB.get().startSharingWith(user, sending);
                        DB.get().sharingGrantedBy(user, receiving);
                    }
                    FriendRecord friend = DB.get().getFriendByUserId(user.id);
                    DB.get().setFriendLocation(friend.id, person.lat, person.lng, now - (person.seed - 40) * 25_000L,
                            12f, null, null, person.movement, person.battery, false);
                    Nicknames.recordShared(user.userId, person.name);
                    byte[] portrait = asset(activity, person.portrait);
                    java.io.File avatarFile = AvatarManager.getAvatar(activity, user.username);
                    avatarFile.getParentFile().mkdirs();
                    try (FileOutputStream out = new FileOutputStream(avatarFile)) {
                        out.write(portrait);
                    }
                    UserComm device = UserComm.newDeviceStatus();
                    device.platform = person.iPhone ? UserComm.PLATFORM_IOS : UserComm.PLATFORM_ANDROID;
                    device.liveRequests = true;
                    FriendDevices.record(activity, user.userId, device);
                    records.add(friend);
                }
                // The bar: Sam, Amelia, Jonah; or the Family folder (Sam and Amelia) first, then Jonah.
                ArrayList<Snapshot.Folder> folders = new ArrayList<>();
                ArrayList<String> order = new ArrayList<>();
                if (withFolder) {
                    Snapshot.Folder family = new Snapshot.Folder();
                    family.id = UUID.nameUUIDFromBytes("store-family".getBytes()).toString().toUpperCase();
                    family.name = "Family";
                    family.members = new ArrayList<>(Arrays.asList(records.get(0).user.userId, records.get(1).user.userId));
                    folders.add(family);
                    order.add(FriendBarArrangement.folderKey(family));
                    order.add(FriendBarArrangement.friendKey(records.get(2).user.userId));
                } else {
                    for (FriendRecord friend : records) order.add(FriendBarArrangement.friendKey(friend.user.userId));
                }
                LinkedContacts.saveBar(folders, order);
            } catch (Exception error) {
                throw new IllegalStateException("Unable to seed the store tour", error);
            }
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing()) onReady.ready(records);
            });
        });
    }

    private static UserRecord user(int seed, String username) throws DB.DBException {
        byte[] id = new byte[Constants.USER_ID_LENGTH];
        Arrays.fill(id, (byte) seed);
        UserRecord existing = DB.get().getUser(id);
        return existing == null ? DB.get().addUser(id, username, new byte[Constants.PUBLIC_KEY_LENGTH]) : existing;
    }

    private static byte[] asset(Context context, String name) throws java.io.IOException {
        try (InputStream in = context.getAssets().open("store/" + name)) {
            return in.readAllBytes();
        }
    }
}
