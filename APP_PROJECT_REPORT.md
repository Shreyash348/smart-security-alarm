# Smart Security Alarm Using ESP32, Android, and Firebase

## Project report

### Abstract

This project combines an ESP32-based laser perimeter sensor with an Android
security application. The ESP32 reads a light-dependent resistor (LDR) module
to detect interruption of a laser beam and can immediately activate a local
LED and buzzer. The Android application provides verified user accounts,
device-status and event screens, configurable phone sound and vibration,
notifications, and an armed-only background monitoring service. Firebase
Realtime Database is the intended live communication layer between the ESP32
and the Android app; Firebase Cloud Messaging (FCM) and a Cloud Function
provide a push-notification path.

**Important current status:** Firebase communication is deliberately disabled
in the checked-in ESP32 sketch (`FIREBASE_ENABLED` is `false`). The ESP32 local
sensor and alarm continue to work, but the current sketch does not publish
events or heartbeat data to Firebase. Consequently, remote Android alerts
cannot be confirmed end to end until Firebase is safely re-enabled and tested.
The Android application still contains its Firebase account, database-listener,
and notification integrations.

### 1. Introduction

Homes and small properties need an affordable way to detect entry and notify
the owner. A laser-and-LDR arrangement can form a simple perimeter tripwire:
when an object blocks the beam, the LDR module changes its digital output.
The ESP32 reads that output and activates local alarm hardware. A companion
Android app is designed to show device status and deliver phone alerts through
Firebase without depending on a Bluetooth connection.

The project separates immediate local detection from internet-dependent
features. The ESP32 handles the sensor and physical outputs locally. Wi-Fi,
Firebase, Android services, and push notifications extend the system with
remote monitoring when those services are configured and reachable.

### 2. Problem statement

A standalone alarm can sound locally but cannot notify an owner who is away.
A phone-only monitor may stop listening when the app is closed, and stale
cloud sensor data can cause misleading alerts. The project addresses these
problems by combining local ESP32 detection with a Firebase-backed Android
client, heartbeat-based device freshness checks, background monitoring, and
FCM push delivery.

### 3. Objectives

- Detect interruption of a laser beam using an LDR module and ESP32.
- Activate the local LED and buzzer without waiting for Wi-Fi or Firebase.
- Provide account-based access through Firebase Authentication.
- Display device connectivity, sensor status, and recent alarm events in an
  Android application.
- Support phone sound, patterned vibration, and Android notifications.
- Keep monitoring active in a visible foreground service while armed.
- Reject stale or offline device data instead of treating it as a live alarm.
- Keep credentials out of the report and use placeholders in shareable firmware.

### 4. Scope and current feature status

| Component | Current implementation |
|---|---|
| ESP32 laser/LDR detection | Implemented in the firmware sketch. |
| Local LED and hardware buzzer | Implemented; buzzer output is enabled in the sketch. |
| ESP32 Bluetooth Serial | Still started by the firmware for nearby status messages. The current Android app does not use Bluetooth. |
| ESP32 Wi-Fi/Firebase publishing | Present in the sketch but runtime-disabled with `FIREBASE_ENABLED false`. |
| Android email/password sign-up | Implemented with an email verification link. |
| Google sign-in | Implemented through Android Credential Manager and Firebase Authentication. |
| Android Realtime Database listeners | Implemented for live connection, device heartbeat, and current sensor state. |
| Android background monitoring | Implemented as an armed-only foreground service with an ongoing notification. |
| Android alert sound and vibration | Implemented using repeating system beep tones and a repeating vibration pattern. |
| FCM push notifications | Android receiver and Firebase Cloud Function are present; deployment and live delivery have not been verified. |
| Camera/object recognition | Object-detection code/model support exists in the project, but camera monitoring is not enabled as part of the current alarm workflow. |

### 5. System architecture

```text
Laser beam
   |
   v
LDR module (digital D0 and analog A0)
   |
   v
ESP32 DevKit
   |-- Local path: GPIO33 LED and GPIO25 buzzer driver
   |
   `-- Intended remote path (currently disabled in firmware):
       Wi-Fi -> Firebase Realtime Database
                      |-- Android app listeners / foreground service
                      `-- Cloud Function -> Firebase Cloud Messaging -> phone
```

The ESP32 is responsible for local sensing and physical alarm output. The
Android app reads the user's device nodes from Realtime Database and checks
that Firebase is connected and the device heartbeat is fresh before treating
an alert as current. When armed, the app foreground service owns background
listeners and phone alarm output. The Cloud Function is a separate push path
for newly written `ALERT` events.

