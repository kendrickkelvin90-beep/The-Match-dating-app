import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  // Provisional development ID. Confirm the permanent store ID before publishing.
  appId: 'online.beyondthebinarymedia.thematch.dev',
  appName: 'The Match',
  webDir: 'www',
  backgroundColor: '#10070c',
  ios: {
    contentInset: 'automatic',
  },
  plugins: {
    SplashScreen: {
      launchShowDuration: 0,
      backgroundColor: '#10070c',
    },
  },
};

export default config;
