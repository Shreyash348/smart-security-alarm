package com.example.securityalarm;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.Manifest;
import android.content.pm.PackageManager;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.messaging.FirebaseMessaging;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private static final String PREFERENCES_NAME = "security_alarm_preferences";
    private static final String DARK_MODE_KEY = "dark_mode";
    private static final String EVENTS_KEY = "recent_events";
    private static final String FCM_TOKEN_KEY = "fcm_token";
    private static final long HEARTBEAT_FRESHNESS_MS = 45_000L;
    private static final String APP_FOREGROUND_KEY = "app_in_foreground";
    private static final String[] HARDWARE_SENSOR_NAMES = {
            "LASER", "NORTH", "SOUTH", "EAST", "WEST",
            "FRONT", "REAR", "LEFT", "RIGHT", "NORTHEAST", "NORTHWEST",
            "SOUTHEAST", "SOUTHWEST"
    };
    private final Set<String> activeSensors = new HashSet<>();
    private final List<String> recentEvents = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AlarmOutputController alarmOutputs = new AlarmOutputController();
    private final Runnable alarmOfflineWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!alarmActive) {
                return;
            }
            if (!isEsp32Online()) {
                activeSensors.clear();
                alarmEligible = false;
                stopAlarmOutputs();
                updateSystemStatus();
                return;
            }
            mainHandler.postDelayed(this, 1_000L);
        }
    };

    private TextView tvHeaderSubtitle;
    private TextView tvHeaderStatus;
    private TextView tvAlertBannerDetails;
    private TextView tvEmptyEvents;
    private TextView tvArmedStatus;
    private TextView tvSensorHealth;
    private TextView tvFirebaseHealth;
    private TextView tvLastMessage;
    private LinearLayout eventsContainer;
    private MaterialButton btnArm;
    private BottomNavigationView bottomNavigation;
    private SwitchCompat switchDarkMode;
    private SwitchCompat switchSound;
    private SwitchCompat switchVibration;
    private TextView tvNotificationHealth;
    private TextView tvDeviceLiveStatus;
    private View viewDeviceBeacon;
    private View alertBanner;
    private ObjectAnimator statusPulseAnimator;

    private boolean alarmActive;
    private boolean hasRenderedAlarmStatus;
    private boolean lastRenderedAlarmStatus;
    private boolean monitoringArmed;
    private boolean soundAlertsEnabled;
    private boolean vibrationEnabled;
    private boolean alarmEligible;
    private boolean deviceWasOnline;
    private SharedPreferences preferences;
    private DatabaseReference userDatabase;
    private DatabaseReference deviceCurrentReference;
    private DatabaseReference deviceOnlineReference;
    private ValueEventListener deviceCurrentListener;
    private ValueEventListener deviceOnlineListener;
    private ValueEventListener firebaseConnectionListener;
    private String lastDeviceEventId;
    private boolean hasReadDeviceSnapshot;
    private boolean firebaseConnected;
    private boolean esp32Online;
    private long esp32LastSeen;
    private ActivityResultLauncher<String> notificationPermissionLauncher;
    private final SharedPreferences.OnSharedPreferenceChangeListener monitoringServiceListener =
            (sharedPreferences, key) -> {
                if (("monitoring_service_active".equals(key)
                        || "monitoring_service_error".equals(key)) && tvArmedStatus != null) {
                    if ("monitoring_service_error".equals(key)
                            && preferences.getBoolean("monitoring_service_error", false)) {
                        monitoringArmed = preferences.getBoolean("monitoring_armed", false);
                    }
                    updateArmedState();
                }
            };
    private final Runnable firebaseHealthRefresh = new Runnable() {
        @Override
        public void run() {
            updateFirebaseHealthLabel();
            if (userDatabase != null) {
                mainHandler.postDelayed(this, 30_000L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        SharedPreferences appearancePreferences = getSharedPreferences(
                PREFERENCES_NAME, MODE_PRIVATE);
        AppCompatDelegate.setDefaultNightMode(appearancePreferences.getBoolean(DARK_MODE_KEY, false)
                ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        setContentView(R.layout.activity_main_v3);
        AlarmNotifications.initialize(this);
        registerNotificationPermissionLauncher();
        bindViews();
        preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE);
        loadPreferences();
        setupListeners();
        initializeFirebaseDeviceIntegration(user);
        renderEvents();
        updateFirebaseHealthLabel();
        updateSystemStatus();
        updateArmedState();
        if (savedInstanceState != null) {
            bottomNavigation.setSelectedItemId(
                    savedInstanceState.getInt("selected_page", R.id.nav_home));
        }
    }

    private void registerNotificationPermissionLauncher() {
        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    updateNotificationHealthLabel();
                    if (granted) {
                        continueEnablingMonitoring();
                    } else {
                        showNotificationSettingsPrompt(
                                "Notification permission is required before monitoring can be armed.",
                                this::openAppNotificationSettings);
                    }
                });
    }

    private void initializeFirebaseDeviceIntegration(FirebaseUser user) {
        FirebaseDatabase database = FirebaseDatabase.getInstance(
                FirebaseDatabaseConfig.DATABASE_URL);
        userDatabase = database.getReference("users").child(user.getUid());
        deviceCurrentReference = userDatabase.child("device").child("current");
        deviceOnlineReference = userDatabase.child("device").child("online");

        firebaseConnectionListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                firebaseConnected = Boolean.TRUE.equals(snapshot.getValue(Boolean.class));
                updateFirebaseHealthLabel();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                tvFirebaseHealth.setText("Account sync unavailable");
                android.util.Log.e("SecurityAlarm", "Firebase connection status unavailable",
                        error.toException());
            }
        };
        deviceOnlineListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                Boolean online = snapshot.child("online").getValue(Boolean.class);
                Long lastSeen = snapshot.child("lastSeen").getValue(Long.class);
                esp32Online = Boolean.TRUE.equals(online);
                esp32LastSeen = lastSeen == null ? 0L : lastSeen;
                updateFirebaseHealthLabel();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                tvSensorHealth.setText("Device status unavailable");
                android.util.Log.e("SecurityAlarm", "ESP32 status read failed",
                        error.toException());
            }
        };
        deviceCurrentListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                String eventId = snapshot.child("eventId").getValue(String.class);
                String state = snapshot.child("state").getValue(String.class);
                String sensor = snapshot.child("sensor").getValue(String.class);
                Long analogLevel = snapshot.child("analogLevel").getValue(Long.class);
                Long timestamp = snapshot.child("timestamp").getValue(Long.class);
                boolean initialSnapshot = !hasReadDeviceSnapshot;
                boolean newEvent = !TextUtils.equals(lastDeviceEventId, eventId);
                hasReadDeviceSnapshot = true;
                lastDeviceEventId = eventId;
                if (timestamp != null) {
                    tvLastMessage.setText("Sensor update · " + new SimpleDateFormat(
                            "h:mm:ss a", Locale.getDefault()).format(new Date(timestamp))
                            + (analogLevel == null ? "" : " · LDR " + analogLevel.intValue()));
                }
                if (TextUtils.isEmpty(state) || TextUtils.isEmpty(sensor)) {
                    return;
                }
                if ("ALERT".equalsIgnoreCase(state)) {
                    if (initialSnapshot) {
                        if (isEsp32Online()) {
                            applyCurrentSensorState(sensor, true);
                        }
                    } else if (newEvent) {
                        setSensorAlert(sensor, eventId);
                    }
                } else if ("CLEAR".equalsIgnoreCase(state)) {
                    if (initialSnapshot) {
                        applyCurrentSensorState(sensor, false);
                    } else if (newEvent) {
                        clearSensorAlert(sensor);
                    }
                }
            }

            @Override
            public void onCancelled(DatabaseError error) {
                tvFirebaseHealth.setText("Sensor data unavailable");
                android.util.Log.e("SecurityAlarm", "ESP32 event read failed",
                        error.toException());
            }
        };
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(this::saveNotificationToken)
                .addOnFailureListener(error -> {
                    tvFirebaseHealth.setText("Could not register notifications");
                    android.util.Log.e("SecurityAlarm", "FCM token registration failed", error);
                });
        syncMonitoringArmedToFirebase();
    }

    private void attachFirebaseDeviceListeners() {
        FirebaseDatabase.getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                .getReference(".info/connected")
                .addValueEventListener(firebaseConnectionListener);
        deviceOnlineReference.addValueEventListener(deviceOnlineListener);
        deviceCurrentReference.addValueEventListener(deviceCurrentListener);
        mainHandler.removeCallbacks(firebaseHealthRefresh);
        mainHandler.post(firebaseHealthRefresh);
    }

    private void detachFirebaseDeviceListeners() {
        mainHandler.removeCallbacks(firebaseHealthRefresh);
        if (firebaseConnectionListener != null) {
            FirebaseDatabase.getInstance(FirebaseDatabaseConfig.DATABASE_URL)
                    .getReference(".info/connected")
                    .removeEventListener(firebaseConnectionListener);
        }
        if (deviceOnlineReference != null && deviceOnlineListener != null) {
            deviceOnlineReference.removeEventListener(deviceOnlineListener);
        }
        if (deviceCurrentReference != null && deviceCurrentListener != null) {
            deviceCurrentReference.removeEventListener(deviceCurrentListener);
        }
    }

    private void updateFirebaseHealthLabel() {
        boolean deviceOnline = isEsp32Online();
        if (deviceOnline != deviceWasOnline) {
            deviceWasOnline = deviceOnline;
            if (deviceOnline) {
                refreshCurrentSensorState();
            } else {
                activeSensors.clear();
                alarmEligible = false;
                updateSystemStatus();
            }
        }
        String accountStatus = firebaseConnected ? "Cloud connected" : "Cloud unavailable";
        String deviceStatus = deviceOnline ? "Device online" : "Waiting for device";
        tvFirebaseHealth.setText(accountStatus + " · " + deviceStatus);
        tvSensorHealth.setText(deviceOnline ? "Online · Wi-Fi" : "Waiting for Wi-Fi update");
        tvHeaderSubtitle.setText(deviceOnline
                ? "Your security system is connected"
                : "Waiting for your security system");
        tvDeviceLiveStatus.setText(deviceOnline ? "DEVICE LIVE" : "DEVICE OFFLINE");
        int beaconColor = ContextCompat.getColor(this,
                deviceOnline ? R.color.beacon_online : R.color.beacon_offline);
        viewDeviceBeacon.getBackground().setTint(beaconColor);
        if (deviceOnline) {
            if (statusPulseAnimator == null || !statusPulseAnimator.isRunning()) {
                statusPulseAnimator = ObjectAnimator.ofFloat(
                        viewDeviceBeacon, View.ALPHA, 0.35f, 1f);
                statusPulseAnimator.setDuration(950L);
                statusPulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
                statusPulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
                statusPulseAnimator.start();
            }
        } else if (statusPulseAnimator != null) {
            statusPulseAnimator.cancel();
            statusPulseAnimator = null;
            viewDeviceBeacon.setAlpha(1f);
        }
        updateArmedState();
    }

    private boolean isEsp32Online() {
        long heartbeatAge = System.currentTimeMillis() - esp32LastSeen;
        return firebaseConnected
                && esp32Online
                && esp32LastSeen >= 1_000_000_000_000L
                && heartbeatAge >= -30_000L
                && heartbeatAge < HEARTBEAT_FRESHNESS_MS;
    }

    private void refreshCurrentSensorState() {
        if (deviceCurrentReference == null || !isEsp32Online()) {
            return;
        }
        deviceCurrentReference.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                if (!isEsp32Online()) {
                    return;
                }
                lastDeviceEventId = snapshot.child("eventId").getValue(String.class);
                hasReadDeviceSnapshot = true;
                String sensor = snapshot.child("sensor").getValue(String.class);
                String state = snapshot.child("state").getValue(String.class);
                activeSensors.clear();
                boolean currentAlert = "ALERT".equalsIgnoreCase(state);
                if (currentAlert) {
                    String normalizedSensor = normalizeSensor(sensor);
                    if (normalizedSensor != null) {
                        activeSensors.add(normalizedSensor);
                    }
                }
                alarmEligible = currentAlert && !activeSensors.isEmpty();
                updateSystemStatus();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                android.util.Log.e("SecurityAlarm", "Could not refresh current sensor state",
                        error.toException());
            }
        });
    }

    private void applyCurrentSensorState(String sensor, boolean active) {
        String normalizedSensor = normalizeSensor(sensor);
        if (normalizedSensor == null) {
            return;
        }
        if (active) {
            activeSensors.add(normalizedSensor);
        } else {
            activeSensors.remove(normalizedSensor);
        }
        alarmEligible = active;
        updateSystemStatus();
    }

    private void saveNotificationToken(String token) {
        if (TextUtils.isEmpty(token) || userDatabase == null) {
            return;
        }
        String key = token.replaceAll("[.#$\\[\\]/]", "_");
        userDatabase.child("fcmTokens").child(key).setValue(token)
                .addOnFailureListener(error -> {
                    tvFirebaseHealth.setText("Could not register notifications");
                    android.util.Log.e("SecurityAlarm", "FCM token write failed", error);
                });
        preferences.edit().putString(FCM_TOKEN_KEY, token).apply();
    }

    private void syncMonitoringArmedToFirebase() {
        if (userDatabase == null) {
            return;
        }
        userDatabase.child("settings").child("monitoringArmed")
                .setValue(monitoringArmed)
                .addOnFailureListener(error -> {
                    android.util.Log.e("SecurityAlarm",
                            "Could not sync monitoring state to Firebase", error);
                    Toast.makeText(this,
                            "Monitoring settings could not sync. Check your connection.",
                            Toast.LENGTH_LONG).show();
                });
    }

    private void continueEnablingMonitoring() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        if (!androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            showNotificationSettingsPrompt(
                    "Turn on Allow notifications for Security Alarm to arm monitoring.",
                    this::openAppNotificationSettings);
            return;
        }
        if (!AlarmNotifications.notificationPolicyAccessGranted(this)) {
            showNotificationSettingsPrompt(
                    "Allow Security Alarm to bypass Do Not Disturb so critical alerts can reach you.",
                    this::openNotificationPolicySettings);
            return;
        }

        AlarmNotifications.initialize(this);
        String setupIssue = AlarmNotifications.notificationSetupIssue(this);
        if (setupIssue != null) {
            String channelId = setupIssue.startsWith("Enable the Background monitoring")
                    ? AlarmNotifications.MONITORING_CHANNEL_ID : AlarmNotifications.CHANNEL_ID;
            showNotificationSettingsPrompt(setupIssue,
                    () -> openNotificationSettings(channelId));
            return;
        }
        armMonitoring();
    }

    private void showNotificationSettingsPrompt(String message, Runnable openSettings) {
        new AlertDialog.Builder(this)
                .setTitle("Required alert settings")
                .setMessage(message + "\n\nMonitoring stays disarmed until the required settings are enabled.")
                .setNegativeButton("Later", null)
                .setPositiveButton("Open settings", (dialog, which) -> openSettings.run())
                .show();
    }

    private void openAppNotificationSettings() {
        Intent settingsIntent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        if (settingsIntent.resolveActivity(getPackageManager()) == null) {
            settingsIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.parse("package:" + getPackageName()));
        }
        startActivity(settingsIntent);
    }

    private void openNotificationPolicySettings() {
        Intent settingsIntent = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
        if (settingsIntent.resolveActivity(getPackageManager()) == null) {
            openAppNotificationSettings();
            return;
        }
        startActivity(settingsIntent);
    }

    private void openNotificationSettings(String channelId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent settingsIntent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channelId);
            if (settingsIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(settingsIntent);
                return;
            }
        }
        openAppNotificationSettings();
    }

    private void updateNotificationHealthLabel() {
        if (tvNotificationHealth == null) {
            return;
        }
        String issue = AlarmNotifications.notificationSetupIssue(this);
        boolean enabled = issue == null;
        tvNotificationHealth.setText(enabled ? "Required settings enabled" : "Action required");
        tvNotificationHealth.setContentDescription(enabled
                ? "Required alert notification settings are enabled."
                : "Required alert notification settings need attention. " + issue);
        tvNotificationHealth.setTextColor(ContextCompat.getColor(this,
                enabled ? R.color.safe_green : R.color.alert_red));
    }

    private void showSecurityNotification(String title, String message, String eventId) {
        if (!monitoringArmed) {
            return;
        }
        AlarmNotifications.show(this, title, message, eventId);
    }

    private void bindViews() {
        tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle);
        tvHeaderStatus = findViewById(R.id.tvHeaderStatus);
        alertBanner = findViewById(R.id.alertBanner);
        tvAlertBannerDetails = findViewById(R.id.tvAlertBannerDetails);
        tvEmptyEvents = findViewById(R.id.tvEmptyEvents);
        tvArmedStatus = findViewById(R.id.tvArmedStatus);
        tvSensorHealth = findViewById(R.id.tvSensorHealth);
        tvFirebaseHealth = findViewById(R.id.tvFirebaseHealth);
        tvLastMessage = findViewById(R.id.tvLastMessage);
        eventsContainer = findViewById(R.id.eventsContainer);
        btnArm = findViewById(R.id.btnArm);
        bottomNavigation = findViewById(R.id.bottomNavigation);
        switchDarkMode = findViewById(R.id.switchDarkMode);
        switchSound = findViewById(R.id.switchSound);
        switchVibration = findViewById(R.id.switchVibration);
        tvNotificationHealth = findViewById(R.id.tvNotificationHealth);
        tvDeviceLiveStatus = findViewById(R.id.tvDeviceLiveStatus);
        viewDeviceBeacon = findViewById(R.id.viewDeviceBeacon);

    }

    private void loadPreferences() {
        monitoringArmed = preferences.getBoolean("monitoring_armed", false);
        soundAlertsEnabled = preferences.getBoolean("sound_alerts", true);
        vibrationEnabled = preferences.getBoolean("vibration_enabled", true);

        String savedEvents = preferences.getString(EVENTS_KEY, "[]");
        try {
            org.json.JSONArray events = new org.json.JSONArray(savedEvents);
            for (int index = 0; index < events.length() && recentEvents.size() < 20; index++) {
                recentEvents.add(events.getString(index));
            }
        } catch (org.json.JSONException exception) {
            preferences.edit().remove(EVENTS_KEY).apply();
        }

        tvSensorHealth.setText("Waiting for device");
        tvFirebaseHealth.setText("Connecting…");
        switchDarkMode.setChecked(preferences.getBoolean(DARK_MODE_KEY, false));
        switchSound.setChecked(soundAlertsEnabled);
        switchVibration.setChecked(vibrationEnabled);
        updateNotificationHealthLabel();
    }

    private void setupListeners() {
        findViewById(R.id.btnArm).setOnClickListener(view -> toggleMonitoring());
        findViewById(R.id.btnClearEvents).setOnClickListener(view -> confirmClearEvents());
        findViewById(R.id.btnSettingsTestAlert).setOnClickListener(
                view -> showAlertOutputsTest());
        findViewById(R.id.btnSettingsClearEvents).setOnClickListener(view -> confirmClearEvents());
        findViewById(R.id.btnSignOut).setOnClickListener(view -> confirmSignOut());
        findViewById(R.id.btnViewAlertEvent).setOnClickListener(
                view -> bottomNavigation.setSelectedItemId(R.id.nav_events));
        findViewById(R.id.btnOpenRoadmap).setOnClickListener(
                view -> bottomNavigation.setSelectedItemId(R.id.nav_roadmap));
        tvNotificationHealth.setOnClickListener(view -> {
            String issue = AlarmNotifications.notificationSetupIssue(this);
            if (issue == null) {
                openNotificationSettings(AlarmNotifications.CHANNEL_ID);
            } else {
                continueEnablingMonitoring();
            }
        });
        bottomNavigation.setOnItemSelectedListener(item -> {
            selectPage(item.getItemId());
            return true;
        });
        switchDarkMode.setOnCheckedChangeListener((button, checked) -> {
            preferences.edit().putBoolean(DARK_MODE_KEY, checked).apply();
            AppCompatDelegate.setDefaultNightMode(checked
                    ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        });
        switchSound.setOnCheckedChangeListener((button, checked) -> {
            soundAlertsEnabled = checked;
            preferences.edit().putBoolean("sound_alerts", checked).apply();
            updateSystemStatus();
        });
        switchVibration.setOnCheckedChangeListener((button, checked) -> {
            vibrationEnabled = checked;
            preferences.edit().putBoolean("vibration_enabled", checked).apply();
            updateSystemStatus();
        });
    }

    private void selectPage(int pageId) {
        int targetPageId = pageId == R.id.nav_home ? R.id.pageHome
                : pageId == R.id.nav_roadmap ? R.id.pageRoadmap
                : pageId == R.id.nav_events ? R.id.pageEvents : R.id.pageSettings;
        View[] pages = {
                findViewById(R.id.pageHome),
                findViewById(R.id.pageRoadmap),
                findViewById(R.id.pageEvents),
                findViewById(R.id.pageSettings)
        };
        View target = findViewById(targetPageId);
        if (target.getVisibility() == View.VISIBLE) {
            return;
        }
        for (View page : pages) {
            if (page != target) {
                page.animate().cancel();
                page.setVisibility(View.GONE);
            }
        }
        target.setAlpha(0f);
        target.setTranslationY(dp(8));
        target.setVisibility(View.VISIBLE);
        target.animate().alpha(1f).translationY(0f).setDuration(260L).start();
    }

    private void confirmSignOut() {
        new AlertDialog.Builder(this)
                .setTitle("Sign out?")
                .setMessage("You will need to sign in again to access Security Alarm.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign out", (dialog, which) -> {
                    monitoringArmed = false;
                    preferences.edit().putBoolean("monitoring_armed", false).apply();
                    AlarmMonitoringService.stop(this);
                    FirebaseAuth.getInstance().signOut();
                    startActivity(new Intent(this, AuthActivity.class));
                    finish();
                })
                .show();
    }

    private void showAlertOutputsTest() {
        new AlertDialog.Builder(this)
                .setTitle("Test alert outputs")
                .setMessage("This plays the repeating double-beep alarm pattern and a short vibration using your current alert settings. It does not send a notification or mark the system as breached.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Test", (dialog, which) -> {
                    AlarmOutputController.playTest(this, mainHandler,
                            soundAlertsEnabled, vibrationEnabled);
                })
                .show();
    }

    private void toggleMonitoring() {
        if (monitoringArmed) {
            monitoringArmed = false;
            preferences.edit().putBoolean("monitoring_armed", false).apply();
            syncMonitoringArmedToFirebase();
            stopAlarmOutputs();
            AlarmMonitoringService.stop(this);
            updateArmedState();
            addEvent("Monitoring disarmed");
            return;
        }
        String message = esp32Online
                ? "Phone alerts will be enabled for new sensor events received through your account."
                : "Your ESP32 is not currently reporting online. This enables mobile alerts but does not arm or configure the physical alarm.";
        new AlertDialog.Builder(this)
                .setTitle("Enable security alerts?")
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> continueEnablingMonitoring())
                .show();
    }

    private void armMonitoring() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            Toast.makeText(this, "Sign in again to enable monitoring.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        preferences.edit().putBoolean("monitoring_armed", true).apply();
        monitoringArmed = true;
        try {
            AlarmMonitoringService.start(this, user.getUid());
        } catch (IllegalStateException | SecurityException exception) {
            android.util.Log.e("SecurityAlarm", "Could not start background monitoring.",
                    exception);
            monitoringArmed = false;
            preferences.edit().putBoolean("monitoring_armed", false).apply();
            updateArmedState();
            Toast.makeText(this,
                    "Background monitoring could not start. Check notification and app permissions.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        syncMonitoringArmedToFirebase();
        updateSystemStatus();
        updateArmedState();
        addEvent("Security alerts enabled");
    }

    private void updateArmedState() {
        if (monitoringArmed) {
            boolean serviceActive = preferences.getBoolean("monitoring_service_active", false);
            boolean serviceError = preferences.getBoolean("monitoring_service_error", false);
            tvArmedStatus.setText(serviceError
                    ? "Background protection unavailable · check permissions"
                    : serviceActive
                    ? (esp32Online
                    ? "Background protection active · sensor online"
                    : "Background protection active · waiting for sensor")
                    : "Starting background protection…");
            tvArmedStatus.setTextColor(ContextCompat.getColor(this,
                    serviceError ? R.color.alert_red : R.color.hero_text));
            btnArm.setText("Disarm monitoring");
            btnArm.setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(
                            ContextCompat.getColor(this, R.color.safe_green)));
            btnArm.setTextColor(ContextCompat.getColor(this, R.color.button_label));
        } else {
            tvArmedStatus.setText("Disarmed · sensor activity is still recorded");
            tvArmedStatus.setTextColor(ContextCompat.getColor(this, R.color.hero_text));
            btnArm.setText("Arm monitoring");
            btnArm.setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(
                            ContextCompat.getColor(this, R.color.accent_blue)));
            btnArm.setTextColor(ContextCompat.getColor(this, R.color.button_label));
        }
    }

    private void confirmClearEvents() {
        if (recentEvents.isEmpty()) {
            Toast.makeText(this, "There are no events to clear.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Clear event history?")
                .setMessage("This removes the saved recent events from this phone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear", (dialog, which) -> {
                    recentEvents.clear();
                    preferences.edit().remove(EVENTS_KEY).apply();
                    renderEvents();
                })
                .show();
    }

    private void setSensorAlert(String sensor, String eventId) {
        if (!isEsp32Online()) {
            return;
        }
        String normalizedSensor = normalizeSensor(sensor);
        if (normalizedSensor == null) {
            return;
        }
        boolean newlyAlerting = activeSensors.add(normalizedSensor);
        alarmEligible = true;
        updateSystemStatus();
        if (newlyAlerting) {
            addEvent("Sensor alert · " + normalizedSensor);
            showSecurityNotification("Perimeter alarm",
                    "A sensor reported an alert (" + normalizedSensor + ").",
                    eventId);
        }
    }

    private void clearSensorAlert(String sensor) {
        String normalizedSensor = normalizeSensor(sensor);
        if (normalizedSensor == null) {
            return;
        }
        if (activeSensors.remove(normalizedSensor)) {
            addEvent("Sensor cleared · " + normalizedSensor);
        }
        if (activeSensors.isEmpty()) {
            alarmEligible = false;
        }
        updateSystemStatus();
    }

    private void updateSystemStatus() {
        boolean alert = !activeSensors.isEmpty();
        syncAlarmOutputs(alert && monitoringArmed && alarmEligible && isEsp32Online());
        tvHeaderStatus.setText(alert ? "Alert" : "All clear");
        tvHeaderStatus.setTextColor(ContextCompat.getColor(this,
                alert ? R.color.alert_red : R.color.safe_green));
        tvHeaderStatus.setBackgroundResource(alert
                ? R.drawable.bg_pill_alert
                : R.drawable.bg_pill_safe);
        alertBanner.setVisibility(alert ? View.VISIBLE : View.GONE);
        if (alert) {
            tvAlertBannerDetails.setText("Active sensor"
                    + (activeSensors.size() == 1 ? ": " : "s: ")
                    + TextUtils.join(", ", activeSensors));
        }
        if (hasRenderedAlarmStatus && alert != lastRenderedAlarmStatus && alert) {
            tvHeaderStatus.setScaleX(0.92f);
            tvHeaderStatus.setScaleY(0.92f);
            tvHeaderStatus.animate().scaleX(1f).scaleY(1f).setDuration(220L).start();
            alertBanner.setAlpha(0f);
            alertBanner.setTranslationY(dp(8));
            alertBanner.animate().alpha(1f).translationY(0f).setDuration(220L).start();
            tvHeaderStatus.announceForAccessibility("Security alert active");
        }
        hasRenderedAlarmStatus = true;
        lastRenderedAlarmStatus = alert;
    }

    private void addEvent(String message) {
        String timestamp = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date());
        recentEvents.add(0, timestamp + " · " + message);
        while (recentEvents.size() > 20) {
            recentEvents.remove(recentEvents.size() - 1);
        }
        org.json.JSONArray events = new org.json.JSONArray();
        for (String event : recentEvents) {
            events.put(event);
        }
        preferences.edit().putString(EVENTS_KEY, events.toString()).apply();
        renderEvents();
    }

    private void renderEvents() {
        eventsContainer.removeViews(1, Math.max(0, eventsContainer.getChildCount() - 1));
        tvEmptyEvents.setVisibility(recentEvents.isEmpty() ? View.VISIBLE : View.GONE);
        for (String event : recentEvents) {
            TextView item = new TextView(this);
            item.setText(event);
            item.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            item.setTextSize(14);
            item.setPadding(dp(14), dp(12), dp(14), dp(12));
            item.setBackgroundResource(R.drawable.bg_event_item);
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            itemParams.bottomMargin = dp(8);
            eventsContainer.addView(item, itemParams);
        }
    }

    private void syncAlarmOutputs(boolean shouldAlarm) {
        if (!shouldAlarm) {
            stopAlarmOutputs();
            return;
        }
        if (!soundAlertsEnabled && !vibrationEnabled) {
            stopAlarmOutputs();
            return;
        }
        alarmActive = true;
        alarmOutputs.start(this, soundAlertsEnabled, vibrationEnabled);
        mainHandler.removeCallbacks(alarmOfflineWatchdog);
        mainHandler.postDelayed(alarmOfflineWatchdog, 1_000L);
    }

    private void stopAlarmOutputs() {
        alarmActive = false;
        mainHandler.removeCallbacks(alarmOfflineWatchdog);
        alarmOutputs.stop();
    }

    private String normalizeSensor(String sensor) {
        if (sensor == null) {
            return null;
        }
        String normalized = sensor.trim().toUpperCase(Locale.ROOT);
        for (String supportedSensor : HARDWARE_SENSOR_NAMES) {
            if (supportedSensor.equals(normalized)) {
                return normalized;
            }
        }
        return null;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onStart() {
        super.onStart();
        preferences.registerOnSharedPreferenceChangeListener(monitoringServiceListener);
        preferences.edit().putBoolean(APP_FOREGROUND_KEY, true).apply();
        if (monitoringArmed) {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null && user.isEmailVerified()) {
                try {
                    AlarmMonitoringService.start(this, user.getUid());
                } catch (IllegalStateException | SecurityException exception) {
                    android.util.Log.e("SecurityAlarm",
                            "Could not resume background monitoring.", exception);
                    Toast.makeText(this, "Background monitoring could not resume.",
                            Toast.LENGTH_LONG).show();
                }
            }
        }
        updateNotificationHealthLabel();
        attachFirebaseDeviceListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (AlarmNotifications.notificationPolicyAccessGranted(this)) {
            AlarmNotifications.initialize(this);
        }
        updateNotificationHealthLabel();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("selected_page", bottomNavigation.getSelectedItemId());
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onStop() {
        if (statusPulseAnimator != null) {
            statusPulseAnimator.cancel();
            viewDeviceBeacon.setAlpha(1f);
        }
        preferences.edit().putBoolean(APP_FOREGROUND_KEY, false).apply();
        preferences.unregisterOnSharedPreferenceChangeListener(monitoringServiceListener);
        detachFirebaseDeviceListeners();
        stopAlarmOutputs();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        detachFirebaseDeviceListeners();
        if (statusPulseAnimator != null) {
            statusPulseAnimator.cancel();
        }
        stopAlarmOutputs();
        super.onDestroy();
    }
}
