package com.example.securityalarm;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

final class AlarmNotifications {

    static final String CHANNEL_ID = "security_alerts_v4";
    static final String MONITORING_CHANNEL_ID = "security_monitoring_v2";
    private static final String TAG = "SecurityAlarm";
    private static final String PREFERENCES_NAME = "security_alarm_preferences";
    private static final String SHOWN_EVENTS_KEY = "shown_alarm_event_ids";
    private static final int MAX_STORED_EVENT_IDS = 80;

    private AlarmNotifications() {
    }

    static void initialize(Context context) {
        Context appContext = context.getApplicationContext();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || notificationPolicyAccessGranted(appContext)) {
            createNotificationChannels(appContext);
        }
    }

    static synchronized boolean show(Context context, String title, String body, String eventId) {
        Context appContext = context.getApplicationContext();
        if (!notificationsAllowed(appContext)) {
            Log.w(TAG, "Alarm notification was not shown because notifications are disabled.");
            return false;
        }

        SharedPreferences preferences = appContext.getSharedPreferences(
                PREFERENCES_NAME, Context.MODE_PRIVATE);
        String deduplicationKey = TextUtils.isEmpty(eventId)
                ? "local-" + UUID.randomUUID()
                : eventId.trim();
        Set<String> shownEventIds = new LinkedHashSet<>(
                preferences.getStringSet(SHOWN_EVENTS_KEY, new LinkedHashSet<>()));
        if (shownEventIds.contains(deduplicationKey)) {
            return false;
        }

        initialize(appContext);
        Intent launchIntent = new Intent(appContext, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                appContext,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_security)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setColor(ContextCompat.getColor(appContext, R.color.alert_red))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setContentIntent(pendingIntent)
                .build();

        int notificationId = deduplicationKey.hashCode();
        if (notificationId == 0) {
            notificationId = 1;
        }
        try {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification);
        } catch (SecurityException exception) {
            Log.w(TAG, "System notification permission was revoked.", exception);
            return false;
        }

        shownEventIds.add(deduplicationKey);
        while (shownEventIds.size() > MAX_STORED_EVENT_IDS) {
            shownEventIds.remove(shownEventIds.iterator().next());
        }
        preferences.edit().putStringSet(SHOWN_EVENTS_KEY, shownEventIds).apply();
        return true;
    }

    static boolean notificationsAllowed(Context context) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            NotificationChannel channel = manager == null
                    ? null : manager.getNotificationChannel(CHANNEL_ID);
            return channel != null
                    && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        }
        return true;
    }

    static boolean notificationPolicyAccessGranted(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        return manager != null && manager.isNotificationPolicyAccessGranted();
    }

    static String notificationSetupIssue(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return "Allow notifications for Security Alarm.";
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return "Turn on Allow notifications for Security Alarm.";
        }
        if (!notificationPolicyAccessGranted(context)) {
            return "Allow Security Alarm to bypass Do Not Disturb.";
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            NotificationChannel alerts = manager == null
                    ? null : manager.getNotificationChannel(CHANNEL_ID);
            if (alerts == null || alerts.getImportance() < NotificationManager.IMPORTANCE_HIGH) {
                return "Enable the Security alerts notification category.";
            }
            if (alerts.getSound() == null) {
                return "Turn on Ring for the Security alerts category.";
            }
            if (!alerts.shouldVibrate()) {
                return "Turn on Vibrate for the Security alerts category.";
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !alerts.canBypassDnd()) {
                return "Enable Allow in Do Not Disturb for Security alerts.";
            }
            NotificationChannel monitoring = manager.getNotificationChannel(MONITORING_CHANNEL_ID);
            if (monitoring == null
                    || monitoring.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                return "Enable the Background monitoring notification category.";
            }
        }
        return null;
    }

    private static void createNotificationChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            Log.e(TAG, "Notification manager is unavailable; cannot create alarm channels.");
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Security alerts", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Urgent alerts from your security sensors");
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[]{0, 400, 200, 400, 200, 700});
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && manager.isNotificationPolicyAccessGranted()) {
            channel.setBypassDnd(true);
        }
        channel.setSound(Settings.System.DEFAULT_NOTIFICATION_URI,
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .build());
        manager.createNotificationChannel(channel);

        NotificationChannel monitoring = new NotificationChannel(
                MONITORING_CHANNEL_ID, "Background monitoring",
                NotificationManager.IMPORTANCE_LOW);
        monitoring.setDescription("Shows when background security monitoring is active.");
        manager.createNotificationChannel(monitoring);
    }
}
