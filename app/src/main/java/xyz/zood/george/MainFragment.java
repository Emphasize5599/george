package xyz.zood.george;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.annotation.WorkerThread;
import androidx.core.location.LocationListenerCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.core.location.LocationRequestCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.WindowInsetsCompat;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;


import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

import io.pijun.george.App;
import io.pijun.george.AuthenticationManager;
import io.pijun.george.Constants;
import io.pijun.george.L;
import io.pijun.george.LocationUtils;
import io.pijun.george.MessageProcessor;
import io.pijun.george.Prefs;
import io.pijun.george.SettingsFragment;
import io.pijun.george.UiRunnable;
import io.pijun.george.UpdateStatusTracker;
import io.pijun.george.Utils;
import io.pijun.george.WelcomeActivity;
import io.pijun.george.WorkerRunnable;
import io.pijun.george.api.OscarClient;
import io.pijun.george.api.OscarSocket;
import io.pijun.george.api.PushNotification;
import io.pijun.george.api.UserComm;
import io.pijun.george.crypto.EncryptedData;
import io.pijun.george.crypto.KeyPair;
import io.pijun.george.database.DB;
import io.pijun.george.database.FriendLocation;
import io.pijun.george.database.FriendRecord;
import io.pijun.george.database.UserRecord;
import io.pijun.george.view.AvatarRenderer;
import xyz.zood.george.databinding.FragmentMainBinding;
import xyz.zood.george.notifier.BackgroundDataRestrictionNotifier;
import xyz.zood.george.notifier.BackgroundLocationPermissionNotifier;
import xyz.zood.george.notifier.ClientNotConnectedNotifier;
import xyz.zood.george.notifier.ForegroundLocationPermissionNotifier;
import xyz.zood.george.viewmodels.Event;
import xyz.zood.george.viewmodels.MainViewModel;
import xyz.zood.george.widget.InfoPanel;
import xyz.zood.george.widget.ZoodDialog;

import xyz.zood.george.service.LiveRequestService;

public class MainFragment extends Fragment implements FriendMap.Listener, DB.Listener, AuthenticationManager.Listener, LocationListenerCompat {

    private static final String STATE_CONTACT_LINK_FRIEND = "contact_link_friend";

    static final String TAG = "main";

    private static final String ARG_ACCESS_TOKEN = "access_token";
    private static final String ARG_KEY_PAIR = "key_pair";
    static final String LIGHT_MAP_STYLE = "https://www.zood.xyz/static/map-style.json";
    static final String DARK_MAP_STYLE = "https://www.zood.xyz/static/map-style-dark.json";

    private String accessToken;
    private FragmentMainBinding binding;
    private long friendForCameraToTrack = -1;
    private boolean friendFocusQueued;
    private boolean zoomToFriend;
    private int friendFocusGeneration;
    private FriendshipManager friendshipManager;
    private FriendMap friendMap;
    private InfoPanel infoPanel;
    private boolean isFlyingCameraToMyLocation = false;
    private KeyPair keyPair;
    private BackgroundLocationPermissionNotifier bgLocationPermissionNotifier;
    private ForegroundLocationPermissionNotifier fgLocationPermissionNotifier;
    public ActivityResultLauncher<String[]> fgLocationPermLauncher;
    private ActivityResultLauncher<Void> pickContactLauncher;
    private ActivityResultLauncher<String> contactsPermissionLauncher;
    // The friend being linked while the system contact picker is open (kept across process death).
    @Nullable private byte[] contactLinkFriendId;
    private LocationManager locationManager;
    private LocationRequestCompat locationRequestCmp;
    private ClientNotConnectedNotifier notConnectedNotifier;
    private OscarSocket oscarSocket;
    private MainViewModel viewModel;

    @NonNull
    static MainFragment newInstance(@NonNull String accessToken, @NonNull KeyPair keyPair) {
        MainFragment f = new MainFragment();
        Bundle args = new Bundle();
        args.putString(ARG_ACCESS_TOKEN, accessToken);
        args.putParcelable(ARG_KEY_PAIR, keyPair);

        f.setArguments(args);

        return f;
    }

