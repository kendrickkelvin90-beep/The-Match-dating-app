// One root-scope service worker handles PWA caching, OneSignal push and the
// presentation-only design bootstrap. Existing application/auth logic is untouched.
importScripts("https://cdn.onesignal.com/sdks/web/v16/OneSignalSDK.sw.js");

let firebaseMessagingAvailable = false;
try {
  importScripts("https://www.gstatic.com/firebasejs/10.14.1/firebase-app-compat.js");
  importScripts("https://www.gstatic.com/firebasejs/10.14.1/firebase-messaging-compat.js");
  importScripts("/firebase-messaging-config.js");
  firebaseMessagingAvailable = Boolean(self.MATCH_FIREBASE_CONFIG && self.firebase?.messaging);
} catch (error) {
  // A temporary Firebase CDN failure must not prevent the existing PWA worker from installing.
  console.warn("Firebase Messaging scripts could not be loaded:", error);
}

try {
  if (firebaseMessagingAvailable && self.MATCH_FIREBASE_CONFIG && self.firebase?.messaging) {
    if (!firebase.apps.length) firebase.initializeApp(self.MATCH_FIREBASE_CONFIG);
    const firebaseMessaging = firebase.messaging();
    firebaseMessaging.onBackgroundMessage((payload) => {
      // FCM notification payloads are displayed by the Firebase SDK. This
      // handler deliberately handles data-only messages without duplicating them.
      if (payload?.notification) return;
      const data = payload?.data || {};
      const title = data.title || "The Match";
      const body = data.body || "You have a new notification.";
      const sameOriginAsset = (value) => {
        if (typeof value !== "string" || !value) return undefined;
        try {
          const url = new URL(value, self.location.origin);
          return url.origin === self.location.origin ? url.href : undefined;
        } catch {
          return undefined;
        }
      };
      return self.registration.showNotification(title, {
        body,
        icon: sameOriginAsset("/icons/notification-icon-192.png"),
        badge: sameOriginAsset("/icons/notification-badge-96.png"),
        image: sameOriginAsset(data.image),
        data: {
          url: data.action_url || "/",
          notification_id: data.notification_id || "",
          type: data.type || "activity",
          related_user_id: data.related_user_id || ""
        },
        // Use a unique message ID so retries replace only that message's alert.
        // Sender grouping is handled by native Android/OneSignal where supported.
        tag: data.notification_id || undefined,
        renotify: false
      });
    });
  }
} catch (error) {
  // Unsupported browsers must retain the existing PWA cache/service-worker behavior.
  console.warn("Firebase background messaging is unavailable in this browser:", error);
}

const CACHE_NAME = "the-match-shell-v71";
const APP_SHELL = ["/", "/index.html", "/manifest.webmanifest", "/icons/icon.svg", "/icons/notification-icon-192.png", "/icons/notification-badge-96.png", "/coin-package-math.js"];

async function addDesignAssets(response) {
  if (!response || !response.ok) return response;
  const type = response.headers.get("content-type") || "";
  if (!type.includes("text/html")) return response;

  const html = await response.text();
  const withDesignAssets = html.includes("/assets/match-native-design.css")
    ? html
    : html
        .replace(/<head([^>]*)>/i, '<head$1><link rel="stylesheet" href="/assets/match-native-design.css">')
        .replace(/<\/body>/i, '<script defer src="/assets/match-native-design.js"></' + 'script></body>');
  const withPackageMath = withDesignAssets.includes("/coin-package-math.js")
    ? withDesignAssets
    : withDesignAssets.replace(/<head([^>]*)>/i, '<head$1><script src="/coin-package-math.js"></script>');
  const withDesignScript = withPackageMath.includes("/assets/match-native-design.js")
    ? withPackageMath
    : withPackageMath.replace(/<\/body>/i, '<script defer src="/assets/match-native-design.js"></' + 'script></body>');
  const enhanced = withDesignScript.includes("/profile-icebreakers.js")
    ? withDesignScript
    : withDesignScript.replace(/<\/body>/i, '<script defer src="/profile-icebreakers.js"></' + 'script></body>');
  const withReferralSettings = enhanced.includes("/assets/referral-settings-native.js")
    ? enhanced
    : enhanced.replace(/<\/body>/i, '<script defer src="/assets/referral-settings-native.js"></' + 'script></body>');
  const withReferralPagePolish = withReferralSettings.includes("/assets/referral-page-polish.css")
    ? withReferralSettings
    : withReferralSettings.replace(/<head([^>]*)>/i, '<head$1><link rel="stylesheet" href="/assets/referral-page-polish.css?v=1">');
  const headers = new Headers(response.headers);
  // The body has been read and rebuilt; encoded length and validators no longer apply.
  headers.delete("content-length");
  headers.delete("content-encoding");
  headers.delete("etag");
  return new Response(withReferralPagePolish, { status: response.status, statusText: response.statusText, headers });
}

self.addEventListener("notificationclick", (event) => {
  const notificationData = event.notification?.data || {};
  // Firebase's SDK may wrap the original FCM data under FCM_MSG.
  const pushData = notificationData.FCM_MSG?.data || notificationData;
  const destination = pushData.url || pushData.action_url || (pushData.related_user_id ? "/#messages" : null);
  if (typeof destination !== "string") return;
  let target;
  try {
    const parsed = new URL(destination, self.location.origin);
    if (parsed.origin !== self.location.origin) return;
    target = parsed.toString();
  } catch {
    return;
  }
  event.notification.close();
  event.waitUntil((async () => {
    const windows = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
    for (const client of windows) {
      if (client.url.startsWith(self.location.origin) && "focus" in client) {
        await client.focus();
        const relatedUserId = pushData.related_user_id;
        if (typeof relatedUserId === "string" && relatedUserId) {
          client.postMessage({
            type: "MATCH_OPEN_CHAT",
            related_user_id: relatedUserId,
            sender_name: pushData.title || event.notification?.title || "Chat"
          });
        } else if ("navigate" in client) {
          await client.navigate(target);
        }
        return;
      }
    }
    if (self.clients.openWindow) {
      const openUrl = new URL(target);
      const relatedUserId = event.notification?.data?.related_user_id;
      if (typeof relatedUserId === "string" && relatedUserId) {
        openUrl.searchParams.set("matchChat", relatedUserId);
      }
      await self.clients.openWindow(openUrl.toString());
    }
  })());
});

self.addEventListener("install", (event) => {
  event.waitUntil(
    (async () => {
      const cache = await caches.open(CACHE_NAME);
      // Bypass any stale browser HTTP cache when refreshing the offline app shell.
      await Promise.all(APP_SHELL.map(async (path) => {
        const response = await fetch(new Request(path, { cache: "reload" }));
        if (!response.ok) throw new Error("Could not refresh app shell: " + path);
        await cache.put(path, response);
      }));
      await self.skipWaiting();
    })()
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin) return;

  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request, { cache: "no-store" })
        .then(addDesignAssets)
        .catch(async () => addDesignAssets(await caches.match("/index.html")))
    );
  }
});
