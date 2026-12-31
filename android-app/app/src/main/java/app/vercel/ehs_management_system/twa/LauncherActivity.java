package app.vercel.ehs_management_system.twa;

import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.content.SharedPreferences;

import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class LauncherActivity
        extends com.google.androidbrowserhelper.trusted.LauncherActivity {

    private static final String REGISTER_URL =
            "https://ehs-management-system.vercel.app/api/notifications/register";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DeviceRegistration.register(this);

        DeviceIdentity.Identity identity;

        try {
            identity = DeviceIdentity.getOrCreate(this);
            android.util.Log.i(
                    "HSE_DEVICE",
                    "Device identity loaded successfully"
            );
        } catch (Exception e) {
            android.util.Log.e(
                    "HSE_DEVICE",
                    "Device identity failed",
                    e
            );
            return;
        }

        FirebaseMessaging.getInstance().getToken()
                .addOnCompleteListener(task -> {

                    if (!task.isSuccessful()) {
                        android.util.Log.e(
                                "HSE_DEVICE",
                                "FCM token retrieval failed"
                        );
                        return;
                    }

                    String token = task.getResult();

                    SharedPreferences preferences =
                            getSharedPreferences(
                                    "hse_notification",
                                    MODE_PRIVATE
                            );

                    preferences.edit()
                            .putString("fcm_token", token)
                            .apply();

                    registerDevice(identity, token);
                });

        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.O) {
            setRequestedOrientation(
                    ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            );
        } else {
            setRequestedOrientation(
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            );
        }
    }

    private void registerDevice(
            DeviceIdentity.Identity identity,
            String token
    ) {
        new Thread(() -> {

            HttpURLConnection connection = null;

            try {
                URL url = new URL(REGISTER_URL);

                connection =
                        (HttpURLConnection) url.openConnection();

                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setDoOutput(true);

                connection.setRequestProperty(
                        "Content-Type",
                        "application/json"
                );

                connection.setRequestProperty(
                        "Accept",
                        "application/json"
                );

                JSONObject body = new JSONObject();

                body.put("installation_id", identity.installationId);
                body.put("device_secret", identity.deviceSecret);
                body.put("fcm_token", token);
                body.put(
                        "app_package",
                        "app.vercel.ehs_management_system.twa"
                );

                body.put(
                        "device_name",
                        Build.MANUFACTURER + " " + Build.MODEL
                );

                byte[] requestBody =
                        body.toString().getBytes("UTF-8");

                try (OutputStream output =
                             connection.getOutputStream()) {
                    output.write(requestBody);
                    output.flush();
                }

                int responseCode = connection.getResponseCode();

                if (responseCode >= 200 && responseCode < 300) {
                    android.util.Log.i(
                            "HSE_DEVICE",
                            "Backend device registration successful"
                    );
                } else {
                    android.util.Log.e(
                            "HSE_DEVICE",
                            "Backend registration failed. HTTP: "
                                    + responseCode
                    );
                }

            } catch (Exception e) {
                android.util.Log.e(
                        "HSE_DEVICE",
                        "Backend registration connection failed",
                        e
                );
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }

        }).start();
    }

    @Override
    protected Uri getLaunchingUrl() {
        return super.getLaunchingUrl();
    }
}