import { Browser } from '@capacitor/browser';

const CALLBACK_URL = 'online.beyondthebinarymedia.thematch://login-callback/';
const CALLBACK_SCHEME = 'online.beyondthebinarymedia.thematch:';
const CALLBACK_HOST = 'login-callback';

function showAuthMessage(message, isError = false) {
  const target = document.getElementById('authStatus');
  if (!target) return;
  target.textContent = message;
  target.style.color = isError ? '#ff8da8' : '';
}

function enableGoogleButton() {
  const button = document.getElementById('googleSignIn');
  if (button) button.disabled = false;
}

export function initializeNativeAuth({ db, App }) {
  if (!db?.auth || !App?.addListener) {
    console.error('[The Match] Native authentication was not initialized: Supabase or the Capacitor App plugin is unavailable.');
    return false;
  }

  const auth = db.auth;
  const originalOAuth = auth.signInWithOAuth.bind(auth);
  const originalSignUp = auth.signUp.bind(auth);
  const originalReset = auth.resetPasswordForEmail.bind(auth);

  let googleBrowserPending = false;
  let handlingCallback = false;
  let lastHandledUrl = '';

  // Google OAuth is opened in the system browser, never inside the WebView.
  auth.signInWithOAuth = async ({ provider, options = {} } = {}) => {
    if (provider !== 'google') {
      return originalOAuth({ provider, options });
    }

    try {
      const result = await originalOAuth({
        provider,
        options: {
          ...options,
          redirectTo: CALLBACK_URL,
          skipBrowserRedirect: true
        }
      });

      if (result.error) return result;
      if (!result.data?.url) {
        return {
          ...result,
          error: new Error('Google did not return a sign-in URL. Please try again.')
        };
      }

      googleBrowserPending = true;
      await Browser.open({ url: result.data.url });
      return result;
    } catch (error) {
      googleBrowserPending = false;
      enableGoogleButton();
      showAuthMessage(
        error?.message || 'Could not open Google sign-in. Please try again.',
        true
      );
      return { data: { provider: null, url: null }, error };
    }
  };

  // Preserve all existing signup metadata; only change the native confirmation
  // destination. The website never loads this module.
  auth.signUp = async ({ email, password, options = {} } = {}) => {
    return originalSignUp({
      email,
      password,
      options: {
        ...options,
        emailRedirectTo: CALLBACK_URL
      }
    });
  };

  // Password-recovery links return to the native app on Android.
  auth.resetPasswordForEmail = async (email, options = {}) => {
    return originalReset(email, {
      ...options,
      redirectTo: CALLBACK_URL
    });
  };

  async function handleCallback(rawUrl) {
    if (!rawUrl || rawUrl === lastHandledUrl) return;

    let callback;
    try {
      callback = new URL(rawUrl);
    } catch {
      return;
    }

    if (
      callback.protocol !== CALLBACK_SCHEME ||
      callback.hostname !== CALLBACK_HOST ||
      callback.pathname !== '/'
    ) {
      return;
    }

    lastHandledUrl = rawUrl;
    handlingCallback = true;
    googleBrowserPending = false;

    await Browser.close().catch(() => {});

    const oauthError = callback.searchParams.get('error_description')
      || callback.searchParams.get('error');
    if (oauthError) {
      showAuthMessage(oauthError, true);
      enableGoogleButton();
      handlingCallback = false;
      return;
    }

    const code = callback.searchParams.get('code');
    if (!code) {
      showAuthMessage('The sign-in link was incomplete. Please try again.', true);
      enableGoogleButton();
      handlingCallback = false;
      return;
    }

    try {
      // Capture the auth event emitted by the PKCE exchange so recovery links
      // can keep the existing PASSWORD_RECOVERY screen without a page reload.
      let callbackAuthEvent = null;
      const { data: listenerData } = auth.onAuthStateChange((event) => {
        callbackAuthEvent = event;
      });

      let exchangeResult;
      try {
        exchangeResult = await auth.exchangeCodeForSession(code);
      } finally {
        listenerData?.subscription?.unsubscribe();
      }
      if (exchangeResult.error) throw exchangeResult.error;

      const recoveryType = callback.searchParams.get('type') === 'recovery'
        || callbackAuthEvent === 'PASSWORD_RECOVERY';
      handlingCallback = false;

      // PASSWORD_RECOVERY is already handled by the existing auth-state
      // listener. Reload other callback flows so the app's normal session
      // restoration and device checks run exactly as they do on app launch.
      if (!recoveryType) window.location.reload();
    } catch (error) {
      console.error('Native authentication callback failed:', error);
      showAuthMessage(
        error?.message || 'Sign-in could not be completed. Please try again.',
        true
      );
      enableGoogleButton();
      handlingCallback = false;
    }
  }

  App.addListener('appUrlOpen', ({ url }) => {
    void handleCallback(url);
  }).catch((error) => {
    console.error('Could not register native authentication callback:', error);
  });

  // Capacitor can start the app directly from a deep link without emitting
  // appUrlOpen after the JavaScript bridge has finished loading.
  App.getLaunchUrl().then((launch) => {
    if (launch?.url) void handleCallback(launch.url);
  }).catch((error) => {
    console.warn('Could not read native launch URL:', error);
  });

  Browser.addListener('browserFinished', () => {
    if (!googleBrowserPending || handlingCallback) return;
    googleBrowserPending = false;
    enableGoogleButton();
    showAuthMessage('Google sign-in was closed. You can try again.');
  }).catch((error) => {
    console.warn('Could not register browser close listener:', error);
  });

  return true;
}
