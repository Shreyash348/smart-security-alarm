package com.example.securityalarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public final class AlarmBootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        android.content.SharedPreferences preferences = context.getSharedPreferences(
                "security_alarm_preferences", Context.MODE_PRIVATE);
        if (!preferences.getBoolean("monitoring_armed", false)) {
            return;
        }
        preferences.edit().putBoolean("app_in_foreground", false).apply();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            preferences.edit().putBoolean("monitoring_armed", false)
                    .putBoolean("monitoring_service_active", false).apply();
            Log.w("SecurityAlarm", "Skipping monitoring restart after reboot: no verified user.");
            return;
        }
        try {
            AlarmMonitoringService.start(context, user.getUid());
        } catch (IllegalStateException | SecurityException exception) {
            preferences.edit().putBoolean("monitoring_service_active", false)
                    .putBoolean("monitoring_service_error", true).apply();
            Log.e("SecurityAlarm", "Could not restart background monitoring after reboot.",
                    exception);
        }
    }
}
