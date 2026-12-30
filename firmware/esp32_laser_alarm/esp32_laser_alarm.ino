/*
  ESP32 DevKit laser/LDR security alarm — FINAL MERGED VERSION
  ---------------------------------------------------------------
  Firebase authentication is temporarily disabled to stop repeated sign-in
  attempts while the account issue is resolved. Local alarm and Bluetooth
  reporting remain enabled.

  Pin map (confirmed working on real hardware):
    GPIO33 -> 220R -> Red LED anode   (LED cathode -> GND)
    GPIO25 -> 1k   -> 2N2222A Base    (10k pulldown Base->Emitter, Emitter->GND)
                       2N2222A Collector -> Buzzer(-)   Buzzer(+) -> VIN (5V)
    GPIO34 <- LDR module A0 (analog)
    GPIO27 <- LDR module D0 (digital, onboard comparator threshold)
    GPIO26 -> Laser module S (signal, held HIGH continuously = always-on beam)
    3V3    -> LDR module VCC
    5V/VIN -> Laser module VCC, Buzzer(+)
    GND    -> shared common ground for everything above

*/

#include <Arduino.h>
#include <WiFi.h>
#include <BluetoothSerial.h>
#include <Firebase_ESP_Client.h>
#include <addons/TokenHelper.h>
#include <time.h>

#define LED_PIN          33
#define BUZZER_PIN       25
#define LDR_ANALOG_PIN   34
#define LDR_DIGITAL_PIN  27
#define LASER_PIN        26

// Firebase is disabled until the exposed credentials have been rotated and
// the account sign-in issue is resolved.
#define FIREBASE_ENABLED false
#define WIFI_SSID        "YOUR_WIFI_SSID"
#define WIFI_PASSWORD    "YOUR_WIFI_PASSWORD"
#define API_KEY          "YOUR_FIREBASE_WEB_API_KEY"
#define USER_EMAIL       "YOUR_VERIFIED_FIREBASE_EMAIL"
#define USER_PASSWORD    "YOUR_FIREBASE_PASSWORD"
#define DATABASE_URL     "https://security-alarm-8067b-default-rtdb.asia-southeast1.firebasedatabase.app"

const bool BEAM_BROKEN_WHEN_HIGH = true;
const unsigned long SENSOR_SAMPLE_MS = 10;
const unsigned long HEARTBEAT_MS = 30000;
const char *SENSOR_NAME = "LASER";

// Set false to mute the physical buzzer without changing the LED or laser.
const bool BUZZER_ENABLED = true;

FirebaseData firebaseData;
FirebaseAuth firebaseAuth;
FirebaseConfig firebaseConfig;
BluetoothSerial bluetoothSerial;

struct AlarmEvent {
bool active;
int analogLevel;
};

QueueHandle_t firebaseEventQueue;
bool alarmActive = false;
unsigned long lastSensorSample = 0;
String bootId;

long long currentTimestampMs() {
time_t now = time(nullptr);
if (now < 1700000000) {
return static_cast<long long>(millis());
}
return static_cast<long long>(now) * 1000LL;
}

String devicePath() {
String path = "/users/";
path += firebaseAuth.token.uid.c_str();
path += "/device";
return path;
}

void queueStateChange(bool active, int analogLevel) {
if (FIREBASE_ENABLED && firebaseEventQueue != nullptr) {
AlarmEvent event = {active, analogLevel};
if (xQueueSend(firebaseEventQueue, &event, 0) != pdTRUE) {
Serial.println("Firebase event queue full; sensor state will be retried on next change.");
}
}
bluetoothSerial.printf("%s:%s\n", active ? "ALERT" : "CLEAR", SENSOR_NAME);
}

bool writeJson(const String &path, FirebaseJson &json) {
if (Firebase.RTDB.setJSON(&firebaseData, path.c_str(), &json)) {
return true;
}
Serial.printf("Firebase write failed at %s: %s\n",
path.c_str(), firebaseData.errorReason().c_str());
return false;
}

void publishAlarmEvent(const AlarmEvent &event) {
const char *state = event.active ? "ALERT" : "CLEAR";
const long long timestamp = currentTimestampMs();
String eventId = bootId + "-" + String(millis());

FirebaseJson payload;
payload.set("eventId", eventId);
payload.set("state", state);
payload.set("sensor", SENSOR_NAME);
payload.set("analogLevel", event.analogLevel);
payload.set("timestamp", timestamp);
payload.set("device", "ESP32-DEVKIT");

const String base = devicePath();
writeJson(base + "/current", payload);
if (Firebase.RTDB.pushJSON(&firebaseData, (base + "/events").c_str(), &payload)) {
Serial.printf("Firebase event sent: %s %s\n", state, eventId.c_str());
} else {
Serial.printf("Firebase event history write failed: %s\n",
firebaseData.errorReason().c_str());
}
}

