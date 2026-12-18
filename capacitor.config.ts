import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.beyondthebinary.match',
  appName: 'Match',
  webDir: 'www',
  server: {
    url: 'https://match.beyondthebinarymedia.online',
    cleartext: false,
  },
  plugins: {
    StatusBar: {
      backgroundColor: '#080808',
      style: 'LIGHT',
      overlaysWebView: false,
    },
    SplashScreen: {
      launchAutoHide: true,
      backgroundColor: '#080808',
      showSpinner: false,
    },
  },
};

export default config;
