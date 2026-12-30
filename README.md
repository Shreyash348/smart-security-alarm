# Smart Security Alarm System

> ESP32 laser-tripwire security alarm (LDR + buzzer/LED, works offline) with a self-built Java + Firebase Android companion app and ESP32 firmware.

**Project type:** Applied Physics Team Project (ESP32 hardware) + Self-built Android App - **Platform:** Android - **Author:** [Shreyash Patil](https://github.com/Shreyash348)

## Features
- ESP32 + laser (KY-008) + LDR sensor: beam-break instantly triggers local buzzer and LED - no internet needed
- Companion Android app (Java, Firebase) for live device status, sensor state and event alerts
- Foreground monitoring service, boot receiver, notifications and vibration when armed
- On-device YOLO object-detection code included in the app (YoloObjectDetector, ObjectDetectionClassifier)
- Firebase config, Firestore/Realtime rules, FCM Cloud Function (functions/)
- ESP32 Arduino firmware in firmware/esp32_laser_alarm/ with setup notes in firmware/README.md

## Tech Stack
ESP32, C++ (Arduino IDE), Android Studio, Java, Firebase (Auth, Realtime Database, Firestore, FCM), LM2596 5V supply

## How to Run
1. Clone this repository and open the project root in **Android Studio**.
2. Let Gradle sync finish, then run the app on an emulator or physical device.
3. Android: place your Firebase google-services.json in app/. Firmware: keep FIREBASE_ENABLED=false until you have rotated your own Firebase credentials - see firmware/README.md. **Honest status:** in the checked-in firmware sketch Firebase is disabled, so the local alarm works offline but end-to-end Firebase push alerts are not yet verified. Full detail in APP_PROJECT_REPORT.md (included).

## Project Structure
- app/ - Android application module (source, resources, manifest)
- Gradle wrapper and build scripts are at the repository root


- Demonstrated working hardware prototype; see APP_PROJECT_REPORT.md for architecture, wiring and current-status notes.

## Project Details

| Field | Details |
|---|---|
| Project type | Applied Physics Team Project + Self-built Android App |
| Platform | Android |
| Language | Java (12 files) |
| Package | `com.example.securityalarm` |
| Min SDK / Target SDK / Compile SDK | 24 / 34 / — |
| Permissions | INTERNET, FOREGROUND_SERVICE, POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED, VIBRATE |

## Key Screens / Activities

- Login (Firebase Auth)
- Main dashboard - live device / sensor status
- Event & alert screens with notifications
- Armed-only background monitoring service + boot receiver

## Highlights

- ESP32 + laser (KY-008) + LDR: beam-break triggers buzzer/LED locally, no internet needed
- Android app built by me (Java/Firebase) as the companion controller
- Honest status: Firebase in the firmware sketch is disabled (FIREBASE_ENABLED=false) - local alarm works offline, end-to-end push alerts not yet verified (see APP_PROJECT_REPORT.md)

## Screenshots & Activity Pages

![Activity page 1](docs/screenshots/screen-1.png)

Activity-page screenshot(s) from running the app on an emulator.


## Author
**Shreyash Patil** - Android Developer (Java / Kotlin), B.E. Information Technology student.
GitHub: [@Shreyash348](https://github.com/Shreyash348) - Email: patilshreyash0701@gmail.com

---
*Part of my GitHub portfolio - main projects are pinned on my profile; small apps are labelled Side Project / Self Learning.*
