import { PushNotifications } from "@capacitor/push-notifications";
import { LocalNotifications } from "@capacitor/local-notifications";
import { SplashScreen } from "@capacitor/splash-screen";
import { StatusBar, Style } from "@capacitor/status-bar";

const SUPABASE_URL = "https://rxbdmgzmwhjnkcclyrcq.supabase.co";
const SUPABASE_ANON_KEY = "sb_publishable_5OirCcmy8L5n3isPvi-P0w_Dgeb13U_";
const ICON = "ic_stat_notification";
const GOLD = "#C9A24B";
const isAndroid = globalThis.Capacitor?.isNativePlatform?.() &&
  globalThis.Capacitor?.getPlatform?.() === "android";

let accessToken = "";
let currentUserId = "";
let currentToken = "";
let registrationReady = false;
let listenersReady = false;
let deviceId = "";

async function applyNativeStatusBar() {
  if (!isAndroid) return;
  const light = document.body?.classList.contains("light-theme") ||
    document.documentElement?.dataset?.matchTheme === "light";
  try {
    await StatusBar.setStyle({ style: light ? Style.Dark : Style.Light });
    await StatusBar.setBackgroundColor({ color: light ? "#FFFFFF" : "#080808" });
  } catch (error) {
    console.warn("The Match Android status bar theme could not be updated:", error);
  }
}

let splashHidden = false;
async function hideNativeSplash() {
  if (!isAndroid || splashHidden) return;
  splashHidden = true;
  await applyNativeStatusBar();
  try { await SplashScreen.hide(); }
  catch (error) { console.warn("The Match native splash could not be hidden:", error); }
}
if (isAndroid) {
  window.addEventListener("match:boot-ready", () => void hideNativeSplash(), { once: true });
  window.addEventListener("match:theme-changed", () => void applyNativeStatusBar());
  if (window.__matchBootReady === true) void hideNativeSplash();
  window.setTimeout(() => {
    if (!splashHidden) {
      console.warn("The Match launch safety timeout released the native splash.");
      void hideNativeSplash();
    }
  }, 20000);
}

function getDeviceId() {
  if (deviceId) return deviceId;
  const key = "the-match-native-push-device-id";
  try {
    deviceId = localStorage.getItem(key) || "";
    if (!deviceId) {
      deviceId = globalThis.crypto?.randomUUID?.() ||
        "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, c => {
          const r = Math.random() * 16 | 0;
          return (c === "x" ? r : (r & 3 | 8)).toString(16);
        });
      localStorage.setItem(key, deviceId);
    }
  } catch {
    deviceId = globalThis.crypto?.randomUUID?.() || "android-" + Date.now();
  }
  return deviceId;
}

function channelFor(type) {
  if (type === "message") return "messages";
  if (type === "match" || type === "like") return "matches_likes";
  return "general";
}

async function saveToken(token, action, bearer = accessToken) {
  if (!token || !bearer) throw new Error("Sign in to The Match before registering this device.");
  const response = await fetch(SUPABASE_URL + "/functions/v1/register-push-token", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "apikey": SUPABASE_ANON_KEY,
      "Authorization": "Bearer " + bearer
    },
    body: JSON.stringify({
      token,
      action: action || "register",
      platform: "android",
      device_id: getDeviceId(),
      origin: "capacitor://localhost"
    })
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok || !result.success) {
    throw new Error(result.error || "The Android device could not be registered for push.");
  }
  return result;
}

async function registerIfPermitted() {
  if (!isAndroid || !currentUserId || !accessToken) return false;
  const permission = await PushNotifications.checkPermissions();
  if (permission.receive !== "granted") return false;
  await PushNotifications.register();
  return true;
}

async function enableNativePush() {
  let permission = await PushNotifications.checkPermissions();
  if (permission.receive !== "granted") permission = await PushNotifications.requestPermissions();
  if (permission.receive !== "granted") {
    throw new Error("Android notification permission was not granted. Allow notifications for The Match in Android settings.");
  }
  if (!currentUserId || !accessToken) throw new Error("Please sign in to The Match before enabling notifications.");
  await PushNotifications.register();
  return true;
}

async function sendNativeTestNotification() {
  if (!currentToken || !accessToken) {
    throw new Error("This Android device is not registered yet. Enable notifications first.");
  }
  if (!registrationReady) {
    throw new Error("This Android device is still being registered. Wait a few seconds, then try the test again.");
  }
  const response = await fetch(SUPABASE_URL + "/functions/v1/firebase-test-push", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "apikey": SUPABASE_ANON_KEY,
      "Authorization": "Bearer " + accessToken
    },
    body: JSON.stringify({ token: currentToken })
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok || !result.success) throw new Error(result.error || "Firebase could not send the test to this Android device.");
  return result;
}