### 6. Hardware design

#### 6.1 Main hardware

- ESP32 DevKit development board.
- Laser module aimed at the LDR module.
- LDR sensor module with analog output (`A0`) and comparator digital output
  (`D0`).
- Red LED with current-limiting resistor.
- Buzzer switched through a 2N2222A transistor and base resistor.
- Shared ground between the ESP32 and connected modules.
- Suitable power source for the laser and buzzer.

#### 6.2 Firmware pin map

| ESP32 GPIO | Connection | Purpose |
|---|---|---|
| GPIO33 | LED anode through 220 Ω resistor | Visual alarm indicator |
| GPIO25 | 2N2222A base through 1 kΩ resistor | Switches the buzzer |
| GPIO34 | LDR module A0 | Analog light-level reading |
| GPIO27 | LDR module D0 | Beam-break state input |
| GPIO26 | Laser module signal | Laser control; set HIGH during setup |
| 3V3 | LDR module VCC | Sensor supply |
| VIN / 5 V | Laser supply and buzzer positive | Hardware supply, as supported by the modules |
| GND | Common ground | Shared electrical reference |

The firmware uses GPIO27 for the actual beam-break decision. GPIO34 is read
for diagnostics and is included in reported events when Firebase is enabled.
The sketch sets `BEAM_BROKEN_WHEN_HIGH` to `true`; verify the sensor module's
digital output polarity if adapting the hardware.

### 7. Software and development technologies

#### Android application

- Language: Java.
- Android Gradle Plugin: 9.5.1.
- Compile SDK: 37; target SDK: 34; minimum SDK: 24.
- Java source/target compatibility: Java 11.
- Firebase Authentication, Realtime Database, Cloud Firestore, and Firebase
  Messaging SDKs.
- AndroidX AppCompat, Activity/Credential Manager, and Material Components.
- ONNX Runtime Android dependency for the project's object-detection code.

#### ESP32 firmware

- Arduino-style C++ sketch for an ESP32 DevKit.
- Arduino ESP32 core and GPIO/ADC APIs.
- Bluetooth Serial is still included in the firmware.
- Firebase Arduino client and Wi-Fi setup remain in the sketch for a later
  re-enabled build; the firmware flag currently prevents their runtime use.

#### Firebase backend

- Firebase Authentication for user identity and email verification.
- Firebase Realtime Database for device state, heartbeat, event history,
  FCM tokens, and monitoring state.
- Cloud Firestore for user profile documents.
- Cloud Functions for Firebase, Node.js 20, and Firebase Admin SDK for
  server-side push notifications.
- Firebase Cloud Messaging for phone push delivery.

### 8. ESP32 detection and local alarm workflow

1. On startup, the ESP32 initializes Serial, configures the GPIO pins, turns
   the laser output on, creates a boot identifier, and starts Bluetooth
   Serial.
2. The sketch samples the LDR module every 10 ms.
3. It reads both the analog level and digital comparator output.
4. The digital output is interpreted according to
   `BEAM_BROKEN_WHEN_HIGH`.
5. A broken beam activates GPIO33 and, when `BUZZER_ENABLED` is true, GPIO25.
6. When the beam is restored, the current sketch clears the local alarm state
   immediately.
7. State transitions are logged over Serial and sent as `ALERT:LASER` or
   `CLEAR:LASER` over Bluetooth Serial.
8. Firebase queueing and Wi-Fi publishing are conditional on
   `FIREBASE_ENABLED`; that value is currently `false`.

Local sensing and outputs therefore do not require a Firebase login. Network
failures should not prevent the physical alarm from operating in this
firmware version.

### 9. Android application workflow

#### 9.1 Accounts

The app supports email/password registration and login, Google sign-in, and
password reset. Email/password registration sends a verification **link**;
the account must be verified before sign-in is accepted. The current code
does not implement a one-time email verification code.

After sign-in, a profile containing the user's email, verification status,
optional name, and update timestamp is written to both:

- Cloud Firestore: `/users/{uid}`
- Realtime Database: `/users/{uid}`

#### 9.2 Live status and alarm gating

While the dashboard is visible, the app listens to Firebase connection state,
device heartbeat, and `/device/current`. An ESP32 heartbeat is considered
fresh for approximately 45 seconds. Cached alert state is not sufficient by
itself to start phone alarm output: current Firebase connectivity and a fresh,
online device heartbeat are also required.

#### 9.3 Background operation

