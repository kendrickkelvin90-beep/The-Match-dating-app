import { App } from "@capacitor/app";
import { Capacitor } from "@capacitor/core";
import { LiveUpdate } from "@capawesome/capacitor-live-update";

const PACKAGE_ID = "com.beyondthebinary.match";
const MANIFEST_URL =
  "https://raw.githubusercontent.com/kendrickkelvin90-beep/The-Match-dating-app/android-push/live-updates/latest.json";
const RELEASE_ASSET_PREFIX =
  "https://github.com/kendrickkelvin90-beep/The-Match-dating-app/releases/download/";
const PUBLIC_KEY_PEM = `-----BEGIN PUBLIC KEY-----
MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAknANaHT7l319MiGAem5O
7uVu3D7rwc4E4q/hvGc+aDmGEBK8QwQ/A/dHvWGbvB1k7vhBhegb8LGneR1oXiab
qH9fB7AI7qJ5bwbZmgy8F6EWT1DayaPHdx636UU17FRvso6cOYDPmPvXzj4MYvao
Iw/0hG7Av1lte/SIGflLMLCKtI5g8yLcciDexVi2l5mGVDX5NJs6XrcMt0bso7yh
pHyf1hd96q+7BP4bxdBEqbSMxFrohD9oEZWQMJxAHQRKTvmk4x5APsfidfolab29
R8lT/mPZGbYkdFYrQM1hiR23ZYcX2nMtqa88vNHzJKc/Z4IskDIRjk64uUMVFRVE
br6Ywnp1HTpUA6x6IIi7vr3/tab7jANgwAr9PmYscDXMQoP/BxerBsdCVR2b6qa2
UWlYzawgMMNo/QSJH/aR+bVxMpMFmmuVoRB+5ui52JY0Eu5NBhVRGtpUEu/EWcea
FlIdeKW8lrDzWVLbNP9ngHiugnkzYCeU/lNWJED053q95hEZnBDpriVlGarX610L
370Sl4/wbeseTLYuBKibPMWIutFezm8NUThijOAn7WoprJm186X6Xqoek753gq9B
WXqMlMSBz0/gyf0So9vCHG1jSJgdAF9+gLBvURV68a08foV0hnQ9ocRrLIQddvZP
+J1pGPWWaPvjcUOKjjnRI/ECAwEAAQ==
-----END PUBLIC KEY-----`;

const isAndroid =
  Capacitor.isNativePlatform() && Capacitor.getPlatform() === "android";

let ready = false;
let readyPromise = null;
let checking = false;

function canonicalize(value) {
  if (Array.isArray(value)) return value.map(canonicalize);
  if (value && typeof value === "object") {
    return Object.keys(value).sort().reduce((result, key) => {
      result[key] = canonicalize(value[key]);
      return result;
    }, {});
  }
  return value;
}

function pemToArrayBuffer(pem) {
  const base64 = pem.replace(/-----BEGIN PUBLIC KEY-----|-----END PUBLIC KEY-----|\s/g, "");
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index);
  }
  return bytes.buffer;
}

async function verifyManifestSignature(manifest) {
  if (manifest?.enabled !== true) return true;
  if (typeof manifest.manifestSignature !== "string" || !globalThis.crypto?.subtle) return false;
  const unsigned = { ...manifest };
  delete unsigned.manifestSignature;
  const publicKey = await crypto.subtle.importKey(
    "spki",
    pemToArrayBuffer(PUBLIC_KEY_PEM),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"],
  );
  const signature = Uint8Array.from(atob(manifest.manifestSignature), character =>
    character.charCodeAt(0),
  );
  const payload = new TextEncoder().encode(JSON.stringify(canonicalize(unsigned)));
  return crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, signature, payload);
}

