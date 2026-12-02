import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'online.beyondthebinarymedia.thematch',
  appName: 'The Match',
  webDir: 'www',
  android: {
    // Keep the existing static website bundled locally in the Android WebView.
    // No remote server.url override: the app remains independent of the PWA install.
  },
  plugins: {
    StatusBar: {
      backgroundColor: '#080808',
      style: 'LIGHT',
      overlaysWebView: false
    },
    SplashScreen: {
      launchShowDuration: 1200,
      launchAutoHide: true,
      backgroundColor: '#080808',
      androidSplashResourceName: 'splash',
      androidScaleType: 'CENTER_CROP',
      showSpinner: false,
      splashFullScreen: true,
      splashImmersive: true
    }
  }
};

export default config;
