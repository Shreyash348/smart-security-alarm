package com.example.securityalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.Locale;

public final class AlarmMonitoringService extends Service {

    static final String ACTION_START = "com.example.securityalarm.action.START_MONITORING";

    private static final String TAG = "SecurityAlarm";
    private static final String PREFERENCES_NAME = "security_alarm_preferences";
    private static final String MONITORING_CHANNEL_ID = AlarmNotifications.MONITORING_CHANNEL_ID;
    private static final String FOREGROUND_KEY = "app_in_foreground";
    private static final String SERVICE_ACTIVE_KEY = "monitoring_service_active";
    private static final String SERVICE_ERROR_KEY = "monitoring_service_error";
    private static final int NOTIFICATION_ID = 7101;
    private static final long HEARTBEAT_FRESHNESS_MS = 45_000L;
    private static final String[] SUPPORTED_SENSORS = {
            "LASER", "NORTH", "SOUTH", "EAST", "WEST", "FRONT", "REAR",
            "LEFT", "RIGHT", "NORTHEAST", "NORTHWEST", "SOUTHEAST", "SOUTHWEST"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AlarmOutputController alarmOutputs = new AlarmOutputController();
    private final Runnable stateRefresh = new Runnable() {
        @Override
        public void run() {
            reevaluateAlarm();
            updateForegroundNotification();
            handler.postDelayed(this, 2_000L);
        }
    };

    private SharedPreferences preferences;
    private DatabaseReference connectedReference;
    private DatabaseReference currentReference;
    private DatabaseReference onlineReference;
    private ValueEventListener connectedListener;
    private ValueEventListener currentListener;
    private ValueEventListener onlineListener;
    private String uid;
    private String eventId;
    private String notificationAttemptEventId;
    private String sensorName;
    private String currentState;
    private boolean firebaseConnected;
    private boolean deviceOnline;
    private long deviceLastSeen;
    private String lastForegroundStatus;

    @Override
    public void onCreate() {
        super.onCreate();
        preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE);
        ensureMonitoringChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startAsForeground();
        } catch (SecurityException | IllegalStateException exception) {
            Log.e(TAG, "Could not start background monitoring foreground service.", exception);
            preferences.edit().putBoolean(SERVICE_ACTIVE_KEY, false)
                    .putBoolean(SERVICE_ERROR_KEY, true).apply();
            alarmOutputs.stop();
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        preferences.edit().putBoolean(SERVICE_ACTIVE_KEY, false)
                .putBoolean(SERVICE_ERROR_KEY, false).apply();

        if (intent == null) {
            preferences.edit().putBoolean(FOREGROUND_KEY, false).apply();
        }
        if (!preferences.getBoolean("monitoring_armed", false)) {
            stopMonitoring();
            return START_NOT_STICKY;
        }

        String requestedUid = intent == null ? null : intent.getStringExtra("uid");
        if (!TextUtils.isEmpty(requestedUid)) {
            uid = requestedUid;
        } else if (uid == null && FirebaseAuth.getInstance().getCurrentUser() != null) {
            uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        }
        if (TextUtils.isEmpty(uid)) {
            Log.e(TAG, "Monitoring is armed but no authenticated user is available.");
            disableMonitoringForNotificationSettings("No authenticated user is available.");
            return START_NOT_STICKY;
        }

        AlarmNotifications.initialize(this);
        String setupIssue = AlarmNotifications.notificationSetupIssue(this);
        if (setupIssue != null) {
            disableMonitoringForNotificationSettings(setupIssue);
            return START_NOT_STICKY;
        }

        attachFirebaseListeners();
        preferences.edit().putBoolean(SERVICE_ACTIVE_KEY, true).apply();
        reevaluateAlarm();
        updateForegroundNotification();
        handler.removeCallbacks(stateRefresh);
        handler.postDelayed(stateRefresh, 2_000L);
        return START_STICKY;
    }

