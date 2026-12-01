import { Capacitor } from '@capacitor/core';
import { App } from '@capacitor/app';
import { Haptics, ImpactStyle, NotificationType } from '@capacitor/haptics';
import { Share } from '@capacitor/share';
import { SplashScreen } from '@capacitor/splash-screen';
import { StatusBar, Style } from '@capacitor/status-bar';
import { initializeNativeAuth } from './native-auth.js';

const isNative = Capacitor.isNativePlatform();
const vibrate = {
  like: () => Haptics.impact({ style: ImpactStyle.Medium }).catch(() => {}),
  pass: () => Haptics.impact({ style: ImpactStyle.Light }).catch(() => {}),
  match: () => Haptics.notification({ type: NotificationType.Success }).catch(() => {})
};

if (isNative) {
  // window.db is exposed by the existing page after Supabase initialization.
  // This native-only bridge leaves the website auth handlers untouched.
  const nativeAuthReady = initializeNativeAuth({ db: window.db, App });
  if (!nativeAuthReady) {
    console.error('[The Match] Native Google sign-in is unavailable until authentication initializes successfully.');
  }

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