function isValidManifest(manifest) {
  if (!manifest || manifest.schemaVersion !== 1 || manifest.enabled !== true) return false;
  if (manifest.packageId !== PACKAGE_ID) return false;
  if (typeof manifest.bundleId !== "string" ||
      !/^[a-zA-Z0-9._-]{1,100}$/.test(manifest.bundleId) ||
      manifest.bundleId === "public") return false;
  if (typeof manifest.downloadUrl !== "string" ||
      !manifest.downloadUrl.startsWith(RELEASE_ASSET_PREFIX) ||
      !manifest.downloadUrl.endsWith("/the-match-web-bundle.zip")) return false;
  if (typeof manifest.checksum !== "string" ||
      !/^[a-f0-9]{64}$/i.test(manifest.checksum)) return false;
  if (typeof manifest.signature !== "string" || manifest.signature.length < 100) return false;
  if (typeof manifest.manifestSignature !== "string" || manifest.manifestSignature.length < 100) return false;
  const min = Number(manifest.minNativeVersionCode);
  const max = Number(manifest.maxNativeVersionCode);
  return Number.isInteger(min) && Number.isInteger(max) && min > 0 && max >= min;
}

async function fetchManifest() {
  const response = await fetch(MANIFEST_URL + "?cacheBust=" + Date.now(), {
    method: "GET",
    cache: "no-store",
    headers: { "Cache-Control": "no-cache" },
  });
  if (!response.ok) throw new Error("Live-update manifest request failed: " + response.status);
  const manifest = await response.json();
  if (manifest?.enabled === true && !(await verifyManifestSignature(manifest))) {
    throw new Error("Live-update manifest signature is invalid.");
  }
  return manifest;
}

async function checkForUpdate() {
  if (!isAndroid || !ready || checking) return;
  checking = true;
  try {
    const manifest = await fetchManifest();
    if (!isValidManifest(manifest)) return;

    const { versionCode } = await LiveUpdate.getVersionCode();
    const installedCode = Number(versionCode);
    if (!Number.isInteger(installedCode) ||
        installedCode < Number(manifest.minNativeVersionCode) ||
        installedCode > Number(manifest.maxNativeVersionCode)) {
      console.info("The Match live update skipped: native version is not compatible.");
      return;
    }

    const [{ bundleId: currentBundleId }, { bundleId: nextBundleId },
      { bundleIds: downloadedIds }, { bundleIds: blockedIds }] = await Promise.all([
      LiveUpdate.getCurrentBundle(),
      LiveUpdate.getNextBundle(),
      LiveUpdate.getDownloadedBundles(),
      LiveUpdate.getBlockedBundles(),
    ]);

    if (manifest.bundleId === currentBundleId || manifest.bundleId === nextBundleId) return;
    if (blockedIds.includes(manifest.bundleId)) {
      console.warn("The Match live update skipped a bundle previously rolled back by the safety check.");
      return;
    }

    if (!downloadedIds.includes(manifest.bundleId)) {
      await LiveUpdate.downloadBundle({
        artifactType: "zip",
        bundleId: manifest.bundleId,
        url: manifest.downloadUrl,
        checksum: manifest.checksum,
        signature: manifest.signature,
      });
    }
    await LiveUpdate.setNextBundle({ bundleId: manifest.bundleId });
    console.info("The Match web update is downloaded and queued for the next app launch.");
  } catch (error) {
    console.warn("The Match live update was not applied; continuing with the current bundle.", error);
  } finally {
    checking = false;
  }
}

async function markCurrentBundleReady() {
  if (!isAndroid || readyPromise) return readyPromise;
  readyPromise = (async () => {
    try {
      const result = await LiveUpdate.ready();
      ready = true;
      if (result.rollback) {
        console.warn("The Match reverted to its original APK web bundle after an unsuccessful live update.");
      }
      await checkForUpdate();
    } catch (error) {
      console.warn("The Match live-update readiness check failed; the bundled app remains available.", error);
    }
  })();
  return readyPromise;
}

if (isAndroid) {
  window.addEventListener("match:boot-ready", () => void markCurrentBundleReady(), { once: true });
  if (window.__matchBootReady === true) {
    void markCurrentBundleReady();
  } else {
    window.setTimeout(() => void markCurrentBundleReady(), 10000);
  }

  void App.addListener("appStateChange", ({ isActive }) => {
    if (isActive && ready) void checkForUpdate();
  }).catch(error => console.warn("Could not observe Android app foreground state:", error));

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && ready) void checkForUpdate();
  });
}
