import fs from "node:fs";
import path from "node:path";

const javaRoot = "android/app/src/main/java/com/beyondthebinary/match";
fs.mkdirSync(javaRoot, { recursive: true });

const source = `package com.beyondthebinary.match;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.Patterns;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "MatchNativeAuth")
public class MatchNativeAuthPlugin extends Plugin {
    private Dialog dialog;
    private EditText emailField;
    private EditText passwordField;
    private EditText confirmField;
    private TextView statusView;
    private TextView titleView;
    private Button submitButton;
    private LinearLayout confirmContainer;
    private WebView captchaView;
    private volatile String captchaToken = "";
    private String mode = "login";
    private int gold = Color.rgb(217, 181, 108);
    private int pink = Color.rgb(255, 60, 121);
    private int muted = Color.rgb(166, 171, 181);

    private int dp(float value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private EditText field(String hint, int inputType, String autofillHint) {
        EditText edit = new EditText(getContext());
        edit.setSingleLine(true);
        edit.setTextSize(16);
        edit.setTextColor(Color.WHITE);
        edit.setHintTextColor(muted);
        edit.setHint(hint);
        edit.setInputType(inputType);
        edit.setPadding(dp(16), dp(13), dp(16), dp(13));
        edit.setBackground(rounded(Color.rgb(24, 24, 27), Color.rgb(77, 66, 48), 14));
        edit.setMinHeight(dp(54));
        if (autofillHint != null) edit.setAutofillHints(autofillHint);
        return edit;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? Color.rgb(20, 19, 17) : Color.WHITE);
        button.setBackground(rounded(primary ? gold : Color.rgb(31, 31, 35),
            primary ? gold : Color.rgb(83, 72, 53), 15));
        button.setMinHeight(dp(54));
        return button;
    }

    private void addGap(LinearLayout parent, int height) {
        android.view.View gap = new android.view.View(getContext());
        parent.addView(gap, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private void updateMode(String nextMode) {
        mode = "signup".equals(nextMode) ? "signup" : "login";
        boolean signup = "signup".equals(mode);
        titleView.setText(signup ? "Create your account" : "Welcome back");
        submitButton.setText(signup ? "Create account" : "Log in");
        confirmContainer.setVisibility(signup ? android.view.View.VISIBLE : android.view.View.GONE);
        if (statusView != null) statusView.setText("");
        if (submitButton != null) submitButton.setEnabled(true);
    }

    @PluginMethod
    public void present(PluginCall call) {
        final String requestedMode = call.getString("mode") == null ? "login" : call.getString("mode");
        getActivity().runOnUiThread(() -> {
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
            mode = "signup".equals(requestedMode) ? "signup" : "login";
            dialog = new Dialog(getActivity());
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout content = new LinearLayout(getContext());
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER_HORIZONTAL);
            content.setPadding(dp(26), dp(26), dp(26), dp(24));
            content.setBackgroundColor(Color.rgb(8, 8, 10));

            ScrollView scroll = new ScrollView(getContext());
            scroll.setFillViewport(true);
            LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT);
            scroll.addView(content);
            dialog.setContentView(scroll);

            TextView brand = text("THE MATCH", 13, gold, true);
            brand.setGravity(Gravity.CENTER);
            brand.setLetterSpacing(0.20f);
            content.addView(brand, new LinearLayout.LayoutParams(-1, dp(30)));
            addGap(content, 22);

            TextView heart = text("♥", 34, pink, true);
            heart.setGravity(Gravity.CENTER);
            content.addView(heart, new LinearLayout.LayoutParams(-1, dp(48)));
            addGap(content, 12);

            titleView = text("", 27, Color.WHITE, true);
            titleView.setGravity(Gravity.CENTER);
            content.addView(titleView, new LinearLayout.LayoutParams(-1, dp(42)));
            TextView subtitle = text("Meaningful connections start here.", 14, muted, false);
            subtitle.setGravity(Gravity.CENTER);
            content.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(30)));
            addGap(content, 28);

            TextView emailLabel = text("EMAIL ADDRESS", 11, gold, true);
            content.addView(emailLabel);
            addGap(content, 7);
            emailField = field("you@example.com",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                "emailAddress");
            content.addView(emailField, new LinearLayout.LayoutParams(-1, dp(56)));
            addGap(content, 18);

            TextView passwordLabel = text("PASSWORD", 11, gold, true);
            content.addView(passwordLabel);
            addGap(content, 7);
            passwordField = field("At least 8 characters",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                "password");
            content.addView(passwordField, new LinearLayout.LayoutParams(-1, dp(56)));
            addGap(content, 14);

            confirmContainer = new LinearLayout(getContext());
            confirmContainer.setOrientation(LinearLayout.VERTICAL);
            TextView confirmLabel = text("CONFIRM PASSWORD", 11, gold, true);
            confirmContainer.addView(confirmLabel);
            addGap(confirmContainer, 7);
            confirmField = field("Re-enter your password",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                "newPassword");
            confirmContainer.addView(confirmField, new LinearLayout.LayoutParams(-1, dp(56)));
            content.addView(confirmContainer, new LinearLayout.LayoutParams(-1, -2));
            addGap(content, 14);

            captchaToken = "";
            captchaView = new WebView(getContext());
            captchaView.setBackgroundColor(Color.rgb(8, 8, 10));
            WebSettings captchaSettings = captchaView.getSettings();
            captchaSettings.setJavaScriptEnabled(true);
            captchaSettings.setDomStorageEnabled(false);
            captchaView.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void onToken(String token) {
                    captchaToken = token == null ? "" : token;
                    getActivity().runOnUiThread(() -> {
                        if (!captchaToken.isEmpty()) setStatusText("Security verification complete.", false);
                    });
                }
                @JavascriptInterface
                public void onError() {
                    captchaToken = "";
                    getActivity().runOnUiThread(() -> setStatusText("Security verification could not load. Check your connection and try again.", true));
                }
            }, "MatchCaptcha");
            String captchaHtml = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" +
                "<style>html,body{margin:0;background:#08080a;color:#a6abb5;font:13px sans-serif;overflow:hidden}#captcha{min-height:65px}</style>" +
                "<script src='https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit' async defer></script></head>" +
                "<body><div id='captcha'></div><script>window.matchTurnstileWidget=null;" +
                "function mount(){if(!window.turnstile)return;try{window.matchTurnstileWidget=window.turnstile.render('#captcha'," +
                "{sitekey:'0x4AAAAAAHB2dGDzxnm-9iPW',theme:'dark',callback:function(token){MatchCaptcha.onToken(token)}," +
                "'expired-callback':function(){MatchCaptcha.onError()},'error-callback':function(){MatchCaptcha.onError()}})}catch(e){MatchCaptcha.onError()}}" +
                "var timer=setInterval(function(){if(window.turnstile){clearInterval(timer);mount()}},150);setTimeout(function(){clearInterval(timer);if(!window.turnstile)MatchCaptcha.onError()},12000);" +
                "</script></body></html>";
            captchaView.loadDataWithBaseURL("https://match.beyondthebinarymedia.online/", captchaHtml, "text/html", "UTF-8", null);
            content.addView(captchaView, new LinearLayout.LayoutParams(-1, dp(82)));
            addGap(content, 10);

            statusView = text("", 13, pink, false);
            statusView.setGravity(Gravity.CENTER);
            content.addView(statusView, new LinearLayout.LayoutParams(-1, -2));
            addGap(content, 8);

            submitButton = button("Log in", true);
            content.addView(submitButton, new LinearLayout.LayoutParams(-1, dp(56)));
            addGap(content, 12);

            Button googleButton = button("Continue with Google", false);
            content.addView(googleButton, new LinearLayout.LayoutParams(-1, dp(54)));
            addGap(content, 12);

            Button forgotButton = button("Forgot password?", false);
            content.addView(forgotButton, new LinearLayout.LayoutParams(-1, dp(48)));
            addGap(content, 8);

            Button switchButton = button("New here? Create an account", false);
            content.addView(switchButton, new LinearLayout.LayoutParams(-1, dp(48)));
            addGap(content, 14);

            Button backButton = button("Back", false);
            content.addView(backButton, new LinearLayout.LayoutParams(-1, dp(48)));

            submitButton.setOnClickListener(v -> {
                String email = emailField.getText().toString().trim();
                String password = passwordField.getText().toString();
                String confirmation = confirmField.getText().toString();
                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    setStatusText("Enter a valid email address.", true);
                    emailField.requestFocus();
                    return;
                }
                if (password.length() < 8) {
                    setStatusText("Your password must be at least 8 characters.", true);
                    passwordField.requestFocus();
                    return;
                }
                if ("signup".equals(mode) && !password.equals(confirmation)) {
                    setStatusText("Your passwords do not match.", true);
                    confirmField.requestFocus();
                    return;
                }
                if (captchaToken == null || captchaToken.isEmpty()) {
                    setStatusText("Please complete the security verification.", true);
                    return;
                }
                JSObject data = new JSObject();
                data.put("mode", mode);
                data.put("email", email);
                data.put("password", password);
                data.put("confirmPassword", confirmation);
                data.put("captchaToken", captchaToken);
                captchaToken = "";
                notifyListeners("submit", data);
                setStatusText("Please wait…", false);
                submitButton.setEnabled(false);
            });
            googleButton.setOnClickListener(v -> {
                notifyListeners("google", new JSObject());
                dismissDialog();
            });
            forgotButton.setOnClickListener(v -> {
                if ("signup".equals(mode)) {
                    updateMode("login");
                    return;
                }
                notifyListeners("forgot", new JSObject());
                dismissDialog();
            });
            switchButton.setText("signup".equals(mode) ? "Already registered? Log in" : "New here? Create an account");
            switchButton.setOnClickListener(v -> {
                updateMode("signup".equals(mode) ? "login" : "signup");
                switchButton.setText("signup".equals(mode) ? "Already registered? Log in" : "New here? Create an account");
            });
            backButton.setOnClickListener(v -> {
                notifyListeners("cancel", new JSObject());
                dismissDialog();
            });
            dialog.setOnCancelListener(d -> notifyListeners("cancel", new JSObject()));
            dialog.setCancelable(true);
            dialog.show();
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                window.setStatusBarColor(Color.rgb(8, 8, 10));
                window.setNavigationBarColor(Color.rgb(8, 8, 10));
            }
            updateMode(mode);
            call.resolve();
        });
    }

    private void setStatusText(String message, boolean error) {
        if (statusView != null) {
            statusView.setText(message == null ? "" : message);
            statusView.setTextColor(error ? pink : gold);
        }
    }

    @PluginMethod
    public void setStatus(PluginCall call) {
        final String message = call.getString("message") == null ? "" : call.getString("message");
        final boolean error = Boolean.TRUE.equals(call.getBoolean("error"));
        final boolean loading = Boolean.TRUE.equals(call.getBoolean("loading"));
        getActivity().runOnUiThread(() -> {
            setStatusText(message, error);
            if (submitButton != null) submitButton.setEnabled(!loading);
            if (!loading && captchaView != null) {
                captchaView.post(() -> captchaView.evaluateJavascript(
                    "try{if(window.turnstile&&window.matchTurnstileWidget!==null)window.turnstile.reset(window.matchTurnstileWidget)}catch(e){}",
                    null
                ));
            }
        });
        call.resolve();
    }

    @PluginMethod
    public void close(PluginCall call) {
        getActivity().runOnUiThread(this::dismissDialog);
        call.resolve();
    }

    private void dismissDialog() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }
}
`;

fs.writeFileSync(path.join(javaRoot, "MatchNativeAuthPlugin.java"), source);

const activityPath = path.join(javaRoot, "MainActivity.java");
if (!fs.existsSync(activityPath)) throw new Error("MainActivity.java was not generated by Capacitor.");
let activity = fs.readFileSync(activityPath, "utf8");
if (!activity.includes("MatchNativeAuthPlugin")) {
  activity = activity.replace(
    "import com.getcapacitor.BridgeActivity;",
    "import com.getcapacitor.BridgeActivity;\nimport com.beyondthebinary.match.MatchNativeAuthPlugin;"
  );
  const marker = "super.onCreate(savedInstanceState);";
  if (!activity.includes(marker)) throw new Error("MainActivity onCreate marker not found.");
  activity = activity.replace(marker, "registerPlugin(MatchNativeAuthPlugin.class);\n        " + marker);
}
fs.writeFileSync(activityPath, activity);
console.log("Prepared native Android login and signup screen plugin.");
