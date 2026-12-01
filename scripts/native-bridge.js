import { Capacitor } from '@capacitor/core';
import { App } from '@capacitor/app';
import { Haptics, ImpactStyle, NotificationType } from '@capacitor/haptics';
import { Share } from '@capacitor/share';
import { SplashScreen } from '@capacitor/splash-screen';
import { StatusBar, Style } from '@capacitor/status-bar';

const isNative = Capacitor.isNativePlatform();

if (isNative) {
  // Keep the Android status bar dark with light foreground icons.
  StatusBar.setBackgroundColor({ color: '#080808' }).catch(() => {});
  StatusBar.setStyle({ style: Style.Light }).catch(() => {});

  // Android hardware/system back navigates browser history first; exit only
  // when the user is already at the app's first page.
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

  const vibrate = {
    like: () => Haptics.impact({ style: ImpactStyle.Medium }).catch(() => {}),
    pass: () => Haptics.impact({ style: ImpactStyle.Light }).catch(() => {}),
    match: () => Haptics.notification({ type: NotificationType.Success }).catch(() => {})
  };

  // Best-effort, presentation-only haptics for clearly labelled action buttons.
  // It never prevents clicks, changes state, or sends/records an action.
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

    if (/super[\\s_-]*like/.test(label)) return;
    if (/(^|[\\s_-])pass([\\s_-]|$)|\\bskip\\b/.test(label)) {
      vibrate.pass();
    } else if (/(^|[\\s_-])like([\\s_-]|$)/.test(label)) {
      vibrate.like();
    } else if (/\\b(it'?s a match|matched|match success)\\b/.test(label)) {
      vibrate.match();
    }
  }, true);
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
