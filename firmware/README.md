# ESP32 DevKit setup

The `esp32_laser_alarm` sketch preserves the GPIO assignment, laser output,
beam-break polarity, restore delay, and local LED/buzzer latching behavior.
Firebase authentication is temporarily disabled in the sketch to stop
repeated credential attempts. Bluetooth Serial remains available for nearby
app status.

## Configure and flash

1. Install the ESP32 Arduino board support package and Mobizt's **Firebase
   Arduino Client Library for ESP8266 and ESP32**; the sketch still includes
   this library even while Firebase runtime use is disabled.
2. Keep `FIREBASE_ENABLED` set to `false` in the sketch. In this mode the ESP32
   does not start Wi-Fi or call Firebase authentication, so it cannot make
   further sign-in attempts. The local alarm and Bluetooth reporting continue
   to work; Firebase status and remote updates from the ESP32 will be
   unavailable.
3. If Firebase is re-enabled later, first rotate the credentials that were
   exposed, resolve the authentication issue, replace the sketch placeholders,
   and then set `FIREBASE_ENABLED` to `true`. Do not publish real credentials.
4. In the Arduino IDE, select **Tools → Partition Scheme → Huge APP (3MB No
   OTA/1MB SPIFFS)**. The Firebase-enabled firmware exceeds the default app
   partition size; this option uses more flash for the app and disables OTA
   updates. Then upload the sketch to an ESP32 DevKit and open Serial Monitor
   at 115200 baud.
   Pair with `SecurityAlarm-ESP32` if Bluetooth fallback is desired, then select
   the paired board in the app.

When Firebase is enabled, the sketch reports current state at
`/users/{uid}/device/current`, appends transitions under
`/users/{uid}/device/events`, and refreshes the online heartbeat under
`/users/{uid}/device/online`. It sends `ALERT:LASER` and `CLEAR:LASER` over
Bluetooth using the same newline protocol the app already understands.

## Push notifications

Deploy the included Firebase Cloud Function after installing its dependencies:

```powershell
cd functions
npm install
cd ..
firebase deploy --only database,functions
```

The app registers its FCM token under the signed-in user's `fcmTokens` node.
The function sends a high-priority notification only when that user's
`settings/monitoringArmed` value is true. Android notification permission must
also be allowed. The app displays sensor status in real time while open; FCM
delivers alarm notifications while it is backgrounded or closed.

The Firebase Functions deployment requires a Firebase project with Cloud
Functions enabled (typically the Blaze plan). A `CLEAR` event is recorded but
does not generate a push alert.
