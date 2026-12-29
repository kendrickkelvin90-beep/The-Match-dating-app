import { registerPlugin } from "@capacitor/core";
import { App } from "@capacitor/app";

const NativeAuth = registerPlugin("MatchNativeAuth");
const launchTiming = { bridge_ready_ms: performance.now() };
const markLaunch = name => {
  launchTiming[name + "_ms"] = performance.now();
  console.info("[MatchLaunchTiming]", name + "_ms=" + Math.round(launchTiming[name + "_ms"]));
};
window.addEventListener("load", () => markLaunch("page_load"), { once: true });

// Measure the real Supabase session restoration call without changing its behavior.
const supabaseApi = globalThis.supabase;
if (supabaseApi?.createClient && !supabaseApi.__matchLaunchTimingWrapped) {
  const createClient = supabaseApi.createClient.bind(supabaseApi);
  supabaseApi.createClient = (...args) => {
    const client = createClient(...args);
    if (client?.auth?.getSession && !client.auth.__matchLaunchTimingWrapped) {
      const getSession = client.auth.getSession.bind(client.auth);
      client.auth.getSession = async (...sessionArgs) => {
        markLaunch("session_restore_start");
        try {
          return await getSession(...sessionArgs);
        } finally {
          markLaunch("session_restore_complete");
        }
      };
      client.auth.__matchLaunchTimingWrapped = true;
    }
    return client;
  };
  supabaseApi.__matchLaunchTimingWrapped = true;
}

const isAndroid = () =>
  globalThis.Capacitor?.isNativePlatform?.() === true &&
  globalThis.Capacitor?.getPlatform?.() === "android";

// The signed-in website is displayed in the same Android WebView. Keep every
// editable control (including profile editor fields and modal forms) inside
// the visible viewport when the Android keyboard changes the available height.
if (isAndroid()) {
  let focusedEditable = null;
  const keepFocusedFieldVisible = () => {
    const field = focusedEditable;
    if (!field?.isConnected) return;
    requestAnimationFrame(() => {
      if (!field.isConnected || field !== focusedEditable) return;
      const viewport = window.visualViewport;
      const visibleTop = viewport?.offsetTop ?? 0;
      const visibleBottom = visibleTop + (viewport?.height ?? window.innerHeight);
      const rect = field.getBoundingClientRect();
      const edge = 20;
      if (rect.top < visibleTop + edge || rect.bottom > visibleBottom - edge) {
        field.scrollIntoView({ block: "center", inline: "nearest", behavior: "smooth" });
      }
    });
  };

  document.addEventListener("focusin", event => {
    const target = event.target;
    if (!(target instanceof HTMLElement) ||
        !target.matches('input:not([type="hidden"]), textarea, select, [contenteditable="true"]')) return;
    focusedEditable = target;
    // The first pass catches focus; later passes catch the completed IME resize
    // and keyboard animation on slower Android devices.
    window.setTimeout(keepFocusedFieldVisible, 120);
    window.setTimeout(keepFocusedFieldVisible, 360);
    window.setTimeout(keepFocusedFieldVisible, 700);
  }, true);

  document.addEventListener("focusout", event => {
    if (event.target === focusedEditable) focusedEditable = null;
  }, true);

  window.visualViewport?.addEventListener("resize", keepFocusedFieldVisible);
  window.visualViewport?.addEventListener("scroll", keepFocusedFieldVisible);
}

Object.defineProperty(globalThis, "MATCHNativeAuth", {
  configurable: false,
  enumerable: false,
  writable: false,
  value: Object.freeze({
    isAvailable: isAndroid,
    present: options => NativeAuth.present(options || {}),
    completeBoot: options => {
      markLaunch("route_decision");
      const timings = { ...launchTiming };
      if (timings.session_restore_start_ms != null && timings.session_restore_complete_ms != null) {
        timings.session_restore_duration_ms =
          timings.session_restore_complete_ms - timings.session_restore_start_ms;
      }
      return NativeAuth.completeBoot({ ...(options || {}), timings });
    },
    setStatus: options => NativeAuth.setStatus(options || {}),
    setDiagnostics: options => NativeAuth.setDiagnostics(options || {}),
    getInternetStatus: () => NativeAuth.getInternetStatus(),
    close: () => NativeAuth.close(),
    openExternal: options => NativeAuth.openExternal(options || {}),
    addListener: (eventName, listener) => NativeAuth.addListener(eventName, listener),
    addAppUrlListener: listener => App.addListener("appUrlOpen", listener),
    getLaunchUrl: () => App.getLaunchUrl()
  })
});
