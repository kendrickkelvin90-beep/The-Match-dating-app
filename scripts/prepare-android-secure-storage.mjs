import fs from "node:fs";
import path from "node:path";

const javaRoot = "android/app/src/main/java/com/beyondthebinary/match";
fs.mkdirSync(javaRoot, { recursive: true });

const plugin = `package com.beyondthebinary.match;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

@CapacitorPlugin(name = "MatchSecureStorage")
public class MatchSecureStoragePlugin extends Plugin {
    private static final String PREFS = "match_keystore_encrypted_storage";
    private static final String KEY_ALIAS = "the_match_auth_storage_key_v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private SharedPreferences prefs() {
        return getContext().getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }
        KeyGenerator generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        );
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build();
        generator.init(spec);
        return generator.generateKey();
    }

    private String encrypt(String plainText) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        ByteBuffer payload = ByteBuffer.allocate(iv.length + encrypted.length);
        payload.put(iv);
        payload.put(encrypted);
        return Base64.encodeToString(payload.array(), Base64.NO_WRAP);
    }

    private String decrypt(String encoded) throws Exception {
        byte[] payload = Base64.decode(encoded, Base64.NO_WRAP);
        if (payload.length <= IV_BYTES) throw new IllegalArgumentException("Stored session data is invalid.");
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        byte[] iv = new byte[IV_BYTES];
        buffer.get(iv);
        byte[] encrypted = new byte[buffer.remaining()];
        buffer.get(encrypted);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(TAG_BITS, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }

    private String requireKey(PluginCall call) {
        String key = call.getString("key");
        if (key == null || key.trim().isEmpty()) {
            call.reject("A storage key is required.");
            return null;
        }
        return key;
    }

    @PluginMethod
    public void get(PluginCall call) {
        String key = requireKey(call);
        if (key == null) return;
        try {
            String stored = prefs().getString(key, null);
            JSObject result = new JSObject();
            result.put("value", stored == null ? JSONObject.NULL : decrypt(stored));
            call.resolve(result);
        } catch (Exception error) {
            prefs().edit().remove(key).commit();
            call.reject("Secure session storage could not be read.", error);
        }
    }

    @PluginMethod
    public void set(PluginCall call) {
        String key = requireKey(call);
        if (key == null) return;
        String value = call.getString("value");
        if (value == null) {
            call.reject("A storage value is required.");
            return;
        }
        try {
            boolean saved = prefs().edit().putString(key, encrypt(value)).commit();
            if (!saved) throw new IllegalStateException("Secure storage write was not committed.");
            call.resolve();
        } catch (Exception error) {
            call.reject("Secure session storage could not be written.", error);
        }
    }

    @PluginMethod
    public void setTheme(PluginCall call) {
        String theme = call.getString("theme");
        if (theme == null) theme = "system";
        if (!"light".equals(theme) && !"dark".equals(theme)) theme = "system";
        getContext().getSharedPreferences("match_app_preferences", android.content.Context.MODE_PRIVATE)
            .edit().putString("theme_preference", theme).commit();
        call.resolve();
    }

    @PluginMethod
    public void remove(PluginCall call) {
        String key = requireKey(call);
        if (key == null) return;
        if (!prefs().edit().remove(key).commit()) {
            call.reject("Secure session storage could not be cleared.");
            return;
        }
        call.resolve();
    }

    @PluginMethod
    public void setLaunchTheme(PluginCall call) {
        String theme = call.getString("theme");
        if (!"system".equals(theme) && !"light".equals(theme) && !"dark".equals(theme)) {
            call.reject("The launch theme must be system, light, or dark.");
            return;
        }
        boolean saved = getContext()
            .getSharedPreferences("match_app_preferences", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("theme_preference", theme)
            .commit();
        if (!saved) {
            call.reject("The launch theme preference could not be saved.");
            return;
        }
        call.resolve();
    }
}
`;
fs.writeFileSync(path.join(javaRoot, "MatchSecureStoragePlugin.java"), plugin);

