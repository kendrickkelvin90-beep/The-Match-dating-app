/* PWA update notice. The service worker owns the actual cache update. */
(function () {
  "use strict";
  if (window.TheMatchNative && window.TheMatchNative.isNative) return;
  if (!("serviceWorker" in navigator)) return;
  var bannerId = "the-match-pwa-update";
  function showReadyNotice() {
    if (document.getElementById(bannerId) || !document.body) return;
    var banner = document.createElement("aside");
    banner.id = bannerId;
    banner.setAttribute("role", "status");
    banner.style.cssText = "position:fixed;z-index:2147483645;left:12px;right:12px;bottom:calc(14px + env(safe-area-inset-bottom));display:flex;align-items:center;justify-content:space-between;gap:12px;padding:13px 14px;border:1px solid #b99a5c;border-radius:14px;background:#17140e;color:#f7f3e9;box-shadow:0 12px 35px #0009;font:14px/1.4 system-ui";
    var message = document.createElement("span");
    message.textContent = "New version ready. Tap to refresh.";
    var refresh = document.createElement("button");
    refresh.type = "button";
    refresh.textContent = "Refresh";
    refresh.style.cssText = "border:0;border-radius:9px;padding:9px 13px;background:#d8b66a;color:#17130b;font-weight:800;white-space:nowrap";
    refresh.addEventListener("click", function () { window.location.reload(); });
    banner.append(message, refresh);
    document.body.appendChild(banner);
  }
  navigator.serviceWorker.addEventListener("controllerchange", showReadyNotice);
  navigator.serviceWorker.getRegistration().then(function (registration) {
    if (!registration) return;
    if (registration.waiting && navigator.serviceWorker.controller) showReadyNotice();
    registration.update().catch(function () {});
  }).catch(function () {});
})();
