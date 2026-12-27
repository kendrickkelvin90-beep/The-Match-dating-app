import { registerPlugin } from "@capacitor/core";

const NativePhotoPicker = registerPlugin("MatchNativePhotoPicker");
const isAndroid = () =>
  globalThis.Capacitor?.isNativePlatform?.() === true &&
  globalThis.Capacitor?.getPlatform?.() === "android";

Object.defineProperty(globalThis, "MATCHNativePhotoPicker", {
  configurable: false,
  enumerable: false,
  writable: false,
  value: Object.freeze({
    isAvailable: isAndroid,
    pickPhotos: options => NativePhotoPicker.pickPhotos(options || {})
  })
});