const activityPath = path.join(javaRoot, "MainActivity.java");
if (!fs.existsSync(activityPath)) throw new Error("MainActivity.java was not generated by the existing Android preparation step.");
let activity = fs.readFileSync(activityPath, "utf8");
if (!activity.includes("MatchSecureStoragePlugin")) {
  activity = activity.replace(
    "import com.getcapacitor.BridgeActivity;",
    "import com.getcapacitor.BridgeActivity;\nimport com.beyondthebinary.match.MatchSecureStoragePlugin;"
  );
  activity = activity.replace(
    "super.onCreate(savedInstanceState);",
    "applySavedLaunchTheme();\n        registerPlugin(MatchSecureStoragePlugin.class);\n        super.onCreate(savedInstanceState);"
  );
}
if (!activity.includes("private void applySavedLaunchTheme()")) {
  const launchThemeMethod = `
    private void applySavedLaunchTheme() {
        String preference = getSharedPreferences("match_app_preferences", MODE_PRIVATE)
            .getString("theme_preference", "system");
        if ("light".equals(preference)) {
            setTheme(R.style.AppTheme_NoActionBarLaunchLight);
        } else if ("dark".equals(preference)) {
            setTheme(R.style.AppTheme_NoActionBarLaunchDark);
        }
    }

`;
  activity = activity.replace(
    "public class MainActivity extends BridgeActivity {",
    "public class MainActivity extends BridgeActivity {\n" + launchThemeMethod
  );
  if (!activity.includes("applySavedLaunchTheme();")) {
    activity = activity.replace("super.onCreate(savedInstanceState);", "applySavedLaunchTheme();\n        super.onCreate(savedInstanceState);");
  }
}
fs.writeFileSync(activityPath, activity);

const resRoot = "android/app/src/main/res";
const drawable = path.join(resRoot, "drawable");
const drawableNight = path.join(resRoot, "drawable-night");
const values = path.join(resRoot, "values");
const valuesNight = path.join(resRoot, "values-night");
for (const dir of [drawable, drawableNight, values, valuesNight]) fs.mkdirSync(dir, { recursive: true });

const logo = (fill) => `<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="${fill}"
        android:pathData="M18,82 L18,26 L54,61 L90,26 L90,82 L76,82 L76,55 L54,76 L32,55 L32,82 Z" />
</vector>
`;
fs.writeFileSync(path.join(drawable, "splash_logo.xml"), logo("#171717"));
fs.writeFileSync(path.join(drawableNight, "splash_logo.xml"), logo("#FFFFFF"));
fs.writeFileSync(path.join(drawable, "splash_logo_light.xml"), logo("#171717"));
fs.writeFileSync(path.join(drawable, "splash_logo_dark.xml"), logo("#FFFFFF"));
fs.writeFileSync(path.join(values, "match_splash_colors.xml"),
  `<?xml version="1.0" encoding="utf-8"?>\n<resources><color name="match_splash_background">#FFFFFF</color></resources>\n`);
fs.writeFileSync(path.join(valuesNight, "match_splash_colors.xml"),
  `<?xml version="1.0" encoding="utf-8"?>\n<resources><color name="match_splash_background">#080808</color></resources>\n`);

const stylesPath = path.join(values, "styles.xml");
if (!fs.existsSync(stylesPath)) throw new Error("Capacitor styles.xml was not generated.");
let styles = fs.readFileSync(stylesPath, "utf8");
const splashItems = `
        <item name="windowSplashScreenBackground">@color/match_splash_background</item>
        <item name="windowSplashScreenAnimatedIcon">@drawable/splash_logo</item>
        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>`;
