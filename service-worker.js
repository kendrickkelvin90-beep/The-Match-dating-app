// One root-scope service worker handles PWA caching, OneSignal push and the
// presentation-only design bootstrap. Existing application/auth logic is untouched.
importScripts("https://cdn.onesignal.com/sdks/web/v16/OneSignalSDK.sw.js");

const CACHE_NAME = "the-match-shell-v15";
const APP_SHELL = ["/", "/index.html", "/manifest.webmanifest", "/icons/icon.svg", "/get-app.html", "/app-version.json", "/app-updates.js"];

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
  const withIcebreakers = withDesignAssets.includes("/profile-icebreakers.js")
    ? withDesignAssets
    : withDesignAssets.replace(/<\/body>/i, '<script defer src="/profile-icebreakers.js"></' + 'script></body>');
  const withAppLinks = withIcebreakers.includes("/get-app-links.js")
    ? withIcebreakers
    : withIcebreakers.replace(/<\/body>/i, '<script defer src="/get-app-links.js"></' + 'script></body>');
  const enhanced = withAppLinks.includes("/app-updates.js")
    ? withAppLinks
    : withAppLinks.replace(/<\/body>/i, '<script defer src="/app-updates.js"></' + 'script></body>');
  const headers = new Headers(response.headers);
  headers.delete("content-length");
  headers.delete("content-encoding");
  headers.delete("etag");
  return new Response(enhanced, { status: response.status, statusText: response.statusText, headers });
}

self.addEventListener("install", (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE_NAME);
    await Promise.all(APP_SHELL.map(async (path) => {
      const response = await fetch(new Request(path, { cache: "reload" }));
      if (!response.ok) throw new Error("Could not refresh app shell: " + path);
      await cache.put(path, response);
    }));
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", (event) => {
  event.waitUntil(caches.keys().then(keys =>
    Promise.all(keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key)))
  ).then(() => self.clients.claim()));
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin) return;
  if (request.mode === "navigate") {
    event.respondWith(fetch(request, { cache: "no-store" })
      .then(addDesignAssets)
      .catch(async () => {
        const cachedPage = await caches.match(request);
        return addDesignAssets(cachedPage || await caches.match("/index.html"));
      }));
  }
});