function openFromNotification(notification) {
  const data = notification?.data || {};
  const type = String(data.type || "");
  const senderId = typeof data.related_user_id === "string" ? data.related_user_id : "";
  const senderName = typeof notification?.title === "string" ? notification.title : "Chat";
  const rawPath = typeof data.action_url === "string" ? data.action_url : "/";
  let page = "discover";
  try {
    const parsed = new URL(rawPath, "https://match.beyondthebinarymedia.online");
    page = (parsed.hash || "").replace(/^#/, "") || parsed.pathname.replace(/^\//, "") || "discover";
  } catch {}
  if (type === "message" || (senderId && page === "messages")) {
    window.location.hash = "#messages";
    let attempts = 0;
    const openChat = () => {
      attempts += 1;
      if (typeof globalThis.matchOpenChatFromNotification === "function") {
        void globalThis.matchOpenChatFromNotification(senderId, senderName);
      } else if (attempts < 30) window.setTimeout(openChat, 250);
    };
    openChat();
    return;
  }
  if (type === "match") window.location.hash = "#matches";
  else if (type === "like") window.location.hash = "#likes";
  else window.location.hash = "#" + page;
}

async function setupListeners() {
  if (listenersReady) return;
  listenersReady = true;
  await PushNotifications.addListener("registration", async token => {
    currentToken = token.value || "";
    if (!currentToken || !currentUserId || !accessToken) return;
    try {
      await saveToken(currentToken, "register");
      registrationReady = true;
      console.info("The Match Android FCM device token was registered.");
    } catch (error) {
      registrationReady = false;
      console.warn("The Match Android FCM token could not be saved:", error);
    }
  });
  await PushNotifications.addListener("registrationError", error => {
    console.warn("The Match Android push registration failed:", error);
  });
  await PushNotifications.addListener("pushNotificationReceived", async notification => {
    const data = notification?.data || {};
    const title = notification?.title || data.title || "The Match";
    const body = notification?.body || data.body || "You have a new notification.";
    const senderId = typeof data.related_user_id === "string" ? data.related_user_id : "";
    try {
      await LocalNotifications.schedule({
        notifications: [{
          id: Math.floor(Date.now() % 2147483647),
          title,
          body,
          channelId: channelFor(String(data.type || "")),
          smallIcon: ICON,
          iconColor: GOLD,
          group: String(data.type) === "message" && senderId ? "match-message-" + senderId : undefined,
          extra: data
        }]
      });
    } catch (error) {
      console.warn("Foreground Android notification could not be displayed:", error);
    }
  });
  await PushNotifications.addListener("pushNotificationActionPerformed", action => {
    openFromNotification(action?.notification);
  });
}

async function attachAuthLifecycle() {
  const db = globalThis.db;
  if (!db?.auth) return false;
  const { data, error } = await db.auth.getSession();
  if (error) throw error;
  if (data?.session?.user?.id) {
    currentUserId = data.session.user.id;
    accessToken = data.session.access_token || "";
    await registerIfPermitted();
  }
  db.auth.onAuthStateChange((event, session) => {
    if (session?.user?.id && session?.access_token) {
      currentUserId = session.user.id;
      accessToken = session.access_token;
      if (event === "SIGNED_IN" || event === "TOKEN_REFRESHED" || event === "INITIAL_SESSION") {
        void registerIfPermitted().catch(error => console.warn("Android push registration could not start:", error));
      }
      return;
    }
    if (event === "SIGNED_OUT") {
      const oldToken = currentToken;
      const oldAccessToken = accessToken;
      currentToken = "";
      registrationReady = false;
      currentUserId = "";
      accessToken = "";
      void (async () => {
        if (oldToken && oldAccessToken) {
          try { await saveToken(oldToken, "remove", oldAccessToken); }
          catch (error) { console.warn("Android push token cleanup on logout failed:", error); }
        }
        try { await PushNotifications.unregister(); } catch {}
      })();
    }
  });
  return true;
}

async function startNativePush() {
  if (!isAndroid) return;
  try {
    await setupListeners();
    let attempts = 0;
    while (!globalThis.db?.auth && attempts < 40) {
      attempts += 1;
      await new Promise(resolve => window.setTimeout(resolve, 250));
    }
    if (globalThis.db?.auth) await attachAuthLifecycle();
    const original = globalThis.MATCHFirebasePush || {};
    globalThis.MATCHFirebasePush = Object.freeze({
      ...original,
      enable: enableNativePush,
      sendTestNotification: sendNativeTestNotification,
      migrateIfPermissionGranted: async () => {
        const permission = await PushNotifications.checkPermissions();
        if (permission.receive === "granted") {
          await registerIfPermitted();
          return { migrated: true, alreadyRegistered: registrationReady };
        }
        return { migrated: false, needsConsent: true, reason: "permission-needed" };
      }
    });
    globalThis.matchNativePushSetUser = async userId => {
      currentUserId = String(userId || "");
      if (currentUserId) await registerIfPermitted();
    };
    globalThis.matchNativePushLogout = async () => {
      const oldToken = currentToken;
      const oldAccessToken = accessToken;
      currentToken = "";
      currentUserId = "";
      accessToken = "";
      registrationReady = false;
      if (oldToken && oldAccessToken) await saveToken(oldToken, "remove", oldAccessToken);
      await PushNotifications.unregister();
    };
    console.info("The Match native Android FCM bridge is ready.");
  } catch (error) {
    console.error("The Match native Android push setup failed:", error);
  }
}

if (document.readyState === "loading") {
  document.addEventListener("DOMContentLoaded", () => void startNativePush(), { once: true });
} else {
  void startNativePush();
}
