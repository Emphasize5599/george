package xyz.zood.george;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import io.pijun.george.AuthenticationManager;
import io.pijun.george.Prefs;
import io.pijun.george.WelcomeActivity;
import io.pijun.george.crypto.KeyPair;

public class MainActivity extends AppCompatActivity {

    public static Intent newIntent(Context ctx) {
        return new Intent(ctx, MainActivity.class);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        // Remember a friend link before anything else: if nobody is signed in yet, it waits until they are.
        if (savedInstanceState == null) FriendLink.receive(getIntent());

        // Is there a user account here? If not, send them to the login/sign up screen
        if (!AuthenticationManager.isLoggedIn(this)) {
            Intent welcomeIntent = WelcomeActivity.newIntent(this);
            startActivity(welcomeIntent);
            finish();
            return;
        }

        setContentView(R.layout.activity_main);

        if (savedInstanceState == null) {
            Prefs prefs = Prefs.get(this);
            String accessToken = prefs.getAccessToken();
            if (accessToken == null) {
                throw new RuntimeException("Access token should not be null at this point");
            }
            KeyPair keyPair = prefs.getKeyPair();
            if (keyPair == null) {
                throw new RuntimeException("Key pair should not be null at this point");
            }

            if (Boolean.TRUE.equals(AccountPreferences.get(this).completedOnboarding)) {
                MainFragment fragment = MainFragment.newInstance(accessToken, keyPair);
                FragmentManager fm = getSupportFragmentManager();
                FragmentTransaction ft = fm.beginTransaction();
                ft.add(R.id.fragment_host, fragment, MainFragment.TAG);
                ft.commit();
            } else {
                OnboardingFragment fragment = OnboardingFragment.newInstance(accessToken, keyPair);
                FragmentManager fm = getSupportFragmentManager();
                FragmentTransaction ft = fm.beginTransaction();
                ft.add(R.id.fragment_host, fragment, OnboardingFragment.TAG);
                ft.commit();
            }
        }
    }

    /** A friend link opened while the app was already running (this activity is single-instance). */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        FriendLink.receive(intent);
        androidx.fragment.app.Fragment main = getSupportFragmentManager().findFragmentByTag(MainFragment.TAG);
        if (main instanceof MainFragment && main.isResumed()) {
            ((MainFragment) main).showPendingFriendLink();
            showRequestsFromNotification();
        }
    }

    void showRequestsFromNotification() {
        if (!getIntent().getBooleanExtra(RequestNotifications.OPEN_REQUESTS, false)) return;
        getIntent().removeExtra(RequestNotifications.OPEN_REQUESTS);
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragment_host, FriendRequestsFragment.newInstance(false))
                .addToBackStack(null).commit();
    }
}
