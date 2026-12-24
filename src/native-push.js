import OneSignal from "@onesignal/capacitor-plugin";

const APP_ID = "c5deb192-536d-4498-ba4b-b973d50d5ba6";

async function startNativePush() {
  const capacitor = globalThis.Capacitor;
  if (!capacitor?.isNativePlatform?.()) return;
  try {
    await OneSignal.initialize(APP_ID);
    const client = globalThis.db;
    if (!client?.auth) {
      console.warn("Native push initialized; waiting for the signed-in session.");
      return;
    }
    const { data, error } = await client.auth.getSession();
    if (error) throw error;
    const userId = data?.session?.user?.id;
    if (userId) await OneSignal.login(userId);
    client.auth.onAuthStateChange(async (event, session) => {
      try {
        if (session?.user?.id) await OneSignal.login(session.user.id);
        else if (event === "SIGNED_OUT") await OneSignal.logout();
      } catch (error) {
        console.warn("Could not sync native notification identity:", error);
      }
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
