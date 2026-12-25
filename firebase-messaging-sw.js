// Dedicated Firebase Messaging worker. Its scope is intentionally separate
// from the app shell worker at /service-worker.js and OneSignal's worker.
importScripts("https://www.gstatic.com/firebasejs/10.14.1/firebase-app-compat.js");
importScripts("https://www.gstatic.com/firebasejs/10.14.1/firebase-messaging-compat.js");
importScripts("/firebase-messaging-config.js");

if (!self.MATCH_FIREBASE_CONFIG || !self.firebase?.messaging) {
  throw new Error("The Match Firebase Messaging configuration could not be loaded.");
}
if (!firebase.apps.length) firebase.initializeApp(self.MATCH_FIREBASE_CONFIG);
const messaging = firebase.messaging();

messaging.onBackgroundMessage((payload) => {
  // Notification payloads are displayed by the Firebase SDK. Handle data-only
  // messages here so they are displayed exactly once.
  if (payload?.notification) return;
  const data = payload?.data || {};
  return self.registration.showNotification(data.title || "The Match", {
    body: data.body || "You have a new notification.",
    icon: "/icons/notification-icon-192.png",
    badge: "/icons/notification-badge-96.png",
    data: {
      url: data.action_url || "/",
      notification_id: data.notification_id || "",
      type: data.type || "activity",
      related_user_id: data.related_user_id || ""
    },
    tag: data.notification_id || undefined,
    renotify: false
  });
});

self.addEventListener("notificationclick", (event) => {
  const data = event.notification?.data || {};
  const destination = data.url || "/";
  let target;
  try {
    const parsed = new URL(destination, self.location.origin);
    if (parsed.origin !== self.location.origin) return;
    target = parsed.toString();
  } catch { return; }
  event.notification.close();
  event.waitUntil((async () => {
    const windows = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
    for (const client of windows) {
      if (client.url.startsWith(self.location.origin) && "focus" in client) {
        await client.focus();
        if (data.related_user_id && "postMessage" in client) {
          client.postMessage({ type: "MATCH_OPEN_CHAT", related_user_id: data.related_user_id, sender_name: data.title || "Chat" });
        } else if ("navigate" in client) await client.navigate(target);
        return;
      }
    }
    if (self.clients.openWindow) await self.clients.openWindow(target);
  })());
});
