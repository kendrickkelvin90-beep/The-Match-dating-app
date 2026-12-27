import type { CapacitorConfig } from '@capacitor/cli';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

// The public key is safe to ship in the APK. The matching private key must
// remain in the GitHub Actions secret MATCH_LIVE_UPDATE_PRIVATE_KEY.
const liveUpdatePublicKey = readFileSync(
  resolve(process.cwd(), 'keys/live-update-public.pem'),
  'utf8',
).replace(/\r?\n/g, '');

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
    LiveUpdate: {
      publicKey: liveUpdatePublicKey,
      readyTimeout: 30000,
      autoBlockRolledBackBundles: true,
      autoDeleteBundles: false,
      autoUpdateStrategy: 'none',
      httpTimeout: 60000,
    },
  },
};

export default config;