    // applySystemUIInsets applies the system view insets. It should only be called once after the fragment's view is created.
    static void applySystemUIInsets(View root, View banners) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            int bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.ime()).bottom;

            root.setPadding(0, 0, 0, bottom);
            banners.setPadding(0, statusBarHeight, 0, 0);

            return WindowInsetsCompat.CONSUMED;
        });
    }

    //region Fragment lifecycle

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            contactLinkFriendId = savedInstanceState.getByteArray(STATE_CONTACT_LINK_FRIEND);
        }

        Bundle args = getArguments();
        if (args == null) {
            throw new RuntimeException("You must create the fragment via newInstance");
        }
        accessToken = args.getString(ARG_ACCESS_TOKEN);
        if (TextUtils.isEmpty(accessToken)) {
            throw new RuntimeException("missing access token");
        }
        keyPair = args.getParcelable(ARG_KEY_PAIR);
        if (keyPair == null) {
            throw new RuntimeException("missing key pair");
        }

        Context ctx = requireContext();
        MapLibre.getInstance(ctx);
        friendshipManager = new FriendshipManager(ctx, DB.get(), OscarClient.getQueue(ctx), accessToken, keyPair);

        fgLocationPermLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), new ActivityResultCallback<>() {
            @Override
            public void onActivityResult(Map<String, Boolean> grants) {
                if (Permissions.checkForegroundLocationPermission(ctx)) {
                    foregroundLocationPermissionGranted();
                } else {
                    fgLocationPermissionNotifier.show();
                }
            }
        });
        pickContactLauncher = registerForActivityResult(new ActivityResultContracts.PickContact(), this::onContactPicked);
        // Even without the permission, some providers grant access to the individual selected contact.
        contactsPermissionLauncher = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                granted -> launchContactPicker());

        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        locationManager = requireContext().getApplicationContext().getSystemService(LocationManager.class);
        locationRequestCmp = new LocationRequestCompat.Builder(1000).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build();

        AuthenticationManager.get().addListener(this);

        getLifecycle().addObserver(new AppInForegroundObserver());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DataBindingUtil.inflate(inflater, R.layout.fragment_main, container, false);

        infoPanel = new InfoPanel(binding.infoPanel, requireContext(), infoPanelListener);
        binding.infoPanel.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (top != oldTop || bottom != oldBottom) queueFriendFocus(false);
        });
        friendMap = FriendMap.create(binding.map);
        friendMap.start(savedInstanceState, this);
        getViewLifecycleOwner().getLifecycle().addObserver(friendMap);

        viewModel.getFriendTileClick().observe(getViewLifecycleOwner(), event -> {
            var click = event.getEventIfNotHandled();
            if (click == null) return;
            viewModel.onCloseTimedSheetAction();
            onFriendSelected(click.friend, !click.fromFolder);
        });
        viewModel.getOnAddFriendClicked().observe(getViewLifecycleOwner(), new Observer<>() {
            @Override
            public void onChanged(Event<Boolean> evt) {
                Boolean clicked = evt.getEventIfNotHandled();
                if (clicked != null) {
                    onAddFriendClicked();
                }
            }
        });
        viewModel.getTimedShareIsRunning().observe(getViewLifecycleOwner(), new Observer<>() {
            @Override
            public void onChanged(Boolean isRunning) {
                float transY;
                if (isRunning == null || !isRunning) {
                    transY = 0;
                    binding.timedShareFab.setSelected(false);
                } else {
                    transY = -getResources().getDimension(R.dimen.timed_share_sheet_peek_height);
                    binding.timedShareFab.setSelected(true);
                }
                binding.timedShareFab.animate().translationY(transY);
                binding.infoPanel.animate().translationY(transY);
            }
        });

        binding.myLocationFab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                binding.myLocationFab.setSelected(true);
                friendForCameraToTrack = 0;
                if (mapReady()) friendMap.setSelected(friendForCameraToTrack);
                flyCameraToMyLocation();

                // if we're showing the avatar info, hide it
                infoPanel.hide();
                binding.timedShareFab.setVisibility(View.VISIBLE);
            }
        });
        binding.pointNorth.setOnClickListener(view -> {
            if (mapReady()) {
                friendMap.animateCamera(new CameraPosition.Builder(friendMap.getCameraPosition()).bearing(0).build());
            }
        });
        binding.timedShareFab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                viewModel.notifyTimedShareClicked();
            }
        });
        binding.settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        });

        DB.get().addListener(this);
        AvatarManager.addListener(avatarListener);
        Nicknames.observe(namesChanged);

        getLifecycle().addObserver(new BackgroundDataRestrictionNotifier(requireActivity(), binding.banners));
        bgLocationPermissionNotifier = new BackgroundLocationPermissionNotifier(requireActivity(), binding.banners);
        getLifecycle().addObserver(bgLocationPermissionNotifier);
        fgLocationPermissionNotifier = new ForegroundLocationPermissionNotifier(requireActivity(), this, binding.banners);
        getLifecycle().addObserver(fgLocationPermissionNotifier);
        notConnectedNotifier = new ClientNotConnectedNotifier(requireActivity(), binding.banners);

        applySystemUIInsets(binding.root, binding.banners);
        Utils.applySystemBarAppearance(requireActivity().getWindow(), binding.root);

        return binding.getRoot();
    }

    @Override
    public void onDestroy() {
        AuthenticationManager.get().removeListener(this);

        super.onDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshBackgroundLocationNotice();
        publishLocationStatus();
    }

    private Boolean lastPublishedLocationStatus;
    private void publishLocationStatus() {
        boolean enabled = UserComm.locationEnabled();
        if (lastPublishedLocationStatus != null && lastPublishedLocationStatus == enabled) return;
        lastPublishedLocationStatus = enabled;
        App.runInBackground(() -> {
            var status = UserComm.newDeviceStatus();
            boolean failed = false;
            for (FriendRecord friend : DB.get().getFriendsToShareWith()) {
                if (OscarClient.immediatelySendMessage(friend.user, accessToken, keyPair, status, true, true) != null) {
                    failed = true;
                }
            }
            if (failed) App.runOnUiThread(() -> lastPublishedLocationStatus = null);
        });
    }

    private boolean observingTemporaryShares;
    private long nextTemporarySync;
    private final android.os.Handler temporaryHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable temporaryPoll = () -> refreshTemporaryShares(true);
    private final Runnable temporarySharesChanged = () -> refreshTemporaryShares(false);

    private void refreshTemporaryShares(boolean periodic) {
        if (!observingTemporaryShares || binding == null) return;
        long now = System.currentTimeMillis();
        infoPanel.updateTemporarySharing();
        boolean sync = periodic && now >= nextTemporarySync;
        if (sync) {
            nextTemporarySync = now + 15_000L;
            publishLocationStatus();
        }
        App.runInBackground(() -> {
            for (FriendRecord friend : DB.get().getFriends()) {
                var incoming = TemporaryFriendShares.get(friend, false);
                if (incoming != null) {
                    if (sync && incoming.live(now) && oscarSocket != null) oscarSocket.watch(incoming.box);
                    var location = TemporaryFriendShares.displayLocation(friend, DB.get().getFriendLocation(friend.id));
                    App.runOnUiThread(() -> {
                        if (binding == null || !observingTemporaryShares) return;
                        var previous = !mapReady() ? null : friendMap.get(friend.id);
                        boolean positionChanged = previous == null ? location != null
                                : location == null || previous.getLocation().time != location.time;
                        if (positionChanged) {
                            if (location == null) removeFriendFromMap(friend.id);
                            else updateFriendSymbolLocation(location);
                            if (infoPanel.getFriendId() == friend.id) {
                                infoPanel.show(friend, location);
                                if (location != null && friendForCameraToTrack == friend.id) queueFriendFocus(false);
                            }
                        }
                    });
                }
                if (sync) TemporaryFriendShares.refresh(friend);
            }
        });
        if (periodic) temporaryHandler.postDelayed(temporaryPoll, 1000);
    }

    @Override
    public void onDestroyView() {
        DB.get().removeListener(this);
        AvatarManager.removeListener(avatarListener);
        viewModel.setNicknameDraft(-1, null);
        friendMap = null;
        isFlyingCameraToMyLocation = false;
        infoPanel = null;
        friendFocusQueued = false;
        zoomToFriend = false;
        binding = null;

        super.onDestroyView();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();

        if (binding != null) {
            if (friendMap != null) friendMap.onLowMemory();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putByteArray(STATE_CONTACT_LINK_FRIEND, contactLinkFriendId);

        if (binding != null) {
            if (friendMap != null) friendMap.saveState(outState);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        showPendingFriendLink();
        if (requireActivity() instanceof MainActivity) ((MainActivity) requireActivity()).showRequestsFromNotification();

        Context ctx = requireContext();
        checkPermissions();

        // No push in this fork: keep a live socket in a foreground service instead (if enabled).
        LiveRequestService.startIfEnabled(ctx);

        observingTemporaryShares = true;
        TemporaryFriendShares.addListener(temporarySharesChanged);
        nextTemporarySync = 0;
        refreshTemporaryShares(true);
        UpdateStatusTracker.addListener(updateStatusTrackerListener);
        App.runInBackground(new WorkerRunnable() {
            @Override
            public void run() {
                oscarSocket = new OscarSocket(oscarSocketListener);
                oscarSocket.connect(accessToken);

                ArrayList<FriendRecord> friends = DB.get().getFriends();
                for (FriendRecord fr: friends) {
                    if (fr.receivingBoxId != null) {
                        oscarSocket.watch(fr.receivingBoxId);
                    }
                }

            }
        });
    }

    @Override
    public void onStop() {
        observingTemporaryShares = false;
        temporaryHandler.removeCallbacks(temporaryPoll);
        TemporaryFriendShares.removeListener(temporarySharesChanged);
        super.onStop();

        UpdateStatusTracker.removeListener(updateStatusTrackerListener);

        // save the camera position
        if (mapReady()) {
            Prefs.get(requireContext()).setCameraPosition(friendMap.getCameraPosition());
        }

        // stop location updates
        if (Permissions.checkForegroundLocationPermission(requireContext())) {
            LocationManagerCompat.removeUpdates(locationManager, this);
        }

        if (oscarSocket != null) oscarSocket.disconnect();
    }

    //endregion

    @WorkerThread
    private void addMapMarker(@NonNull FriendRecord friend, @NonNull FriendLocation loc) {
        if (!mapReady()) {
            return;
        }
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }

        Bitmap icon = AvatarRenderer.getFriendBitmap(ctx, friend.user, R.dimen.thirtySix);
        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                if (!mapReady()) {
                    return;
                }
                friendMap.put(requireContext(), icon, friend, loc);
            }
        });
    }

    private void flyCameraToMyLocation() {
        if (!mapReady()) {
            return;
        }

        LatLng ll = friendMap.myLocation();
        if (ll == null) {
            return;
        }

        double zoom = Math.max(friendMap.getCameraPosition().zoom, Constants.DEFAULT_ZOOM_LEVEL);
        var cp = new CameraPosition.Builder()
                .zoom(zoom)
                .target(ll)
                .bearing(0)
                .tilt(friendMap.preferredTilt()).build();
        isFlyingCameraToMyLocation = true;
        friendMap.animateCamera(cp, () -> isFlyingCameraToMyLocation = false);
    }

    private void onFriendSelected(@NonNull FriendRecord fr, boolean toggleCard) {
        if (toggleCard && infoPanel.getFriendId() == fr.id) {
            infoPanelListener.onInfoPanelCloseRequested();
            return;
        }

        var fs = !mapReady() ? null : friendMap.get(fr.id);
        if (fs == null) {
            friendForCameraToTrack = -1;
            if (mapReady()) {
                friendMap.setSelected(friendForCameraToTrack);
                friendMap.hideErrorCircle();
            }
            showInfoPanel(fr, null);
            return;
        }

        // were we tracking another friend before? If so, we need to hide their error circle
        if (friendForCameraToTrack != -1) {
            var prevFriend = friendMap.get(friendForCameraToTrack);
            if (prevFriend != null) {
                prevFriend.setErrorCircleVisible(false);
            }
        }

        // the camera should track this friend
        friendForCameraToTrack = fr.id;
        if (mapReady()) friendMap.setSelected(friendForCameraToTrack);
        binding.myLocationFab.setSelected(false);
        showInfoPanel(fr, fs.getLocation());
        queueFriendFocus(true);
        fs.setErrorCircleVisible(true);
    }

    private void queueFriendFocus(boolean zoomIn) {
        if (binding == null || !mapReady() || friendForCameraToTrack <= 0
                || infoPanel.getFriendId() != friendForCameraToTrack) return;
        zoomToFriend |= zoomIn;
        if (friendFocusQueued) return;
        friendFocusQueued = true;
        OneShotPreDrawListener.add(binding.getRoot(), () -> {
            friendFocusQueued = false;
            boolean zoom = zoomToFriend;
            zoomToFriend = false;
            if (binding == null || !mapReady() || friendForCameraToTrack <= 0
                    || infoPanel.getFriendId() != friendForCameraToTrack) return;
            var pin = friendMap.get(friendForCameraToTrack);
            if (pin == null) return;
            View map = binding.getRoot().findViewById(R.id.map);
            int generation = ++friendFocusGeneration;
            long friendId = friendForCameraToTrack;
            int cardTop = binding.infoPanel.getTop();
            float x = map.getWidth() / 2f;
            float y = Math.max(0, Math.min(map.getHeight(), cardTop - map.getTop())) / 2f;
            double lift = map.getHeight() / 2.0 - y;
            CameraPosition current = friendMap.getCameraPosition();
            double targetZoom = zoom ? Math.max(current.zoom, Constants.DEFAULT_ZOOM_LEVEL) : current.zoom;
            LatLng target = friendMap.targetAboveCard(pin.getLatLng(), targetZoom, lift);
            double worldPixels = friendMap.worldWidthAtZoomZero() * Math.pow(2, targetZoom);
            double toleranceMeters = 16 * 40_075_017
                    * Math.cos(Math.toRadians(target.getLatitude())) / worldPixels;
            if (Math.abs(targetZoom - current.zoom) < .01 && current.target != null
                    && current.target.distanceTo(target) < toleranceMeters
                    && Math.abs(current.tilt - friendMap.preferredTilt()) < .01 && Math.abs(current.bearing) < .01) {
                friendMap.alignPin(pin.getLatLng(), x, y);
                return;
            }
            var position = new CameraPosition.Builder().target(target).zoom(targetZoom).bearing(0).tilt(friendMap.preferredTilt()).build();
            friendMap.animateCamera(position, () -> {
                if (binding == null || !mapReady() || generation != friendFocusGeneration
                        || friendForCameraToTrack != friendId || binding.infoPanel.getTop() != cardTop) return;
                var settled = friendMap.getCameraPosition();
                if (Math.abs(settled.zoom - targetZoom) > .01 || settled.target == null
                        || settled.target.distanceTo(target) >= toleranceMeters) return;
                friendMap.alignPin(pin.getLatLng(), x, y);
            });
        });
        binding.getRoot().invalidate();
    }

    @UiThread
    private void onAddFriendClicked() {
        openAddFriend(null);
    }

    private void openAddFriend(@Nullable String prefill) {
        openAddFriend(prefill, null);
    }

    private void openAddFriend(@Nullable String prefill, @Nullable byte[] inviteToken) {
        if (!isAdded()) return;
        getParentFragmentManager().beginTransaction()
                .setCustomAnimations(R.animator.new_enter_from_right, R.animator.new_exit_to_left,
                        R.animator.new_enter_from_left, R.animator.new_exit_to_right)
                .replace(R.id.fragment_host, AddFriendFragment.newInstance(accessToken, keyPair, prefill, inviteToken))
                .addToBackStack(null)
                .commit();
    }

    /**
     * Shows the person a friend link points to: their card if they're already a friend, otherwise Add Friend with
     * their username filled in (the user still confirms before anything is sent). A link to yourself is ignored.
     */
    @UiThread
    void showPendingFriendLink() {
        FriendLink.Pending link = FriendLink.takePending();
        if (link == null || !isAdded()) return;
        if (link.username.equals(Prefs.get(requireContext()).getUsername())) return;
        App.runInBackground(() -> {
            UserRecord user = DB.get().getUser(link.username);
            FriendRecord friend = user == null ? null : DB.get().getFriendByUserId(user.id);
            App.runOnUiThread(() -> {
                if (!isAdded()) return;
                if (link.inviteToken == null && friend != null) onFriendSelected(friend, false);
                else openAddFriend(link.username, link.inviteToken);
            });
        });
    }

    @UiThread
    private void showInfoPanel(@NonNull FriendRecord friend, @Nullable FriendLocation loc) {
        loc = TemporaryFriendShares.displayLocation(friend, loc);
        binding.timedShareFab.setVisibility(View.INVISIBLE);
        infoPanel.show(friend, loc);

        // if the location data for the friend is really old, request a refresh
        if (loc != null) {
            if (System.currentTimeMillis() - loc.time > DateUtils.MINUTE_IN_MILLIS * 20) {
                infoPanelListener.onInfoPanelLocationRequested(friend);
            }
        }
    }

    private void showSettings() {
        SettingsFragment fragment = SettingsFragment.newInstance();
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

    //region Permissions

    private void checkPermissions() {
        Context context = getContext();
        if (context == null) return;
        PermissionChanges.shouldNotify(context, "foreground_location", Permissions.checkForegroundLocationPermission(context));
        if (Permissions.checkForegroundLocationPermission(context)) {
            foregroundLocationPermissionGranted();
        } else {
            fgLocationPermissionNotifier.show();
        }
    }

    @UiThread
    private void foregroundLocationPermissionGranted() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        // Start requesting location updates. The permission check is redundant, but we do it to quiet the linter
        if (Permissions.checkForegroundLocationPermission(ctx)) {
            var provider = LocationUtils.getBestProvider(locationManager);
            if (provider != null) {
                L.i("using location provider '" + provider + "'");
                LocationManagerCompat.requestLocationUpdates(locationManager, provider, locationRequestCmp, App.getExecutor(), this);
            }
        }

        // The "Location permission needed" banner is done once location is allowed; background access, if
        // sharing needs it, gets its own banner from refreshBackgroundLocationNotice.
        fgLocationPermissionNotifier.hide();
        verifyLocationServicesEnabled();
        refreshBackgroundLocationNotice();
    }

    private void refreshBackgroundLocationNotice() {
        App.runInBackground(() -> {
            boolean sharing = !DB.get().getFriendsToShareWith().isEmpty();
            App.runOnUiThread(() -> {
                Context context = getContext();
                if (binding == null || context == null) return;
                boolean canShareInBackground = Permissions.checkBackgroundLocationPermission(context);
                PermissionChanges.shouldNotify(context, "background_location", canShareInBackground);
                if (sharing && Permissions.checkForegroundLocationPermission(context) && !canShareInBackground) {
                    bgLocationPermissionNotifier.show();
                } else {
                    bgLocationPermissionNotifier.hide();
                }
                restoreLinkedContactPhotos();
            });
        });
    }

    private void restoreLinkedContactPhotos() {
        Context context = getContext();
        if (context == null || !hasContactsPermission(context)) return;
        byte[] account = Prefs.get(context).getUserId();
        if (account == null) return;
        App.runInBackground(() -> {
            if (java.util.Arrays.equals(account, Prefs.get(context).getUserId())) {
                LinkedContacts.restorePhotos(account, LinkedContacts.missingPhotos());
            }
        });
    }

    private boolean hasContactsPermission(Context context) {
        return androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void verifyLocationServicesEnabled() {
        if (!LocationManagerCompat.isLocationEnabled(locationManager)) {
            if (!isVisible()) {
                return;
            }
            Toast.makeText(requireActivity(), R.string.location_services_are_disabled, Toast.LENGTH_LONG).show();
        }
    }

    //endregion

    //region OnMapReadyCallback

    @Override public void onCameraChanged() {
        if (!mapReady() || binding == null) return;

        double bearing = Math.IEEEremainder(friendMap.getCameraPosition().bearing, 360);
        boolean rotated = Math.abs(bearing) > 1;
        binding.pointNorth.setVisibility(rotated ? View.VISIBLE : View.GONE);
        if (rotated) {
            // Rotate the arrow inside the stationary button using the drawable's 0–10000 level.
            double clockwiseBearing = bearing < 0 ? bearing + 360 : bearing;
            binding.pointNorth.setImageLevel((int) Math.round(clockwiseBearing / 360 * 10_000));
        }
    }

    @Override public void onMapTapped() {
        friendForCameraToTrack = -1;
        if (mapReady()) {
            friendMap.setSelected(friendForCameraToTrack);
            friendMap.hideErrorCircle();
        }
        binding.myLocationFab.setSelected(false);
        infoPanel.hide();
        binding.timedShareFab.setVisibility(View.VISIBLE);
    }

    @Override public void onPan() {
        if (isFlyingCameraToMyLocation) return;
        friendForCameraToTrack = -1;
        if (mapReady()) friendMap.setSelected(friendForCameraToTrack);
        binding.myLocationFab.setSelected(false);
    }

    private boolean mapReady() {
        return friendMap != null && friendMap.isReady();
    }

    @Override public void onReady() {
        if (binding == null || !mapReady()) return;
        var pos = Prefs.get(requireContext()).getCameraPosition();
        if (pos != null) friendMap.moveCamera(pos);
        onCameraChanged();

        // add markers for all friends
        App.runInBackground(new WorkerRunnable() {
            @Override
            public void run() {
                DB db = DB.get();
                ArrayList<FriendRecord> friends = db.getFriends();
                for (final FriendRecord f : friends) {
                    final FriendLocation location = TemporaryFriendShares.displayLocation(f, db.getFriendLocation(f.id));
                    if (location == null) {
                        continue;
                    }
                    addMapMarker(f, location);
                }
            }
        });
    }

    //endregion

    //region FriendshipManager results

    @WorkerThread
    private void onStartShareFinished(boolean success) {
        if (success) {
            refreshBackgroundLocationNotice();
            return;
        }

        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                Toast.makeText(requireContext(), R.string.toast_enable_sharing_error_msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @WorkerThread
    private void onStopShareFinished(boolean success) {
        if (success) {
            refreshBackgroundLocationNotice();
            return;
        }

        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                Toast.makeText(requireContext(), R.string.toast_disable_sharing_error_msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @WorkerThread
    private void onRemoveFriendFinished(boolean success) {
        if (success) {
            return;
        }

        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                if (binding != null) {
                    Utils.showAlert(requireContext(), R.string.unexpected_error, R.string.remove_friend_error_msg, getParentFragmentManager());
                }
            }
        });
    }

    @UiThread
    private void removeFriendFromMap(long friendId) {
        if (!mapReady()) {
            return;
        }

        friendMap.removeFriend(friendId);
    }

    @UiThread
    private void updateFriendSymbolLocation(@NonNull FriendLocation loc) {
        if (!mapReady()) {
            return;
        }
        // check if we already have a symbol for this friend
        FriendMap.Pin fs = friendMap.get(loc.friendId);
        if (fs == null) {
            App.runInBackground(new WorkerRunnable() {
                @Override
                public void run() {
                    FriendRecord friend = DB.get().getFriendById(loc.friendId);
                    if (friend == null) {
                        // should never happen
                        return;
                    }
                    addMapMarker(friend, loc);
                }
            });
        } else {
            fs.updateLocation(loc);
        }
    }

    //endregion

    // region OnSymbolClickListener

    @Override public void onMarkerTapped(long friendId) {
        if (binding == null || !mapReady()) return;
        if (friendId == 0) {
            infoPanel.hide();
            binding.timedShareFab.setVisibility(View.VISIBLE);
            return;
        }

        var fs = friendMap.get(friendId);
        if (fs == null) {
            // what did we click on?
            return;
        }

        // is the friend that was clicked different from the one we're currently tracking?
        if (friendForCameraToTrack != fs.getFriendId()) {
            var prevFriendSymbol = friendMap.get(friendForCameraToTrack);
            if (prevFriendSymbol != null) {
                prevFriendSymbol.setErrorCircleVisible(false);
            }
        }

        // make the camera track this friend
        friendForCameraToTrack = fs.getFriendId();
        if (mapReady()) friendMap.setSelected(friendForCameraToTrack);

        fs.setErrorCircleVisible(true);

        if (infoPanel.getFriendId() == fs.getFriendId()) {
            queueFriendFocus(false);
            return;
        }

        // retrieve the FriendRecord so we can show the info panel
        App.runInBackground(new WorkerRunnable() {
            @Override
            public void run() {
                var friend = DB.get().getFriendById(fs.getFriendId());
                if (friend == null) {
                    return;
                }
                App.runOnUiThread(new UiRunnable() {
                    @Override
                    public void run() {
                        if (binding != null && friendForCameraToTrack == friendId) {
                            showInfoPanel(friend, fs.getLocation());
                            queueFriendFocus(false);
                        }
                    }
                });
            }
        });

    }

    //endregion

    //region Linked contacts

    private void pickContactFor(@NonNull FriendRecord friend) {
        contactLinkFriendId = friend.user.userId;
        if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            launchContactPicker();
        } else {
            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS);
        }
    }

    private void launchContactPicker() {
        if (contactLinkFriendId == null) return;
        if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Our own list: the Contacts app's picker can drop its result (AOSP Contacts does whenever it
            // stops for its own permission screen first), which made linking silently do nothing.
            ContactChooser.show(requireContext(), this::onContactPicked);
            return;
        }
        try {
            // Without the permission, some contacts apps still grant access to the one picked contact.
            pickContactLauncher.launch(null);
        } catch (android.content.ActivityNotFoundException e) {
            contactLinkFriendId = null;
            Toast.makeText(requireContext(), R.string.no_contacts_app, Toast.LENGTH_SHORT).show();
        }
    }

    private void onContactPicked(@Nullable Uri contactUri) {
        byte[] friendId = contactLinkFriendId;
        contactLinkFriendId = null;
        if (contactUri == null || friendId == null) {
            return; // cancelled
        }
        var context = requireContext().getApplicationContext();
        byte[] account = Prefs.get(context).getUserId();
        App.runInBackground(() -> {
            if (java.util.Arrays.equals(account, Prefs.get(context).getUserId())) {
                if (!LinkedContacts.linkPickedContact(friendId, contactUri)) {
                    App.runOnUiThread(() -> Toast.makeText(context, R.string.contact_read_error, Toast.LENGTH_LONG).show());
                } else {
                    // Say what happened, so a link is never silent (name and, if the contact has one, photo).
                    String name = LinkedContacts.name(friendId);
                    App.runOnUiThread(() -> Toast.makeText(context, context.getString(R.string.linked_contact_toast, name),
                            Toast.LENGTH_SHORT).show());
                }
            }
        });
    }

    //endregion

    //region InfoPanel listener

    private final InfoPanel.Listener infoPanelListener = new InfoPanel.Listener() {

        @Override
        public void onInfoPanelCloseRequested() {
            // Same as tapping an empty spot on the map.
            friendForCameraToTrack = -1;
            if (mapReady()) friendMap.setSelected(friendForCameraToTrack);
            binding.myLocationFab.setSelected(false);
            infoPanel.hide();
            binding.timedShareFab.setVisibility(View.VISIBLE);
            if (mapReady()) friendMap.hideErrorCircle();
        }

        @Override
        public void onInfoPanelNicknameDraftChanged(long friendId, @Nullable String draft) {
            viewModel.setNicknameDraft(friendId, draft);
        }

        @Override
        public void onInfoPanelLocationRequested(@NonNull FriendRecord friend) {
            App.runInBackground(new WorkerRunnable() {
                @Override
                public void run() {
                    if (friend.receivingBoxId == null) {
                        L.w("Location request skipped because incoming sharing is off");
                        return;
                    }
                    L.i("Requesting a friend location update");
                    UserComm comm = UserComm.newLocationUpdateRequest();
                    if (!UpdateStatusTracker.startRequest(friend.id)) return;
                    String errMsg = OscarClient.queueSendMessage(OscarClient.getQueue(requireContext()), friend.user, keyPair, accessToken, comm.toJSON(), true, true);
                    if (errMsg != null) {
                        L.w("manual location request failed: " + errMsg);
                    }
                }
            });
        }

        @Override
        public void onInfoPanelBlockFriend(@NonNull FriendRecord friend) {
            Context context = requireContext().getApplicationContext();
            byte[] account = Prefs.get(context).getUserId();
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(getString(R.string.confirm_friend_action, getString(R.string.remove_and_block), Nicknames.displayName(friend.user)))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.remove_and_block, (dialog, which) -> App.runInBackground(() -> {
                        if (!java.util.Arrays.equals(account, Prefs.get(context).getUserId())) return;
                        try {
                            var user = new io.pijun.george.database.Snapshot.User();
                            user.userId = friend.user.userId;
                            user.username = friend.user.username;
                            user.publicKey = friend.user.publicKey;
                            FriendRequests.block(user);
                        } catch (java.io.IOException | DB.DBException error) {
                            L.w("Unable to block friend", error);
                            App.runOnUiThread(() -> Toast.makeText(context, R.string.friend_request_error, Toast.LENGTH_SHORT).show());
                        }
                    }))
                    .show();
        }

        @Override
        public void onInfoPanelRemoveFriend(@NonNull FriendRecord friend) {
            ZoodDialog dialog = ZoodDialog.newInstance(getString(R.string.remove_friend_prompt_msg));
            dialog.setTitle(getString(R.string.remove_friend_interrogative));
            dialog.setButton1(getString(R.string.remove), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    App.runInBackground(new WorkerRunnable() {
                        @Override
                        public void run() {
                            friendshipManager.removeFriend(friend, MainFragment.this::onRemoveFriendFinished);
                        }
                    });
                }
            });
            dialog.setButton2(getString(R.string.cancel), null);
            dialog.show(getParentFragmentManager(), null);
        }

        @Override
        public void onInfoPanelOpenInMaps(@NonNull String displayName, @NonNull FriendLocation location) {
            // Label the pin with the same name the card shows, encoded so spaces or "()" can't break the URI.
            var geoStr = String.format(Locale.ENGLISH, "geo:0,0?q=%f,%f(%s)",
                    location.latitude, location.longitude, Uri.encode(displayName));
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(geoStr));
            try {
                startActivity(i);
            } catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(requireContext(), R.string.no_maps_app, Toast.LENGTH_SHORT).show();
            }
        }

        @Override
        public void onInfoPanelLinkContact(@NonNull FriendRecord friend) {
            String linkedName = LinkedContacts.name(friend.user.userId);
            var dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(linkedName == null ? R.string.link_contact : R.string.linked_contact)
                    .setMessage(linkedName == null
                            ? getString(R.string.link_contact_explanation)
                            : getString(R.string.linked_contact_msg, linkedName) + "\n\n" + getString(R.string.link_contact_explanation))
                    .setPositiveButton(linkedName == null ? R.string.choose_contact : R.string.choose_different_contact,
                            (d, which) -> pickContactFor(friend))
                    .setNegativeButton(R.string.cancel, null);
            if (linkedName != null) {
                dialog.setNeutralButton(R.string.unlink_contact, (d, which) ->
                        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                                .setTitle(getString(R.string.confirm_unlink_contact, Nicknames.displayName(friend.user)))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(R.string.unlink_contact, (confirm, button) -> LinkedContacts.unlink(friend.user.userId))
                                .show());
            }
            dialog.show();
        }

        @Override
        public void onInfoPanelShareToggled(@NonNull FriendRecord friend, boolean shouldShare) {
            App.runInBackground(new WorkerRunnable() {
                @Override
                public void run() {
                    if (shouldShare) {
                        friendshipManager.startSharingWith(friend, MainFragment.this::onStartShareFinished);
                    } else {
                        friendshipManager.stopSharingWith(friend, MainFragment.this::onStopShareFinished);
                    }
                }
            });
        }

        @Override
        public void onInfoPanelViewSafetyNumber(@NonNull FriendRecord friend) {
            Prefs prefs = Prefs.get(requireContext());
            String username = prefs.getUsername();
            SafetyNumberFragment fragment = SafetyNumberFragment.newInstance(username,
                    keyPair.publicKey,
                    friend.user.username,
                    friend.user.publicKey,
                    Nicknames.displayName(friend.user));
            fragment.show(getParentFragmentManager(), "safety-number");
        }
    };

    //endregion



    //region DB.Listener

    @Override
    public void onFriendLocationUpdated(final FriendLocation loc) {
        // If the info panel is already showing for this friend, update it
        final FriendRecord friend = infoPanel.getFriend();
        if (friend != null && friend.id == loc.friendId) {
            showInfoPanel(friend, loc);
        }

        // also update the position of the friend's symbol
        updateFriendSymbolLocation(loc);

        // if the camera is tracking this friend, update the camera position
        if (friendForCameraToTrack == loc.friendId && mapReady()) {
            queueFriendFocus(false);
        }
    }

    @Override
    public void onFriendRemoved(long friendId) {
        removeFriendFromMap(friendId);
        if (infoPanel == null) {
            return;
        }
        // if the info panel is showing their info, hide it
        if (infoPanel.isHidden()) {
            return;
        }
        FriendRecord friend = infoPanel.getFriend();
        if (friend != null && friend.id == friendId) {
            infoPanel.hide();
            friendForCameraToTrack = -1;
            if (mapReady()) friendMap.setSelected(friendForCameraToTrack);
            binding.timedShareFab.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onLocationSharingGranted(long userId) {
        L.i("onLocationSharingGranted");
        if (oscarSocket == null) {
            return;
        }
        final FriendRecord friend = DB.get().getFriendByUserId(userId);
        if (friend == null) {
            L.w("MapActivity.onLocationSharingGranted didn't find friend record");
            return;
        }
        // Perform the null check because the location sharing grant may have been revoked.
        // (If the other person is flipping the sharing switch back and forth).
        if (friend.receivingBoxId != null) {
            L.i("onLocationSharingGranted: friend found. will watch");
            oscarSocket.watch(friend.receivingBoxId);
        }

        App.runOnUiThread(() -> {
            if (infoPanel != null && infoPanel.getFriendId() == friend.id) {
                infoPanel.refreshSharingGrant(friend);
            }
        });
    }

    @Override
    public void onLocationSharingRevoked(long userId) {
        // remove the map marker, if there is one
        DB db = DB.get();
        FriendRecord friend = db.getFriendByUserId(userId);
        if (friend == null) {
            return;
        }
        App.runOnUiThread(() -> {
            removeFriendFromMap(friend.id);

            // If the friend is currently visible on the info panel, update the panel
            if (infoPanel.getFriendId() == friend.id) {
                showInfoPanel(friend, null);
            }
        });
    }

    @Override
    public void onStartedSharingWithUser(long userId) {
        // This is called when we add a friend, or when we re-enable sharing with a friend
        FriendRecord friend = DB.get().getFriendByUserId(userId);
        if (friend == null) {
            L.w("MapActivity.onStartedSharingWithUser couldn't obtain a FriendRecord");
            return;
        }

        // update the FriendRecord in the info panel, if necessary
        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                if (infoPanel.getFriendId() == friend.id) {
                    infoPanel.updateFriendRecord(friend);
                }
            }
        });
    }

    @Override
    public void onStoppedSharingWithUser(long userId) {
        // This is called when we stopped sharing with another user
        // e.g. we toggled the share switch on the info panel
        FriendRecord friend = DB.get().getFriendByUserId(userId);
        if (friend == null) {
            L.w("MapActivity.onStoppedSharingWithUser couldn't obtain a FriendRecord");
            return;
        }

        // update the FriendRecord in the info panel, if necessary
        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                if (infoPanel.getFriendId() == friend.id) {
                    infoPanel.updateFriendRecord(friend);
                }
            }
        });
    }

    //endregion

    //region AuthenticationManager.Listener

    @Override
    public void onUserLoggedOut() {
        Intent i = WelcomeActivity.newIntent(requireContext());
        startActivity(i);
        requireActivity().finish();
    }

    //endregion

    //region AvatarManager.Listener

    private final Runnable namesChanged = this::refreshNicknameAvatars;

    private void refreshNicknameAvatars() {
        App.runInBackground(() -> {
            if (!isAdded()) {
                return;
            }
            for (FriendRecord friend : DB.get().getFriends()) {
                avatarListener.onAvatarUpdated(friend.user.username);
            }
        });
    }

    private final AvatarManager.Listener avatarListener = new AvatarManager.Listener() {
        @Override
        public void onAvatarUpdated(@Nullable String username) {
            Context context = getContext();
            if (username == null || context == null) {
                return;
            }
            App.runInBackground(new WorkerRunnable() {
                @Override
                public void run() {
                    UserRecord user = DB.get().getUser(username);
                    if (user == null) {
                        L.w("Ignored an avatar update for an unknown user");
                        return;
                    }
                    FriendRecord friend = DB.get().getFriendByUserId(user.id);
                    if (friend == null) {
                        // This person is no friend of ours. Get outta here.
                        return;
                    }
                    Bitmap icon = AvatarRenderer.getFriendBitmap(context, user, R.dimen.thirtySix);
                    App.runOnUiThread(new UiRunnable() {
                        @Override
                        public void run() {
                            if (!mapReady()) {
                                return;
                            }

                            FriendMap.Pin s = friendMap.get(friend.id);
                            if (s != null) {
                                s.onAvatarUpdated(icon);
                            }
                        }
                    });
                }
            });
        }
    };

    //endregion

    //region OscarSocket.Listener

    private final OscarSocket.Listener oscarSocketListener = new OscarSocket.Listener() {

        @Override
        public void onConnect() {
            App.runOnUiThread(new UiRunnable() {
                @Override
                public void run() {
                    if (binding != null) notConnectedNotifier.hide();
                }
            });
            String token = Prefs.get(App.getApp()).getAccessToken();
            if (token != null) MessageProcessor.retrieveAndProcessNewMessages(token);
        }

        @Override
        public void onDisconnect(int code, String reason) {
            if (code == OscarSocket.CLOSE_CODE_INVALID_TOKEN) {
                Context ctx = getContext();
                if (ctx != null) {
                    AuthenticationManager.get().logOut(ctx, null);
                }
                return;
            }
            if (!isVisible()) {
                return;
            }
            App.runOnUiThread(new UiRunnable() {
                @Override
                public void run() {
                    notConnectedNotifier.show();
                }
            });
            try {
                // sleep for a bit before attempting to reconnect
                Thread.sleep(5000);
            } catch (InterruptedException ignore) {}
            // are we still running after our siesta?
            if (!App.isInForeground) {
                return;
            }
            String token = Prefs.get(App.getApp().getApplicationContext()).getAccessToken();
            if (token == null) {
                return;
            }
            oscarSocket = new OscarSocket(oscarSocketListener);
            oscarSocket.connect(token);
            ArrayList<FriendRecord> friends = DB.get().getFriends();
            for (FriendRecord f : friends) {
                if (f.receivingBoxId != null) {
                    oscarSocket.watch(f.receivingBoxId);
                }
            }
        }

        @Override
        public void onPackageReceived(@NonNull byte[] boxId, @NonNull EncryptedData data) {
            FriendRecord friend = DB.get().getFriendByReceivingBoxId(boxId);
            if (friend == null) {
                for (FriendRecord candidate : DB.get().getFriends()) {
                    var share = TemporaryFriendShares.get(candidate, false);
                    if (share != null && java.util.Arrays.equals(share.box, boxId)) {
                        TemporaryFriendShares.acceptPackage(candidate, boxId, data, accessToken);
                        break;
                    }
                }
                return;
            }
            MessageProcessor.Result result = MessageProcessor.decryptAndProcess(App.getApp().getApplicationContext(), friend.user.userId, data.cipherText, data.nonce);
            if (result != MessageProcessor.Result.Success) {
                L.i("MF error decrypting+processing dropped package: " + result);
            }
        }

        @Override
        public void onPushNotificationReceived(@NonNull PushNotification notification) {
            L.i("MF.onPushNotificationReceived");
            // The live request service has its own socket and handles messages; don't process them twice.
            if (LiveRequestService.isRunning()) {
                return;
            }
            MessageProcessor.receiveSocketNotification(notification);
        }
    };

    //endregion

    //region LocationListenerCompat

    @WorkerThread
    public void onLocationChanged(Location location) {
        if (location == null) {
            return;
        }

        App.runOnUiThread(new UiRunnable() {
            @Override
            public void run() {
                Context ctx = getContext();
                if (ctx == null || !mapReady()) {
                    return;
                }
                friendMap.updateMyLocation(ctx, location);

                // if the camera is tracking the user, update the camera position
                if (friendForCameraToTrack == 0) {
                    if (mapReady() && !isFlyingCameraToMyLocation) {
                        friendMap.animateCenter(new LatLng(location.getLatitude(), location.getLongitude()));
                    }
                }
            }
        });

        // share the location with all the user's friends
        LocationUtils.upload(location);
    }

    private final UpdateStatusTracker.Listener updateStatusTrackerListener = new UpdateStatusTracker.Listener() {
        @Override
        public void onUpdateStatusChanged(long friendId) {
            if (infoPanel == null) {
                return;
            }

            if (infoPanel.getFriendId() == friendId) {
                infoPanel.updateRefreshProgressBarState(friendId);
            }
        }
    };
}
