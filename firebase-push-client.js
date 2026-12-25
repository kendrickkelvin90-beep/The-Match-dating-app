(function () {
  "use strict";

  const config = globalThis.MATCH_FIREBASE_CONFIG;
  const SUPABASE_URL = "https://rxbdmgzmwhjnkcclyrcq.supabase.co";
  const SUPABASE_ANON_KEY = "sb_publishable_5OirCcmy8L5n3isPvi-P0w_Dgeb13U_";
  let messagingPromise;
  let lastAccessToken = "";

  async function getMessaging() {
    if (!config || !globalThis.firebase?.messaging) {
      throw new Error("Firebase Messaging did not load. Refresh The Match and try again.");
    }
    if (!firebase.apps.length) firebase.initializeApp(config);
    if (!messagingPromise) messagingPromise = Promise.resolve(firebase.messaging());
    return messagingPromise;
  }

  async function postTokenRegistration(token, action, accessToken) {
    const response = await fetch(SUPABASE_URL + "/functions/v1/register-push-token", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "apikey": SUPABASE_ANON_KEY,
        "Authorization": "Bearer " + accessToken
      },
      body: JSON.stringify({ token, action: action || "register", platform: "web" })
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok || !result.success) {
      throw new Error(result.error || "The device could not be registered for push notifications.");
    }
    return result;
  }

  async function registerToken(token, action) {
    const db = globalThis.db;
    if (!db?.auth) throw new Error("The Match sign-in session is not ready.");
    const { data, error } = await db.auth.getSession();
    if (error) throw error;
    const accessToken = data?.session?.access_token;
    if (!accessToken) throw new Error("Please sign in before enabling notifications.");
    lastAccessToken = accessToken;
    return postTokenRegistration(token, action || "register", accessToken);
  }

  async function unregisterAfterSignOut() {
    const accessToken = lastAccessToken;
    lastAccessToken = "";
    if (!accessToken) return;
    try {
      const registration = await navigator.serviceWorker.ready;
      const messaging = await getMessaging();
      const token = await messaging.getToken({
        vapidKey: config.vapidKey,
        serviceWorkerRegistration: registration
      });
      if (token) {
        await postTokenRegistration(token, "remove", accessToken);
      }
      await messaging.deleteToken();
    } catch (error) {
      console.warn("Could not clean up the signed-out browser push registration:", error);
    }
  }

  async function attachAuthLifecycle() {
    const db = globalThis.db;
    if (!db?.auth) return;
    try {
      const { data } = await db.auth.getSession();
      lastAccessToken = data?.session?.access_token || "";
    } catch (error) {
      console.warn("Could not read the current session for push cleanup:", error);
    }
    db.auth.onAuthStateChange((event, session) => {
      if (session?.access_token) lastAccessToken = session.access_token;
      if (event === "SIGNED_OUT") void unregisterAfterSignOut();
    });
  }

  async function enable() {
    if (!("Notification" in window) || !("serviceWorker" in navigator)) {
      throw new Error("This browser does not support web push notifications. Please use Chrome.");
    }
    if (!globalThis.isSecureContext) {
      throw new Error("Push notifications require a secure HTTPS connection.");
    }
    if (Notification.permission === "denied") {
      throw new Error("Notifications are blocked. Allow them in Chrome site settings for The Match.");
    }
    const permission = Notification.permission === "granted"
      ? "granted"
      : await Notification.requestPermission();
    if (permission !== "granted") throw new Error("Notification permission was not granted.");

    const registration = await navigator.serviceWorker.register("/service-worker.js", { scope: "/" });
    await navigator.serviceWorker.ready;
    const messaging = await getMessaging();
    // getToken() creates a registration when this browser has no existing FCM
    // token. Do not require a previous token or delete it before registration:
    // that made first-time/recovery enablement fail on this installation.
    const readyRegistration = await navigator.serviceWorker.ready;
    const token = await messaging.getToken({
      vapidKey: config.vapidKey,
      serviceWorkerRegistration: readyRegistration || registration
    });
    if (!token) {
      throw new Error("Firebase could not create a notification token for this app. Refresh The Match and try enabling notifications again.");
    }
    await registerToken(token, "register");
    return true;
  }

  let migrationInProgress = false;
  let lastMigratedUserId = "";

  async function migrateIfPermissionGranted() {
    if (migrationInProgress || !("Notification" in window) ||
        !("serviceWorker" in navigator) || Notification.permission !== "granted") {
      return { migrated: false, reason: "permission-not-granted" };
    }
    const db = globalThis.db;
    if (!db?.auth) return { migrated: false, reason: "session-not-ready" };
    const { data, error } = await db.auth.getSession();
    if (error) throw error;
    const userId = data?.session?.user?.id || "";
    if (!userId) return { migrated: false, reason: "signed-out" };
    if (lastMigratedUserId === userId) return { migrated: true, alreadyRegistered: true };
    migrationInProgress = true;
    try {
      await enable();
      lastMigratedUserId = userId;
      return { migrated: true };
    } finally {
      migrationInProgress = false;
    }
  }

  async function initForeground() {
    try {
      if (!config || !globalThis.firebase?.messaging) return;
      await attachAuthLifecycle();
      if (!firebase.apps.length) firebase.initializeApp(config);
      const messaging = firebase.messaging();
      messaging.onMessage(async (payload) => {
        const data = payload?.data || {};
        const title = payload?.notification?.title || data.title || "The Match";
        const body = payload?.notification?.body || data.body || "You have a new notification.";
        const sameOriginAsset = (value) => {
          if (typeof value !== "string" || !value) return undefined;
          try {
            const url = new URL(value, window.location.origin);
            return url.origin === window.location.origin ? url.href : undefined;
          } catch {
            return undefined;
          }
        };
        const registration = await navigator.serviceWorker.ready;
        await registration.showNotification(title, {
          body,
          icon: sameOriginAsset("/icons/notification-icon-192.png"),
          badge: sameOriginAsset("/icons/notification-badge-96.png"),
          image: sameOriginAsset(data.image),
          data,
          tag: data.notification_id || undefined
        });
      });
    } catch (error) {
      console.warn("Firebase foreground notifications are not ready:", error);
    }
  }

  async function sendTestNotification() {
    const db = globalThis.db;
    if (!db?.auth) throw new Error("The Match sign-in session is not ready.");
    const { data, error } = await db.auth.getSession();
    if (error) throw error;
    const accessToken = data?.session?.access_token;
    if (!accessToken) throw new Error("Please sign in before testing notifications.");
    const registration = await navigator.serviceWorker.ready;
    const messaging = await getMessaging();
    const token = await messaging.getToken({
      vapidKey: config.vapidKey,
      serviceWorkerRegistration: registration
    });
    if (!token) throw new Error("This browser has no active Firebase registration. Enable notifications first.");
    const response = await fetch(SUPABASE_URL + "/functions/v1/firebase-test-push", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "apikey": SUPABASE_ANON_KEY,
        "Authorization": "Bearer " + accessToken
      },
      body: JSON.stringify({ token })
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok || !result.success) {
      throw new Error(result.error || "Firebase could not send the test notification.");
    }
    return result;
  }

  globalThis.MATCHFirebasePush = Object.freeze({ enable, registerToken, sendTestNotification, migrateIfPermissionGranted });
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initForeground, { once: true });
  } else {
    initForeground();
  }
})();