When monitoring is armed, `AlarmMonitoringService` is started as an Android
foreground service and displays an ongoing “Background monitoring”
notification. The service listens to the user's database nodes, checks
heartbeat freshness, and owns the repeating beep and patterned vibration
while the app is backgrounded. Disarming or signing out stops the service and
alarm output. A boot receiver attempts to restart monitoring after device
reboot if the user remains authenticated and monitoring was armed.

Background monitoring is best-effort Android behavior, not an absolute
guarantee. Force-stop, device power management, missing notification
permission, loss of internet, or manufacturer-specific battery restrictions
can interrupt operation.

#### 9.4 Notifications and phone alert output

The app has separate Android notification channels for urgent security alerts
and the ongoing background-monitoring status. Before arming, it checks
notification permission, notification/channel configuration, and Do Not
Disturb access. When a setting is missing, Android Settings must be used to
enable it; Android does not allow an app to silently force system-level
settings.

The phone alarm uses the Android system beep tone on the alarm audio stream,
repeated until the event clears or monitoring stops. Vibration can be toggled
separately. These phone outputs are distinct from the ESP32's physical
buzzer.

### 10. Firebase data design

The following is the intended Realtime Database structure for a signed-in
user. Device nodes are populated by the ESP32 only when its Firebase
integration is enabled and correctly authenticated.

```text
/users/{uid}
  email: "user@example.com"
  emailVerified: true
  name: "Optional display name"
  updatedAt: <Firebase timestamp>

  /device
    /current
      eventId: "boot-id-millis"
      state: "ALERT" | "CLEAR"
      sensor: "LASER"
      analogLevel: 0
      timestamp: <epoch milliseconds>
      device: "ESP32-DEVKIT"

    /events/{pushId}
      eventId: "boot-id-millis"
      state: "ALERT" | "CLEAR"
      sensor: "LASER"
      analogLevel: 0
      timestamp: <epoch milliseconds>
      device: "ESP32-DEVKIT"

    /online
      online: true
      lastSeen: <epoch milliseconds>

  /settings
    monitoringArmed: true | false

  /fcmTokens/{tokenKey}
    "FCM registration token"
```

`/device/current` is the latest state for efficient dashboard monitoring.
`/device/events` is append-only event history used by the Cloud Function.
The ESP32 is intended to refresh `/device/online` every 30 seconds; the app
uses the 45-second freshness limit to detect a missed or stale heartbeat.
The app also saves its recent dashboard event list locally in Android
preferences.

Cloud Firestore stores the user profile document at
`users/{uid}`. It is not the live ESP32 alarm transport in the current design;
Realtime Database is used for device status and event monitoring.

### 11. Firebase security and privacy

The checked-in Realtime Database rules and Firestore rules restrict each
verified authenticated user to the record whose UID matches their own Firebase
UID. Firestore profile deletion is disallowed by the current rules. The Cloud
Function uses Firebase Admin privileges to read armed state and tokens and
deliver notifications.

Credentials, passwords, Wi-Fi secrets, registration tokens, and project
configuration values are intentionally omitted from this report. Use
placeholders in documents shared outside the development environment. The
ESP32 sketch now contains placeholders for Wi-Fi and Firebase credentials.
Before re-enabling firmware authentication, rotate any credentials that were
previously exposed, use a dedicated Firebase user with only necessary access,
and confirm database rules and account settings.

### 12. Cloud notification workflow

1. The ESP32 writes a new event under
   `/users/{uid}/device/events/{eventId}`.
2. The `notifyEsp32Alarm` Cloud Function is triggered in the
   `asia-southeast1` region.
3. The function ignores non-`ALERT` events.
4. It reads `settings/monitoringArmed` and the registered `fcmTokens`.
5. If monitoring is armed and tokens exist, it sends a high-priority FCM
   notification to the user's devices.
6. Invalid or expired tokens are removed from the user's token map.
7. The Android messaging service displays received alarm notifications.

The function source exists in `functions/index.js`, but this report does not
assert that it has been deployed to the Firebase project.

### 13. Testing and verification

The Android project has Gradle tasks for debug assembly, JVM unit tests, and
Android lint. The most recent recorded app checks completed successfully:

- `:app:assembleDebug`
- `:app:testDebugUnitTest`
- `:app:lintDebug`

These are software build/static checks; they do not prove physical sensor
operation, Android notification delivery on a specific phone, Firebase
permissions in the deployed project, Cloud Function deployment, or a full
ESP32-to-phone end-to-end alarm. The firmware should be compiled and tested
on the target ESP32, and Firebase/FCM delivery should be verified on a real
device after remote publishing is re-enabled.

### 14. Current limitations and integration actions

