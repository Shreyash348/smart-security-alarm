const { initializeApp } = require("firebase-admin/app");
const { getDatabase } = require("firebase-admin/database");
const { getMessaging } = require("firebase-admin/messaging");
const { onValueCreated } = require("firebase-functions/v2/database");
const logger = require("firebase-functions/logger");

initializeApp({
  databaseURL: "https://security-alarm-8067b-default-rtdb.asia-southeast1.firebasedatabase.app",
});

exports.notifyEsp32Alarm = onValueCreated(
  {
    ref: "/users/{uid}/device/events/{eventId}",
    region: "asia-southeast1",
    retry: true,
  },
  async (event) => {
    const { uid } = event.params;
    const alarmEvent = event.data.val();
    if (!alarmEvent || alarmEvent.state !== "ALERT") {
      return;
    }

    const userRef = getDatabase().ref(`/users/${uid}`);
    const [armedSnapshot, tokensSnapshot] = await Promise.all([
      userRef.child("settings/monitoringArmed").get(),
      userRef.child("fcmTokens").get(),
    ]);
    if (armedSnapshot.val() !== true) {
      logger.info("Alarm notification skipped because monitoring is disarmed", {
        uid,
        eventId: event.params.eventId,
      });
      return;
    }

    const tokenMap = tokensSnapshot.val() || {};
    const tokens = Object.values(tokenMap).filter(
      (token) => typeof token === "string" && token.length > 0
    );
    if (tokens.length === 0) {
      logger.warn("No FCM tokens are registered for this user", { uid });
      return;
    }

    const sensor = alarmEvent.sensor || "perimeter sensor";
    const notificationTitle = "Perimeter alarm";
    const notificationBody = `A connected sensor reported an alert (${sensor}).`;
    const result = await getMessaging().sendEachForMulticast({
      tokens: tokens.slice(0, 500),
      notification: {
        title: notificationTitle,
        body: notificationBody,
      },
      data: {
        title: notificationTitle,
        body: notificationBody,
        sensor,
        eventId: String(alarmEvent.eventId || event.params.eventId),
        state: "ALERT",
      },
      android: {
        priority: "high",
        ttl: 60 * 60 * 1000,
        notification: {
          channelId: "security_alerts_v3",
          icon: "ic_notification_security",
          color: "#C83D48",
          sound: "default",
          priority: "max",
          visibility: "public",
        },
      },
    });

    const staleTokens = [];
    result.responses.forEach((response, index) => {
      if (!response.success) {
        const code = response.error && response.error.code;
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          staleTokens.push(tokens[index]);
        } else {
          logger.error("Could not deliver ESP32 alarm notification", {
            uid,
            tokenIndex: index,
            error: response.error,
          });
        }
      }
    });

    if (staleTokens.length > 0) {
      const updates = {};
      Object.entries(tokenMap).forEach(([key, token]) => {
        if (staleTokens.includes(token)) {
          updates[key] = null;
        }
      });
      await userRef.child("fcmTokens").update(updates);
    }
    logger.info("ESP32 alarm notification delivery complete", {
      uid,
      successCount: result.successCount,
      failureCount: result.failureCount,
    });
  }
);