const stylePattern = /<style\s+name=["']AppTheme\.NoActionBarLaunch["'][^>]*>[\s\S]*?<\/style>/;
if (stylePattern.test(styles)) {
  styles = styles.replace(stylePattern, (block) => {
    const opening = block.match(/<style\s+name=["']AppTheme\.NoActionBarLaunch["'][^>]*>/)[0]
      .replace(/parent=["'][^"']*["']/, 'parent="Theme.SplashScreen"')

    const body = block.slice(block.indexOf(">") + 1, block.lastIndexOf("</style>"))
      .replace(/<item\s+name=["'](?:windowSplashScreenBackground|windowSplashScreenAnimatedIcon|postSplashScreenTheme|android:background)["'][^>]*>[\s\S]*?<\/item>/g, "");
    return opening + splashItems + body + "</style>";
  });
} else {
  styles = styles.replace("</resources>", `    <style name="AppTheme.NoActionBarLaunch" parent="Theme.SplashScreen">${splashItems}\n    </style>\n</resources>`);
}
const launchVariants = `
    <style name="AppTheme.NoActionBarLaunchLight" parent="Theme.SplashScreen">
        <item name="windowSplashScreenBackground">#FFFFFF</item>
        <item name="windowSplashScreenAnimatedIcon">@drawable/splash_logo_light</item>
        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>
    </style>
    <style name="AppTheme.NoActionBarLaunchDark" parent="Theme.SplashScreen">
        <item name="windowSplashScreenBackground">#080808</item>
        <item name="windowSplashScreenAnimatedIcon">@drawable/splash_logo_dark</item>
        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>
    </style>
`;
if (!styles.includes("AppTheme.NoActionBarLaunchLight")) {
  styles = styles.replace("</resources>", launchVariants + "\n</resources>");
}
fs.writeFileSync(stylesPath, styles);

const splashVector = (fill) => '<?xml version="1.0" encoding="utf-8"?>\n' +
  '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n' +
  '    <path android:fillColor="' + fill + '" android:pathData="M18,82 L18,26 L54,61 L90,26 L90,82 L76,82 L76,55 L54,76 L32,55 L32,82 Z" />\n' +
  '</vector>\n';
fs.writeFileSync(path.join(drawable, "match_splash_logo_light.xml"), splashVector("#171717"));
fs.writeFileSync(path.join(drawable, "match_splash_logo_dark.xml"), splashVector("#FFFFFF"));

const splashStyles = '    <style name="MatchSplashLight" parent="Theme.SplashScreen">\n' +
  '        <item name="windowSplashScreenBackground">#FFFFFF</item>\n' +
  '        <item name="windowSplashScreenAnimatedIcon">@drawable/match_splash_logo_light</item>\n' +
  '        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>\n' +
  '    </style>\n' +
  '    <style name="MatchSplashDark" parent="Theme.SplashScreen">\n' +
  '        <item name="windowSplashScreenBackground">#080808</item>\n' +
  '        <item name="windowSplashScreenAnimatedIcon">@drawable/match_splash_logo_dark</item>\n' +
  '        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>\n' +
  '    </style>\n';
if (!styles.includes('name="MatchSplashLight"')) {
  styles = styles.replace("</resources>", splashStyles + "</resources>");
}
fs.writeFileSync(stylesPath, styles);

const mainActivityMarker = '        registerPlugin(MatchSecureStoragePlugin.class);\n        super.onCreate(savedInstanceState);';
const mainActivityTheme = '        String savedTheme = getSharedPreferences("match_app_preferences", MODE_PRIVATE).getString("theme_preference", "system");\n' +
  '        boolean systemNight = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;\n' +
  '        boolean lightTheme = "light".equals(savedTheme) || ("system".equals(savedTheme) && !systemNight);\n' +
  '        setTheme(lightTheme ? R.style.MatchSplashLight : R.style.MatchSplashDark);\n' +
  mainActivityMarker;
if (activity.includes(mainActivityMarker)) {
  activity = activity.replace(mainActivityMarker, mainActivityTheme);
} else if (!activity.includes("setTheme(lightTheme ? R.style.MatchSplashLight : R.style.MatchSplashDark);")) {
  throw new Error("Registered MainActivity marker missing; refusing to overwrite an unknown launcher implementation.");
}
fs.writeFileSync(activityPath, activity);
console.log("Prepared Android Keystore-backed Supabase session storage and saved-choice-aware Android 12 splash.");
