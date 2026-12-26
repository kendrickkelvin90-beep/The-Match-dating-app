import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.beyondthebinary.match',
  appName: 'The Match',
  webDir: 'www',
  plugins: {
    StatusBar: {
      backgroundColor: '#080808',
      style: 'LIGHT',
      overlaysWebView: false,
    },
    SplashScreen: {
      launchAutoHide: false,
      launchShowDuration: 0,
      launchFadeOutDuration: 180,
      showSpinner: false,
    },
  },
};

export default config;