    private void startAsForeground() {
        Notification notification = buildForegroundNotification(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void attachFirebaseListeners() {
        if (connectedReference != null) {
            return;
        }
        DatabaseReference userReference = FirebaseDatabase
                .getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                .getReference("users").child(uid);
        currentReference = userReference.child("device").child("current");
        onlineReference = userReference.child("device").child("online");
        connectedReference = FirebaseDatabase
                .getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                .getReference(".info").child("connected");

        connectedListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                firebaseConnected = Boolean.TRUE.equals(snapshot.getValue());
                reevaluateAlarm();
                updateForegroundNotification();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Log.e(TAG, "Firebase connection monitoring was cancelled: "
                        + error.getMessage());
                firebaseConnected = false;
                reevaluateAlarm();
                updateForegroundNotification();
            }
        };
        currentListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                String newState = readString(snapshot.child("state"));
                String newEventId = readString(snapshot.child("eventId"));
                String newSensor = readString(snapshot.child("sensor"));
                boolean changedEvent = !TextUtils.isEmpty(newEventId)
                        && !newEventId.equals(eventId);
                currentState = newState == null ? null : newState.trim().toUpperCase(Locale.ROOT);
                if (!TextUtils.isEmpty(newEventId)) {
                    eventId = newEventId;
                }
                sensorName = TextUtils.isEmpty(newSensor) ? null : newSensor.trim();
                if (changedEvent) {
                    notificationAttemptEventId = null;
                }
                reevaluateAlarm();
                updateForegroundNotification();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Log.e(TAG, "Firebase sensor monitoring was cancelled: "
                        + error.getMessage());
                currentState = null;
                reevaluateAlarm();
                updateForegroundNotification();
            }
        };
        onlineListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                boolean onlineValue = Boolean.TRUE.equals(snapshot.child("online").getValue());
                Long lastSeenValue = readLong(snapshot.child("lastSeen"));
                deviceOnline = onlineValue;
                deviceLastSeen = lastSeenValue == null ? 0L : lastSeenValue;
                reevaluateAlarm();
                updateForegroundNotification();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Log.e(TAG, "Firebase device status monitoring was cancelled: "
                        + error.getMessage());
                deviceOnline = false;
                deviceLastSeen = 0L;
                reevaluateAlarm();
                updateForegroundNotification();
            }
        };
        connectedReference.addValueEventListener(connectedListener);
        currentReference.addValueEventListener(currentListener);
        onlineReference.addValueEventListener(onlineListener);
    }

    private Long readLong(DataSnapshot snapshot) {
        Object value = snapshot.getValue();
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong((String) value);
            } catch (NumberFormatException exception) {
                Log.w(TAG, "Ignoring malformed device heartbeat timestamp.");
            }
        }
        return null;
    }

    private String readString(DataSnapshot snapshot) {
        Object value = snapshot.getValue();
        return value instanceof String ? (String) value : null;
    }

    private void reevaluateAlarm() {
        String setupIssue = AlarmNotifications.notificationSetupIssue(this);
        if (setupIssue != null) {
            disableMonitoringForNotificationSettings(setupIssue);
            return;
        }
        boolean shouldAlarm = preferences.getBoolean("monitoring_armed", false)
                && !isAppInForeground()
                && firebaseConnected
                && isDeviceOnline()
                && isSupportedSensor(sensorName)
                && "ALERT".equals(currentState);
        if (shouldAlarm && !TextUtils.isEmpty(eventId)
                && !eventId.equals(notificationAttemptEventId)) {
            notificationAttemptEventId = eventId;
            AlarmNotifications.show(this, "Perimeter alarm",
                    "A sensor reported an alert (" + sensorName + ").", eventId);
        }
        boolean soundEnabled = preferences.getBoolean("sound_alerts", true);
        boolean vibrationEnabled = preferences.getBoolean("vibration_enabled", true);
        if (shouldAlarm && (soundEnabled || vibrationEnabled)) {
            alarmOutputs.start(this, soundEnabled, vibrationEnabled);
        } else {
            alarmOutputs.stop();
        }
    }

    private boolean isDeviceOnline() {
        long heartbeatAge = System.currentTimeMillis() - deviceLastSeen;
        return deviceOnline && deviceLastSeen > 0L && heartbeatAge >= -30_000L
                && heartbeatAge <= HEARTBEAT_FRESHNESS_MS;
    }

    private boolean isAppInForeground() {
        return preferences.getBoolean(FOREGROUND_KEY, false);
    }

    private boolean isSupportedSensor(String sensor) {
        if (TextUtils.isEmpty(sensor)) {
            return false;
        }
        for (String supportedSensor : SUPPORTED_SENSORS) {
            if (supportedSensor.equalsIgnoreCase(sensor)) {
                return true;
            }
        }
        return false;
    }

    private void updateForegroundNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        boolean online = isDeviceOnline();
        String status = !online ? "Waiting for sensor · alerts remain armed"
                : "ALERT".equals(currentState) && isSupportedSensor(sensorName)
                ? "Alarm active · " + sensorName
                : "Connected sensor · alerts active";
        if (manager != null && preferences.getBoolean("monitoring_armed", false)
                && !status.equals(lastForegroundStatus)) {
            lastForegroundStatus = status;
            try {
                manager.notify(NOTIFICATION_ID, buildForegroundNotification(status));
            } catch (SecurityException exception) {
                Log.w(TAG, "Could not update the monitoring notification.", exception);
            }
        }
    }

    private Notification buildForegroundNotification(boolean online) {
        return buildForegroundNotification(online
                ? "Connected sensor · alerts active"
                : "Waiting for sensor · alerts remain armed");
    }

    private Notification buildForegroundNotification(String status) {
        Intent launchIntent = new Intent(this, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 7101, launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, MONITORING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_security)
                .setContentTitle("Security monitoring active")
                .setContentText(status)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void ensureMonitoringChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            Log.e(TAG, "Notification manager is unavailable.");
            return;
        }
        if (manager.getNotificationChannel(MONITORING_CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    MONITORING_CHANNEL_ID, "Background monitoring",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shows when background security monitoring is active.");
            try {
                manager.createNotificationChannel(channel);
            } catch (RuntimeException exception) {
                Log.e(TAG, "Could not create the foreground-service notification channel.",
                        exception);
            }
        }
    }

    private void detachFirebaseListeners() {
        if (connectedReference != null && connectedListener != null) {
            connectedReference.removeEventListener(connectedListener);
        }
        if (currentReference != null && currentListener != null) {
            currentReference.removeEventListener(currentListener);
        }
        if (onlineReference != null && onlineListener != null) {
            onlineReference.removeEventListener(onlineListener);
        }
        connectedReference = null;
        currentReference = null;
        onlineReference = null;
        connectedListener = null;
        currentListener = null;
        onlineListener = null;
    }

    private void stopMonitoring() {
        preferences.edit().putBoolean("monitoring_armed", false).apply();
        preferences.edit().putBoolean(SERVICE_ACTIVE_KEY, false).apply();
        preferences.edit().putBoolean(SERVICE_ERROR_KEY, false).apply();
        detachFirebaseListeners();
        handler.removeCallbacks(stateRefresh);
        alarmOutputs.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void disableMonitoringForNotificationSettings(String reason) {
        Log.w(TAG, "Disabling monitoring because required notification settings are unavailable: "
                + reason);
        preferences.edit().putBoolean("monitoring_armed", false)
                .putBoolean(SERVICE_ACTIVE_KEY, false)
                .putBoolean(SERVICE_ERROR_KEY, true).apply();
        if (!TextUtils.isEmpty(uid)) {
            FirebaseDatabase.getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                    .getReference("users").child(uid).child("settings")
                    .child("monitoringArmed").setValue(false)
                    .addOnFailureListener(error ->
                            Log.e(TAG, "Could not sync notification-related disarm.", error));
        }
        detachFirebaseListeners();
        handler.removeCallbacks(stateRefresh);
        alarmOutputs.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        detachFirebaseListeners();
        handler.removeCallbacks(stateRefresh);
        alarmOutputs.stop();
        preferences.edit().putBoolean(SERVICE_ACTIVE_KEY, false).apply();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    static void start(android.content.Context context, String uid) {
        Intent intent = new Intent(context, AlarmMonitoringService.class)
                .setAction(ACTION_START)
                .putExtra("uid", uid);
        ContextCompat.startForegroundService(context, intent);
    }

    static void stop(android.content.Context context) {
        context.stopService(new Intent(context, AlarmMonitoringService.class));
    }
}
