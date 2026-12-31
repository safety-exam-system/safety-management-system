package app.vercel.ehs_management_system.twa;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import android.content.SharedPreferences;

public class CentralFirebaseMessagingService
        extends FirebaseMessagingService {

    private static final String CHANNEL_ID = "hse_central_notifications";
    private static final String CHANNEL_NAME = "HSE Notifications";

    private static final String APP_URL =
            "https://ehs-management-system.vercel.app/";
@Override
public void onNewToken(@NonNull String token) {
    super.onNewToken(token);

    SharedPreferences preferences =
            getSharedPreferences("hse_notification", MODE_PRIVATE);

    preferences.edit()
            .putString("fcm_token", token)
            .apply();
}
    @Override
    public void onMessageReceived(@NonNull RemoteMessage remoteMessage) {
        super.onMessageReceived(remoteMessage);

        if (remoteMessage.getData().isEmpty()) {
            return;
        }

        String title = remoteMessage.getData().get("title");
        String body = remoteMessage.getData().get("body");
        String deepLink = remoteMessage.getData().get("deep_link");
        String entityId = remoteMessage.getData().get("entity_id");

        if (title == null || title.trim().isEmpty()) {
            title = "HSE Management System";
        }

        if (body == null || body.trim().isEmpty()) {
            body = "You have a new notification.";
        }

        showNotification(title, body, deepLink, entityId);
    }

    private void showNotification(
            String title,
            String body,
            String deepLink,
            String entityId) {

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        NotificationManager manager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);

        if (manager == null) {
            return;
        }

        createNotificationChannel(manager);

        Intent intent = new Intent(this, LauncherActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(getSafeDeepLink(deepLink));
        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        int requestCode = entityId != null
                ? entityId.hashCode()
                : (int) System.currentTimeMillis();

        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT |
                        PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder builder;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this)
                    .setPriority(Notification.PRIORITY_HIGH);
        }

        builder
                .setSmallIcon(getApplicationInfo().icon)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setDefaults(Notification.DEFAULT_ALL);

        int notificationId = entityId != null
                ? entityId.hashCode()
                : (int) System.currentTimeMillis();

        manager.notify(notificationId, builder.build());
    }

    private void createNotificationChannel(NotificationManager manager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
            );

            channel.setDescription(
                    "Notifications from HSE Management System projects"
            );
            channel.enableVibration(true);
            channel.setLockscreenVisibility(
                    Notification.VISIBILITY_PRIVATE
            );

            manager.createNotificationChannel(channel);
        }
    }

    private Uri getSafeDeepLink(String deepLink) {
        if (deepLink != null && !deepLink.trim().isEmpty()) {
            try {
                Uri uri = Uri.parse(deepLink);

                if ("https".equals(uri.getScheme()) &&
                        "ehs-management-system.vercel.app"
                                .equals(uri.getHost())) {
                    return uri;
                }
            } catch (Exception ignored) {
                // Use the HSE home page if the link is invalid.
            }
        }

        return Uri.parse(APP_URL);
    }
}