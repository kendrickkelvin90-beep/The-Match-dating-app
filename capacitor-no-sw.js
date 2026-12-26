(function () {
  if ((!window.Capacitor && !window.MatchNativeBridge) || !('serviceWorker' in navigator)) return;

  // The native shell must not install a web service worker.
  // The existing OneSignal web-worker initialization is consequently skipped
  // by its surrounding try/catch in the bundled app.
  navigator.serviceWorker.register = function () {
    return Promise.reject(new Error('Service workers are disabled in the Capacitor app.'));
  };
})();
