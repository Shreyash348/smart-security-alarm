package com.example.securityalarm;

import android.text.TextUtils;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public final class SecurityAlarmMessagingService extends FirebaseMessagingService {

    private static final String PREFERENCES_NAME = "security_alarm_preferences";

    @Override
    public void onNewToken(String token) {
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .edit().putString("fcm_token", token).apply();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            return;
        }
        String key = token.replaceAll("[.#$\\[\\]/]", "_");
        FirebaseDatabase.getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                .getReference("users")
                .child(user.getUid()).child("fcmTokens").child(key)
                .setValue(token)
                .addOnFailureListener(error ->
                        Log.e("SecurityAlarm", "Could not save refreshed FCM token", error));
    }

    @Override
    public void onMessageReceived(RemoteMessage message) {
        String state = message.getData().get("state");
        if (state != null && !"ALERT".equalsIgnoreCase(state)) {
            return;
        }
        String title = message.getNotification() == null
                ? message.getData().getOrDefault("title", "Security Alarm")
                : message.getNotification().getTitle();
        String body = message.getNotification() == null
                ? message.getData().getOrDefault("body", "A connected sensor reported an alarm.")
                : message.getNotification().getBody();
        String eventId = message.getData().get("eventId");
        AlarmNotifications.show(this,
                TextUtils.isEmpty(title) ? "Security Alarm" : title,
                TextUtils.isEmpty(body) ? "A connected sensor reported an alarm." : body,
                eventId);
    }
}