void publishHeartbeat() {
FirebaseJson heartbeat;
heartbeat.set("online", true);
heartbeat.set("lastSeen", currentTimestampMs());
if (!writeJson(devicePath() + "/online", heartbeat)) {
Serial.println("ESP32 heartbeat could not be saved.");
}
}

void firebaseWorker(void *parameter) {
unsigned long lastHeartbeat = 0;
AlarmEvent event;
for (;;) {
if (WiFi.status() != WL_CONNECTED || !Firebase.ready()) {
vTaskDelay(pdMS_TO_TICKS(500));
continue;
}

if (xQueueReceive(firebaseEventQueue, &event, pdMS_TO_TICKS(1000)) == pdTRUE) {
publishAlarmEvent(event);
}

if (millis() - lastHeartbeat >= HEARTBEAT_MS) {
lastHeartbeat = millis();
publishHeartbeat();
}
}
}

void setup() {
Serial.begin(115200);
delay(200);
Serial.println("CHECKPOINT 1: Serial started");

pinMode(LED_PIN, OUTPUT);
pinMode(BUZZER_PIN, OUTPUT);
pinMode(LDR_DIGITAL_PIN, INPUT);
pinMode(LASER_PIN, OUTPUT);
digitalWrite(LED_PIN, LOW);
digitalWrite(BUZZER_PIN, LOW);
digitalWrite(LASER_PIN, HIGH);
Serial.println("CHECKPOINT 2: Pins configured, laser on");

bootId = String(static_cast<uint32_t>(esp_random()), HEX);
Serial.println("CHECKPOINT 3: Boot ID generated: " + bootId);

bluetoothSerial.begin("SecurityAlarm-ESP32");
Serial.println("CHECKPOINT 4: Bluetooth Serial started");

if (FIREBASE_ENABLED) {
firebaseEventQueue = xQueueCreate(8, sizeof(AlarmEvent));
if (firebaseEventQueue == nullptr) {
Serial.println("Could not create Firebase event queue; Firebase remains unavailable.");
} else {
WiFi.mode(WIFI_STA);
WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
configTime(0, 0, "pool.ntp.org", "time.nist.gov");
firebaseConfig.api_key = API_KEY;
firebaseConfig.database_url = DATABASE_URL;
firebaseAuth.user.email = USER_EMAIL;
firebaseAuth.user.password = USER_PASSWORD;
firebaseConfig.token_status_callback = tokenStatusCallback;
firebaseData.setBSSLBufferSize(4096, 1024);
firebaseData.setResponseSize(4096);
Firebase.reconnectNetwork(true);
Firebase.begin(&firebaseConfig, &firebaseAuth);
xTaskCreatePinnedToCore(firebaseWorker, "firebase-worker", 12288, nullptr, 1, nullptr, 0);
}
} else {
Serial.println("Firebase authentication disabled; no Firebase sign-in will be attempted.");
}

Serial.println("ESP32 alarm ready; local alarm and Bluetooth are active.");
}

void loop() {
const unsigned long now = millis();
if (now - lastSensorSample < SENSOR_SAMPLE_MS) {
delay(1);
return;
}
lastSensorSample = now;

const int analogLevel = analogRead(LDR_ANALOG_PIN);
const int digitalState = digitalRead(LDR_DIGITAL_PIN);
const bool beamBrokenNow = BEAM_BROKEN_WHEN_HIGH
? digitalState == HIGH
: digitalState == LOW;

if (beamBrokenNow) {
alarmActive = true;
} else {
alarmActive = false;
}

digitalWrite(LED_PIN, alarmActive ? HIGH : LOW);
digitalWrite(BUZZER_PIN, (alarmActive && BUZZER_ENABLED) ? HIGH : LOW);

static bool lastPublishedAlarmState = false;
static bool hasPublishedInitialState = false;
static unsigned long lastSerialLog = 0;
if (!hasPublishedInitialState || alarmActive != lastPublishedAlarmState) {
hasPublishedInitialState = true;
lastPublishedAlarmState = alarmActive;
queueStateChange(alarmActive, analogLevel);
}

if (now - lastSerialLog >= 250) {
lastSerialLog = now;
Serial.printf("LDR A0 raw: %d   LDR D0 state: %d   Alarm: %s   Buzzer: %s\n",
analogLevel, digitalState, alarmActive ? "ON (latched)" : "off",
BUZZER_ENABLED ? "enabled" : "muted");
}
}