1. **ESP32 remote publishing is off.** `FIREBASE_ENABLED` is false to prevent
   repeated failed Firebase credential attempts. Until safely re-enabled,
   the ESP32 does not write current state, event history, or heartbeat data.
2. **The Android app no longer uses Bluetooth.** The firmware still starts
   Bluetooth Serial, but this is not the app-to-cloud route and is not
   consumed by the current Android app.
3. **FCM channel IDs need alignment before deployment.** Android currently
   uses `security_alerts_v4`; the Cloud Function's Android notification
   payload still specifies `security_alerts_v3`. Update the function to the
   app's current channel ID and deploy it before relying on FCM channel
   behavior.
4. **No live Firebase deployment status is known.** Confirm RTDB rules,
   authentication providers, Cloud Function deployment, billing/plan
   requirements, and Android notification settings in the Firebase and
   device consoles.
5. **No guarantee after force-stop or network loss.** Background execution,
   Firebase connectivity, and FCM delivery depend on Android, network, and
   Google services.
6. **Camera monitoring is not active in the current alarm path.** Existing
   model/detector code is groundwork for a possible future feature; it is not
   currently a configured remote camera-security subsystem.
7. **The firmware README is partly outdated.** It describes a Bluetooth app
   fallback and Firebase-enabled setup that do not match the current
   Android app's removal of Bluetooth and the current `FIREBASE_ENABLED`
   setting. The actual source code and this status section describe current
   behavior.

### 15. Future enhancements

- Re-enable ESP32 Firebase publishing with rotated credentials and a
  non-interactive worker that cannot block local sensor handling.
- Add reconnection/backoff and event queue persistence for temporary
  Wi-Fi/database outages.
- Add multiple directional sensors and identify their location in event data.
- Add camera capture and user-authorized photo evidence with privacy controls.
- Add event acknowledgement, alert history synchronization, and escalation
  rules.
- Add automated hardware-in-the-loop tests for sensor polarity, debounce,
  alarm clear behavior, and connectivity loss.
- Keep Firebase channel IDs, app channels, and Cloud Function payloads
  synchronized through shared configuration and deployment tests.

### 16. Conclusion

The project provides a local ESP32 laser/LDR alarm and a companion Android
application designed to extend monitoring through Firebase. Local hardware
alarm operation is separated from remote services so network failure does not
have to prevent local detection. The Android side includes verified
authentication, database monitoring, foreground background operation,
notifications, beep output, and vibration. However, the checked-in ESP32
firmware currently has Firebase disabled, and the Cloud Function's
notification channel identifier differs from the app's current channel. Those
integration items must be resolved and tested before describing remote
ESP32-to-phone alerts as operational.

### Appendix A: principal project files

| File | Purpose |
|---|---|
| `app/src/main/java/com/example/securityalarm/AuthActivity.java` | Firebase email/password and Google authentication, email verification, and profile creation |
| `app/src/main/java/com/example/securityalarm/MainActivity.java` | Dashboard, live status, settings, event handling, and monitoring controls |
| `app/src/main/java/com/example/securityalarm/AlarmMonitoringService.java` | Armed-only foreground Firebase monitoring and background alarm output |
| `app/src/main/java/com/example/securityalarm/AlarmOutputController.java` | Repeating phone beep and vibration patterns |
| `app/src/main/java/com/example/securityalarm/AlarmNotifications.java` | Notification channels, permission checks, and alert notifications |
| `app/src/main/java/com/example/securityalarm/SecurityAlarmMessagingService.java` | FCM token registration and incoming alarm notification handling |
| `app/src/main/java/com/example/securityalarm/AlarmBootReceiver.java` | Attempts to restore armed monitoring after reboot |
| `firmware/esp32_laser_alarm/esp32_laser_alarm.ino` | ESP32 sensor, GPIO, local alarm, Bluetooth Serial, and gated Firebase code |
| `database.rules.json` | Realtime Database per-user access rules |
| `firestore.rules` | Firestore per-user profile access rules |
| `functions/index.js` | Cloud Function that sends FCM for armed `ALERT` events |

### Appendix B: glossary

- **ADC:** Analog-to-digital converter, used to read the LDR analog level.
- **FCM:** Firebase Cloud Messaging, used to deliver push notifications.
- **Foreground service:** Android service with a visible ongoing notification,
  used here while monitoring is armed.
- **Heartbeat:** Timestamp periodically written by a device to indicate that it
  is online.
- **LDR:** Light-dependent resistor; its resistance changes with incident
  light.
- **RTDB:** Firebase Realtime Database.
- **UID:** Firebase Authentication user identifier used to partition data
  between accounts.
