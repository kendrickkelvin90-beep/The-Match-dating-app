import { registerPlugin } from "@capacitor/core";

const NativeSecureStorage = registerPlugin("MatchSecureStorage");
const isPotentialAndroidApp = globalThis.location?.hostname === "localhost" &&
  (globalThis.location?.protocol === "https:" || globalThis.location?.protocol === "capacitor:");

async function nativePlugin() {
  if (!isPotentialAndroidApp) return null;
  for (let attempt = 0; attempt < 60; attempt += 1) {
    if (globalThis.Capacitor?.isNativePlatform?.() === true &&
        globalThis.Capacitor?.getPlatform?.() === "android") {
      return NativeSecureStorage;
    }
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  throw new Error("The Android secure storage bridge did not become ready.");
}

const adapter = {
  async getItem(key) {
    const storageKey = String(key);
    const plugin = await nativePlugin();
    if (!plugin) return globalThis.localStorage.getItem(storageKey);
    const result = await plugin.get({ key: storageKey });
    if (result?.value != null) return String(result.value);

    // Migrate an existing WebView session into Keystore encryption on first upgrade.
    const legacyValue = globalThis.localStorage.getItem(storageKey);
    if (legacyValue == null) return null;
    await plugin.set({ key: storageKey, value: legacyValue });
    globalThis.localStorage.removeItem(storageKey);
    return legacyValue;
  },
  async setItem(key, value) {
    const plugin = await nativePlugin();
    if (plugin) {
      await plugin.set({ key: String(key), value: String(value) });
      return;
    }
    globalThis.localStorage.setItem(String(key), String(value));
  },
  async removeItem(key) {
    const plugin = await nativePlugin();
    if (plugin) {
      await plugin.remove({ key: String(key) });
      return;
    }
    globalThis.localStorage.removeItem(String(key));
  },
  async setTheme(theme) {
    const plugin = await nativePlugin();
    if (plugin) await plugin.setLaunchTheme({ theme: theme === "light" || theme === "dark" ? theme : "system" });
  },
  async setLaunchTheme(theme) {
    const plugin = await nativePlugin();
    if (plugin) await plugin.setLaunchTheme({ theme: theme === "light" || theme === "dark" ? theme : "system" });
  }
};

Object.defineProperty(globalThis, "MATCHSecureAuthStorage", {
  configurable: false,
  enumerable: false,
  writable: false,
  value: Object.freeze(adapter)
});
