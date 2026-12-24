import OneSignal from "@onesignal/capacitor-plugin";

const APP_ID = "c5deb192-536d-4498-ba4b-b973d50d5ba6";

async function startNativePush() {
  const capacitor = globalThis.Capacitor;
  if (!capacitor?.isNativePlatform?.()) return;
  try {
    await OneSignal.initialize(APP_ID);
    let sdkReady = true;
    window.matchNativePushSetUser = async userId => {
      if (!userId) return;
      window.matchNativePushPendingUserId = userId;
      if (sdkReady) await OneSignal.login(userId);
    };
    window.matchNativePushLogout = async () => {
      window.matchNativePushPendingUserId = "";
      if (sdkReady) await OneSignal.logout();
    };
    const initialUserId = window.matchNativePushPendingUserId;
    if (initialUserId) await OneSignal.login(initialUserId);
    OneSignal.Notifications.addEventListener("click", event => {
      const data = event?.notification?.additionalData || {};
      const senderId = typeof data.related_user_id === "string" ? data.related_user_id : "";
      if (!senderId) return;
      const senderName = typeof event?.notification?.title === "string" ? event.notification.title : "Chat";
      window.location.hash = "#messages";
      let attempts = 0;
      const openExactChat = () => {
        attempts += 1;
        if (typeof globalThis.matchOpenChatFromNotification === "function") {
          void globalThis.matchOpenChatFromNotification(senderId, senderName);
          return;
        }
        if (attempts < 30) window.setTimeout(openExactChat, 250);
      };
      openExactChat();
    });
    const permissionButton = document.getElementById("enablePushNotifications");
    permissionButton?.addEventListener("click", async () => {
      try {
        await OneSignal.Notifications.requestPermission(true);
      } catch (error) {
        console.warn("Native notification permission was not granted:", error);
      }
    }, { once: true });
  } catch (error) {
    console.error("Native OneSignal setup failed:", error);
  }
}

if (document.readyState === "loading") {
  document.addEventListener("DOMContentLoaded", () => void startNativePush(), { once: true });
} else {
  void startNativePush();
}
