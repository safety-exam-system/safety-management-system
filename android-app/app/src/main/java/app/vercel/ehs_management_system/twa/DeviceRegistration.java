package app.vercel.ehs_management_system.twa;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DeviceRegistration {

    private static final String TAG = "HSE_DEVICE_REGISTRATION";

    private static final String REGISTER_URL =
            "https://ehs-management-system.vercel.app/api/notifications/register";

    private static final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private DeviceRegistration() {}

    public static void register(Context context) {

        Context appContext = context.getApplicationContext();

        final DeviceIdentity.Identity identity;

        try {
            identity = DeviceIdentity.getOrCreate(appContext);
        } catch (Exception e) {
            Log.e(TAG, "Device identity unavailable", e);
            return;
        }

        FirebaseMessaging.getInstance().getToken()
                .addOnCompleteListener(task -> {

                    if (!task.isSuccessful() || task.getResult() == null) {
                        Log.e(TAG, "FCM token retrieval failed");
                        return;
                    }

                    String fcmToken = task.getResult();

                    executor.execute(() ->
                            sendRegistration(
                                    identity.installationId,
                                    identity.deviceSecret,
                                    fcmToken
                            )
                    );
                });
    }

    private static void sendRegistration(
            String installationId,
            String deviceSecret,
            String fcmToken
    ) {

        HttpURLConnection connection = null;

        try {
            JSONObject payload = new JSONObject();

            payload.put("installation_id", installationId);
            payload.put("device_secret", deviceSecret);
            payload.put("fcm_token", fcmToken);
            payload.put(
                    "app_package",
                    "app.vercel.ehs_management_system.twa"
            );
            payload.put("device_name", Build.MODEL);

            URL url = new URL(REGISTER_URL);

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setDoOutput(true);
            connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8"
            );
            connection.setRequestProperty(
                    "Accept",
                    "application/json"
            );

            byte[] requestBody =
                    payload.toString().getBytes(StandardCharsets.UTF_8);

            try (OutputStream output = connection.getOutputStream()) {
                output.write(requestBody);
                output.flush();
            }

            int statusCode = connection.getResponseCode();

            InputStream stream = statusCode >= 200 && statusCode < 400
                    ? connection.getInputStream()
                    : connection.getErrorStream();

            StringBuilder response = new StringBuilder();

            if (stream != null) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(
                                stream,
                                StandardCharsets.UTF_8
                        ))) {

                    String line;

                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                }
            }

            JSONObject result =
                    new JSONObject(response.toString());

            if (statusCode >= 200 && statusCode < 300
                    && result.optBoolean("success", false)) {

                Log.i(TAG, "Device registration successful");

            } else {
                Log.e(
                        TAG,
                        "Device registration failed. HTTP status: "
                                + statusCode
                );
            }

        } catch (Exception e) {
            Log.e(TAG, "Device registration request failed", e);

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}