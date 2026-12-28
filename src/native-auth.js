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
    close: () => NativeAuth.close(),
    openExternal: options => NativeAuth.openExternal(options || {}),
    addListener: (eventName, listener) => NativeAuth.addListener(eventName, listener),
    addAppUrlListener: listener => App.addListener("appUrlOpen", listener),
    getLaunchUrl: () => App.getLaunchUrl()
  })
});
