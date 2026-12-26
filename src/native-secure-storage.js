import { registerPlugin } from "@capacitor/core";

const nativeAndroid = globalThis.Capacitor?.isNativePlatform?.() === true &&
  globalThis.Capacitor?.getPlatform?.() === "android";
const NativeSecureStorage = registerPlugin("MatchSecureStorage");

const adapter = nativeAndroid
  ? {
      async getItem(key) {
        const storageKey = String(key);
        const result = await NativeSecureStorage.get({ key: storageKey });
        if (result?.value != null) return String(result.value);

        // One-time migration for members upgrading from the previous WebView localStorage session.
        const legacyValue = globalThis.localStorage.getItem(storageKey);
        if (legacyValue == null) return null;
        await NativeSecureStorage.set({ key: storageKey, value: legacyValue });
        globalThis.localStorage.removeItem(storageKey);
        return legacyValue;
      },
      async setItem(key, value) {
        await NativeSecureStorage.set({ key: String(key), value: String(value) });
      },
      async removeItem(key) {
        await NativeSecureStorage.remove({ key: String(key) });
      },
      async setTheme(theme) {
        await NativeSecureStorage.setTheme({ theme: theme === "light" || theme === "dark" ? theme : "system" });
      }
    }
  : {
      async getItem(key) { return globalThis.localStorage.getItem(String(key)); },
      async setItem(key, value) { globalThis.localStorage.setItem(String(key), String(value)); },
      async removeItem(key) { globalThis.localStorage.removeItem(String(key)); }
    };

Object.defineProperty(globalThis, "MATCHSecureAuthStorage", {
  configurable: false,
  enumerable: false,
  writable: false,
  value: Object.freeze(adapter)
});
