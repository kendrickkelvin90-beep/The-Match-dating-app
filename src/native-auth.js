import { registerPlugin } from "@capacitor/core";

const NativeAuth = registerPlugin("MatchNativeAuth");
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
    completeBoot: options => NativeAuth.completeBoot(options || {}),
    setStatus: options => NativeAuth.setStatus(options || {}),
    close: () => NativeAuth.close(),
    addListener: (eventName, listener) => NativeAuth.addListener(eventName, listener)
  })
});
