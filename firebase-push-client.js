(function () {
  "use strict";

  const config = globalThis.MATCH_FIREBASE_CONFIG;
  const SUPABASE_URL = "https://rxbdmgzmwhjnkcclyrcq.supabase.co";
  const SUPABASE_ANON_KEY = "sb_publishable_5OirCcmy8L5n3isPvi-P0w_Dgeb13U_";
  let messagingPromise;
  let lastAccessToken = "";
  const FCM_WORKER_URL = "/firebase-messaging-sw.js";
  const FCM_WORKER_SCOPE = "/firebase-cloud-messaging-push-scope";

  async function getExistingFcmRegistration() {
    const registration = await navigator.serviceWorker.getRegistration(FCM_WORKER_SCOPE);
    if (!registration?.active) throw new Error("Enable notifications on this device first, then send a test.");
    return registration;
  }

  async function getFcmRegistration() {
    const registration = await navigator.serviceWorker.register(FCM_WORKER_URL, { scope: FCM_WORKER_SCOPE });
    if (!registration.active) {
      await new Promise((resolve, reject) => {
        const worker = registration.installing || registration.waiting;
        if (!worker) return resolve();
        const timeout = setTimeout(() => reject(new Error("Notification setup is taking too long. Please retry.")), 15000);
        worker.addEventListener("statechange", () => {
          if (worker.state === "activated") { clearTimeout(timeout); resolve(); }
          if (worker.state === "redundant") { clearTimeout(timeout); reject(new Error("Notification setup could not finish. Please retry.")); }
        });
      });
    }
    if (!registration.active) throw new Error("Notification setup could not finish. Please retry.");
    return registration;
  }

  async function getMessaging() {
    if (!config || !globalThis.firebase?.messaging) {
      throw new Error("Firebase Messaging did not load. Refresh The Match and try again.");
    }
    if (!firebase.apps.length) firebase.initializeApp(config);
    if (!messagingPromise) messagingPromise = Promise.resolve(firebase.messaging());
    return messagingPromise;
  }

  async function postTokenRegistration(token, action, accessToken, oneSignalSubscriptionId = "") {
    const response = await fetch(SUPABASE_URL + "/functions/v1/register-push-token", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "apikey": SUPABASE_ANON_KEY,
        "Authorization": "Bearer " + accessToken
      },
      body: JSON.stringify({
        token,
        action: action || "register",
        platform: "web",
        onesignal_subscription_id: oneSignalSubscriptionId || ""
      })
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok || !result.success) {
      throw new Error(result.error || "The device could not be registered for push notifications.");
    }
    return result;
  }

  async function getOneSignalSubscriptionInfo() {
    const deferred = globalThis.OneSignalDeferred;
    if (!deferred || typeof deferred.push !== "function") {
      return { id: "", optedIn: false, available: false };
    }
    const identityReady = globalThis.matchOneSignalIdentityReady;
    if (identityReady && typeof identityReady.then === "function") {
      await Promise.race([
        identityReady,
        new Promise((resolve) => setTimeout(resolve, 5000))
      ]);
    }
    return await new Promise((resolve) => {
      let settled = false;
      let listener = null;
      const finish = (value) => {
        if (settled) return;
        settled = true;
        clearTimeout(timeout);
        resolve(value);
      };
      const timeout = setTimeout(() => finish({ id: "", optedIn: false, available: false }), 6000);
      deferred.push(async (OneSignal) => {
        try {
          const subscription = OneSignal?.User?.PushSubscription;
          if (!subscription) return finish({ id: "", optedIn: false, available: false });
          const current = () => ({
            id: typeof subscription.id === "string" ? subscription.id : "",
            optedIn: subscription.optedIn === true,
            available: true
          });
          const first = current();
          if (first.id || !first.optedIn) return finish(first);
          if (typeof subscription.addEventListener !== "function") return finish(first);
          listener = (event) => {
            const id = event?.current?.id;
            if (typeof id === "string" && id) {
              subscription.removeEventListener?.("change", listener);
              finish({ id, optedIn: event?.current?.optedIn === true, available: true });
            }
          };
          subscription.addEventListener("change", listener);
          setTimeout(() => {
            subscription.removeEventListener?.("change", listener);
            finish(current());
          }, 4500);
        } catch (error) {
          console.warn("OneSignal device subscription could not be read for migration:", error);
          finish({ id: "", optedIn: false, available: false });
        }
      });
    });
  }

  async function registerToken(token, action) {
    const db = globalThis.db;
    if (!db?.auth) throw new Error("The Match sign-in session is not ready.");
    const { data, error } = await db.auth.getSession();
    if (error) throw error;
    const accessToken = data?.session?.access_token;
    if (!accessToken) throw new Error("Please sign in before enabling notifications.");
    lastAccessToken = accessToken;
    const operation = action || "register";
    if (operation === "remove") return postTokenRegistration(token, operation, accessToken);

    // A returning OneSignal subscriber must be linked by this browser's own
    // Subscription ID before Firebase takes over this device. This keeps
    // other devices on OneSignal and lets the server avoid duplicate sends.
    const oneSignalInfo = await getOneSignalSubscriptionInfo();
    if (!oneSignalInfo.available) {
      throw new Error("The existing notification service is still connecting. Please refresh The Match and try again.");
    }
    if (oneSignalInfo.optedIn && !oneSignalInfo.id) {
      throw new Error("Your existing notification subscription is still connecting. Please refresh The Match and try again.");
    }
    const result = await postTokenRegistration(token, operation, accessToken, oneSignalInfo.id);
    try { localStorage.setItem("tm-firebase-migrated:" + data.session.user.id, "1"); } catch (_) {}
    return result;
  }

  async function unregisterAfterSignOut() {
    const accessToken = lastAccessToken;
    lastAccessToken = "";
    if (!accessToken) return;
    try {
      const registration = await getExistingFcmRegistration();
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

  function decodeVapidPublicKey(value) {
    const normalized = String(value || "").replace(/-/g, "+").replace(/_/g, "/");
    const binary = atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="));
    return Uint8Array.from(binary, (character) => character.charCodeAt(0));
  }

  function pushKeysMatch(subscriptionKey, vapidKey) {
    if (!subscriptionKey || !vapidKey) return false;
    const actual = subscriptionKey instanceof ArrayBuffer
      ? new Uint8Array(subscriptionKey)
      : ArrayBuffer.isView(subscriptionKey)
        ? new Uint8Array(subscriptionKey.buffer, subscriptionKey.byteOffset, subscriptionKey.byteLength)
        : null;
    if (!actual) return false;
    const expected = decodeVapidPublicKey(vapidKey);
    return actual.length === expected.length &&
      actual.every((byte, index) => byte === expected[index]);
  }

  async function repairMismatchedFcmSubscription(messaging, registration) {
    // This is the dedicated Firebase Messaging worker registration.
    // OneSignal is isolated under /push/onesignal/ and is never inspected here.
    const existing = await registration.pushManager.getSubscription();
    if (!existing) return false;
    const applicationServerKey = existing.options?.applicationServerKey;
    // If the browser does not expose the key, do not destructively reset anything.
    if (!applicationServerKey || pushKeysMatch(applicationServerKey, config.vapidKey)) {
      return false;
    }

    console.warn("The Match found a Firebase push subscription using a different VAPID key; repairing this Firebase registration.");
    // Let Firebase clear its cached token and subscription first.
    await messaging.deleteToken();
    // A subscription can exist even when Firebase has no cached token. In that
    // case deleteToken() may leave it behind, so unsubscribe only this root worker.
    const remaining = await registration.pushManager.getSubscription();
    if (remaining) {
      const unsubscribed = await remaining.unsubscribe();
      if (!unsubscribed) {
        throw new Error("The old browser push subscription could not be reset. Please refresh The Match and try again.");
      }
    }
    const afterReset = await registration.pushManager.getSubscription();
    if (afterReset) {
      throw new Error("The old browser push subscription is still active. Please refresh The Match and try again.");
    }
    return true;
  }

  async function enable() {
    if (globalThis.MatchNativeBridge) {
      throw new Error("Android push is managed by the native app notification service.");
    }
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

    const registration = await getFcmRegistration();
    const messaging = await getMessaging();
    // getToken() creates a registration when this browser has no existing FCM
    // token. Do not require a previous token or delete it before registration:
    // that made first-time/recovery enablement fail on this installation.
    await repairMismatchedFcmSubscription(messaging, registration);
    const token = await messaging.getToken({
      vapidKey: config.vapidKey,
      serviceWorkerRegistration: registration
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
    if (globalThis.MatchNativeBridge) {
      return { migrated: false, needsConsent: false, reason: "native-app" };
    }
    if (migrationInProgress || !("Notification" in window) ||
        !("serviceWorker" in navigator)) {
      return { migrated: false, needsConsent: false, reason: "unsupported" };
    }
    if (Notification.permission === "denied") {
      return { migrated: false, needsConsent: false, reason: "permission-denied" };
    }
    const db = globalThis.db;
    if (!db?.auth) return { migrated: false, needsConsent: false, reason: "session-not-ready" };
    const { data, error } = await db.auth.getSession();
    if (error) throw error;
    const userId = data?.session?.user?.id || "";
    if (!userId) return { migrated: false, needsConsent: false, reason: "signed-out" };
    if (Notification.permission !== "granted") {
      return { migrated: false, needsConsent: true, reason: "permission-needed" };
    }
    let alreadyMigrated = false;
    try { alreadyMigrated = localStorage.getItem("tm-firebase-migrated:" + userId) === "1"; } catch (_) {}
    if (!alreadyMigrated) {
      return { migrated: false, needsConsent: true, reason: "migration-consent-needed" };
    }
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
    // The Android app uses the native OneSignal SDK and must not initialize
    // browser Firebase Messaging or expect a service-worker registration.
    if (globalThis.MatchNativeBridge) return;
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
        const registration = await navigator.serviceWorker.getRegistration(FCM_WORKER_SCOPE);
        if (!registration?.active) return;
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
    const registration = await getExistingFcmRegistration();
    const messaging = await getMessaging();
    const clearUnverifiedMigration = () => {
      try { localStorage.removeItem("tm-firebase-migrated:" + data.session.user.id); } catch (_) {}
      window.dispatchEvent(new CustomEvent("match-firebase-registration-invalid", {
        detail: { userId: data.session.user.id }
      }));
    };
    const token = await messaging.getToken({
      vapidKey: config.vapidKey,
      serviceWorkerRegistration: registration
    });
    if (!token) {
      clearUnverifiedMigration();
      throw new Error("This browser has no active Firebase registration. Enable notifications first.");
    }
    let response;
    try {
      response = await fetch(SUPABASE_URL + "/functions/v1/firebase-test-push", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "apikey": SUPABASE_ANON_KEY,
          "Authorization": "Bearer " + accessToken
        },
        body: JSON.stringify({ token })
      });
    } catch (error) {
      clearUnverifiedMigration();
      throw error;
    }
    const result = await response.json().catch(() => ({}));
    if (!response.ok || !result.success) {
      clearUnverifiedMigration();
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