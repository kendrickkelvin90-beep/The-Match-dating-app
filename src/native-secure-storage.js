import { registerPlugin } from "@capacitor/core";

const NativeSecureStorage = registerPlugin("MatchSecureStorage");
const isCapacitorOrigin = globalThis.location?.protocol === "capacitor:";

async function nativePlugin() {
  if (!isCapacitorOrigin) return null;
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
    const plugin = await nativePlugin();
    if (plugin) {
      const result = await plugin.get({ key: String(key) });
      return result?.value == null ? null : String(result.value);
    }
    return globalThis.localStorage.getItem(String(key));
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
    if (plugin) await plugin.setLaunchTheme({ theme: String(theme) });
  },
  async setLaunchTheme(theme) {
    const plugin = await nativePlugin();
    if (plugin) await plugin.setLaunchTheme({ theme: String(theme) });
  }
};

Object.defineProperty(globalThis, "MATCHSecureAuthStorage", {
  configurable: false,
  enumerable: false,
  writable: false,
  value: Object.freeze(adapter)
});
