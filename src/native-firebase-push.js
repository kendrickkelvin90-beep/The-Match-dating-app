import { FirebaseMessaging } from "@capacitor-firebase/messaging";

const SUPABASE_URL = "https://rxbdmgzmwhjnkcclyrcq.supabase.co";
const SUPABASE_ANON_KEY = "sb_publishable_5OirCcmy8L5n3isPvi-P0w_Dgeb13U_";
const TOKEN_ENDPOINT = SUPABASE_URL + "/functions/v1/register-push-token";

let activeToken = "";
let activeAccessToken = "";

function isNativeAndroid() {
  return Boolean(window.Capacitor?.isNativePlatform?.() &&
    window.Capacitor?.getPlatform?.() === "android");
}

async function getSession() {
  const client = window.db;
  if (!client?.auth) throw new Error("Please sign in before enabling notifications.");
  const result = await client.auth.getSession();
  if (result.error) throw result.error;
  if (!result.data?.session?.access_token) throw new Error("Please sign in before enabling notifications.");
  activeAccessToken = result.data.session.access_token;
  return result.data.session;
}

async function sendToken(token, action = "register") {
  const session = await getSession();
  const response = await fetch(TOKEN_ENDPOINT, {
    method: "POST",
    headers: {
      "Authorization": "Bearer " + session.access_token,
      "apikey": SUPABASE_ANON_KEY,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ token, platform: "android", action }),
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok || result.success !== true) {
    throw new Error(result.error || "Could not register this device for notifications.");
  }
  return result;
}

async function enable() {
  if (!isNativeAndroid()) return false;
  const permission = await FirebaseMessaging.checkPermissions();
  const granted = permission.receive === "granted"
    ? permission
    : await FirebaseMessaging.requestPermissions();
  if (granted.receive !== "granted") {
    throw new Error("Notification permission was not granted. You can enable it in Android settings.");
  }

  const result = await FirebaseMessaging.getToken();
  const token = result?.token;
  if (typeof token !== "string" || token.length < 20) {
    throw new Error("Firebase did not return a valid device token.");
  }
  await sendToken(token);
  activeToken = token;
  localStorage.setItem("match_fcm_token", token);
  return true;
}

async function removeRegistration() {
  const token = activeToken || localStorage.getItem("match_fcm_token") || "";
  const accessToken = activeAccessToken;
  if (token && accessToken) {
    try {
      await fetch(TOKEN_ENDPOINT, {
        method: "POST",
        headers: {
          "Authorization": "Bearer " + accessToken,
          "apikey": SUPABASE_ANON_KEY,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ token, platform: "android", action: "remove" }),
      });
    } catch (error) {
      console.warn("Could not remove the Firebase device registration:", error);
    }
  }
  try {
    await FirebaseMessaging.deleteToken();
  } catch (error) {
    console.warn("Could not delete the local Firebase token:", error);
  }
  activeToken = "";
  localStorage.removeItem("match_fcm_token");
  activeAccessToken = "";
}

if (isNativeAndroid()) {
  window.MATCHNativeFirebasePush = { enable };

  // Keep the existing settings button and its wording; only route its native
  // Android click to FCM instead of the browser OneSignal prompt.
  document.addEventListener("click", (event) => {
    const button = event.target instanceof Element
      ? event.target.closest("#enablePushNotifications")
      : null;
    if (!button) return;
    event.preventDefault();
    event.stopPropagation();
    event.stopImmediatePropagation();
    const status = document.getElementById("pushNotificationStatus");
    button.disabled = true;
    if (status) status.textContent = "Enabling Firebase notifications…";
    enable().then(() => {
      if (status) status.textContent = "Push notifications are enabled on this device.";
    }).catch((error) => {
      if (status) status.textContent = error?.message || "Could not enable notifications. Please try again.";
    }).finally(() => {
      button.disabled = false;
    });
  }, true);

  FirebaseMessaging.addListener("tokenReceived", async (event) => {
    if (!event?.token) return;
    try {
      await sendToken(event.token);
      activeToken = event.token;
      localStorage.setItem("match_fcm_token", event.token);
    } catch (error) {
      console.warn("Could not refresh the Firebase device registration:", error);
    }
  });

  if (window.db?.auth) {
    window.db.auth.onAuthStateChange((event, session) => {
      if (session?.access_token) activeAccessToken = session.access_token;
      if (event === "SIGNED_OUT") void removeRegistration();
    });
  }
}
