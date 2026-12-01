import { Capacitor } from '@capacitor/core';
import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import { Haptics, ImpactStyle, NotificationType } from '@capacitor/haptics';
import { Share } from '@capacitor/share';
import { SplashScreen } from '@capacitor/splash-screen';
import { StatusBar, Style } from '@capacitor/status-bar';

const isNative = Capacitor.isNativePlatform();
const vibrate = {
  like: () => Haptics.impact({ style: ImpactStyle.Medium }).catch(() => {}),
  pass: () => Haptics.impact({ style: ImpactStyle.Light }).catch(() => {}),
  match: () => Haptics.notification({ type: NotificationType.Success }).catch(() => {})
};

if (isNative) {
  StatusBar.setBackgroundColor({ color: '#080808' }).catch(() => {});
  StatusBar.setStyle({ style: Style.Light }).catch(() => {});

  App.addListener('backButton', ({ canGoBack }) => {
    if (canGoBack && window.history.length > 1) {
      window.history.back();
    } else {
      App.exitApp();
    }
  }).catch(() => {});

  window.addEventListener('load', () => {
    SplashScreen.hide({ fadeOutDuration: 180 }).catch(() => {});
  }, { once: true });

  // Presentation-only haptics for clearly labelled Like/Pass controls.
  // This listener never prevents clicks, changes state, or sends/records actions.
  document.addEventListener('click', (event) => {
    const target = event.target instanceof Element
      ? event.target.closest('button,[role="button"],[data-action]')
      : null;
    if (!target) return;

    const label = [
      target.getAttribute('aria-label'),
      target.getAttribute('title'),
      target.getAttribute('data-action'),
      target.id,
      typeof target.className === 'string' ? target.className : '',
      target.innerText
    ].filter(Boolean).join(' ').toLowerCase();

    if (/super[\s_-]*like/.test(label)) return;
    if (/(^|[\s_-])pass([\s_-]|$)|\bskip\b/.test(label)) {
      vibrate.pass();
    } else if (/(^|[\s_-])like([\s_-]|$)/.test(label)) {
      vibrate.like();
    }
  }, true);

  // Detect a newly displayed mutual-match confirmation without touching the
  // matching workflow or relying on a particular modal implementation.
  const matchObserver = new MutationObserver((records) => {
    for (const record of records) {
      for (const node of record.addedNodes) {
        if (!(node instanceof Element)) continue;
        const message = (node.textContent || '').toLowerCase();
        if (!/\b(it'?s a match|you matched|match success)\b/.test(message)) continue;
        const surface = node.closest('[role="dialog"],.modal,.match-modal') || node;
        if (surface.dataset.nativeMatchHaptic === '1') continue;
        surface.dataset.nativeMatchHaptic = '1';
        vibrate.match();
        return;
      }
    }
  });
  const observeMatchUi = () => {
    if (document.body) matchObserver.observe(document.body, { childList: true, subtree: true });
  };
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', observeMatchUi, { once: true });
  } else {
    observeMatchUi();
  }
  // Release metadata checks are presentation-only. They do not gate login,
  // signup, matching, messaging, or any account action.
  const compareVersions = (left, right) => {
    const a = String(left || '0.0.0').replace(/^v/, '').split('.').map(Number);
    const b = String(right || '0.0.0').replace(/^v/, '').split('.').map(Number);
    for (let i = 0; i < 3; i++) {
      const delta = (a[i] || 0) - (b[i] || 0);
      if (delta) return delta > 0 ? 1 : -1;
    }
    return 0;
  };
  const openRelease = async (url) => {
    if (!url) return;
    try { await Browser.open({ url }); }
    catch { window.open(url, '_blank', 'noopener'); }
  };
  const showUpdateNotice = (metadata, required) => {
    if (!document.body || document.getElementById('the-match-native-update')) return;
    const url = metadata.apkUrl || metadata.releasePageUrl;
    const surface = document.createElement('section');
    surface.id = 'the-match-native-update';
    surface.setAttribute('role', required ? 'alertdialog' : 'status');
    surface.style.cssText = required
      ? 'position:fixed;inset:0;z-index:2147483647;background:#090909;color:#f7f3e9;display:flex;flex-direction:column;align-items:center;justify-content:center;padding:28px;text-align:center;font:16px/1.5 system-ui'
      : 'position:fixed;z-index:2147483646;left:12px;right:12px;bottom:calc(14px + env(safe-area-inset-bottom));background:#17140e;color:#f7f3e9;border:1px solid #b99a5c;border-radius:16px;padding:14px;box-shadow:0 12px 35px #0009;font:14px/1.45 system-ui';
    const title = document.createElement('strong');
    title.textContent = required ? 'Please update The Match' : 'Update available';
    title.style.cssText = 'display:block;font-size:18px;margin-bottom:6px;color:#e6c77f';
    const message = document.createElement('p');
    message.textContent = required
      ? 'This version is no longer supported. Install the latest version to continue.'
      : 'The Match ' + (metadata.latestVersion || '') + ' is ready. Update now for the latest improvements.';
    message.style.margin = '0 0 12px';
    const actions = document.createElement('div');
    actions.style.cssText = 'display:flex;gap:10px;justify-content:center;flex-wrap:wrap';
    const download = document.createElement('button');
    download.type = 'button';
    download.textContent = 'Download update';
    download.style.cssText = 'border:0;border-radius:10px;padding:11px 16px;background:#d8b66a;color:#17130b;font-weight:800';
    download.addEventListener('click', () => openRelease(url));
    actions.appendChild(download);
    if (!required) {
      const dismiss = document.createElement('button');
      dismiss.type = 'button';
      dismiss.textContent = 'Later';
      dismiss.style.cssText = 'border:1px solid #6d5b37;border-radius:10px;padding:11px 16px;background:transparent;color:#f7f3e9;font-weight:700';
      dismiss.addEventListener('click', () => surface.remove());
      actions.appendChild(dismiss);
    }
    surface.append(title, message, actions);
    document.body.appendChild(surface);
  };
  const checkNativeVersion = async () => {
    try {
      const response = await fetch('/app-version.json', { cache: 'no-store' });
      if (!response.ok) return;
      const metadata = await response.json();
      const installed = window.__THE_MATCH_APP_VERSION__ || '0.0.0';
      const minimum = metadata.minimumSupportedVersion || '0.0.0';
      const latest = metadata.latestVersion || '0.0.0';
      if (compareVersions(installed, minimum) < 0) showUpdateNotice(metadata, true);
      else if (compareVersions(installed, latest) < 0) showUpdateNotice(metadata, false);
    } catch {
      // Offline or missing release metadata must never prevent app startup.
    }
  };
  window.addEventListener('load', checkNativeVersion, { once: true });

}

window.TheMatchNative = Object.freeze({
  isNative,
  haptic(kind) {
    if (!isNative) return Promise.resolve(false);
    if (kind === 'like') return vibrate.like();
    if (kind === 'pass') return vibrate.pass();
    if (kind === 'match') return vibrate.match();
    return Promise.resolve(false);
  },
  async share({ title = 'The Match', text = 'Discover The Match', url } = {}) {
    if (!isNative) return false;
    try {
      await Share.share({ title, text, url, dialogTitle: 'Share The Match' });
      return true;
    } catch {
      return false;
    }
  }
});
