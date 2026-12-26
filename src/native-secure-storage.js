import { registerPlugin } from "@capacitor/core";

const nativeAndroid = globalThis.Capacitor?.isNativePlatform?.() === true &&
  globalThis.Capacitor?.getPlatform?.() === "android";
const NativeSecureStorage = registerPlugin("MatchSecureStorage");

const adapter = nativeAndroid
  ? {
      async getItem(key) {
        const result = await NativeSecureStorage.get({ key: String(key) });
        return result?.value == null ? null : String(result.value);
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
