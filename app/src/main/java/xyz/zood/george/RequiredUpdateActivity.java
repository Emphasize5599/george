package xyz.zood.george;

import android.content.Intent;
import android.net.Uri;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import io.pijun.george.App;

public abstract class RequiredUpdateActivity extends AppCompatActivity {
    private static final String POLICY = "https://raw.githubusercontent.com/Emphasize5599/family-locator-ios/main/Docs/minimum-builds.json";
    private AlertDialog updateDialog;
    private boolean checking;

    @Override protected void onResume() {
        super.onResume();
        showRequirement(minimumBuild());
        checkPolicy();
    }

    private int minimumBuild() {
        return getPreferences(MODE_PRIVATE).getInt("minimumCompatibleBuild", 0);
    }

    private void checkPolicy() {
        if (checking) return;
        checking = true;
        App.runInBackground(() -> {
            int minimum = fetchMinimum();
            runOnUiThread(() -> {
                checking = false;
                if (minimum >= 0) getPreferences(MODE_PRIVATE).edit().putInt("minimumCompatibleBuild", minimum).apply();
                if (!isFinishing() && !isDestroyed()) showRequirement(minimumBuild());
            });
        });
    }

    private static int fetchMinimum() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(POLICY).openConnection();
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(4000);
            connection.setUseCaches(false);
            if (connection.getResponseCode() != 200) return -1;
            try (var stream = connection.getInputStream(); var data = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[1024];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (data.size() + count > 4096) return -1;
                    data.write(buffer, 0, count);
                }
                String channel = BuildConfig.FLAVOR.equals("playStore") ? "androidPlay" : "androidGitHub";
                Object value = new JSONObject(data.toString(StandardCharsets.UTF_8.name())).get(channel);
                return value instanceof Integer ? (Integer) value : -1;
            }
        } catch (Exception ignored) {
            return -1;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void showRequirement(int minimum) {
        if (minimum <= BuildConfig.VERSION_CODE) {
            if (updateDialog != null) updateDialog.dismiss();
            return;
        }
        if (updateDialog != null && updateDialog.isShowing()) return;
        updateDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_required)
                .setMessage(R.string.update_required_description)
                .setPositiveButton(R.string.get_update, null)
                .setNegativeButton(R.string.check_update_again, null)
                .setCancelable(false)
                .show();
        updateDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String destination = BuildConfig.FLAVOR.equals("playStore")
                    ? "https://play.google.com/store/apps/details?id=" + getPackageName()
                    : "https://github.com/Emphasize5599/george/releases";
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(destination)));
        });
        updateDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(view -> checkPolicy());
    }
}
