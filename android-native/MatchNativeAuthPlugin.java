package com.beyondthebinary.match;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import androidx.compose.ui.platform.ComposeView;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.CredentialManagerCallback;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.concurrent.Executor;

@CapacitorPlugin(name = "MatchNativeAuth")
public class MatchNativeAuthPlugin extends Plugin {
    private ComposeView overlay;
    private MatchNativeAuthState uiState;
    private boolean nativeBootCompleted = false;

    @Override
    public void load() {
        super.load();
        // A signed-out install has no encrypted Supabase session key. Show native
        // Welcome immediately while the existing bundled WebView continues loading.
        android.content.SharedPreferences encryptedSessions = getContext()
            .getSharedPreferences("match_keystore_encrypted_storage", android.content.Context.MODE_PRIVATE);
        boolean hasEncryptedSession = false;
        for (String storedKey : encryptedSessions.getAll().keySet()) {
            if (storedKey.endsWith("-auth-token")) {
                hasEncryptedSession = true;
                break;
            }
        }
        if (hasEncryptedSession) return;
        getActivity().runOnUiThread(() -> {
            if (nativeBootCompleted) return;
            nativeBootCompleted = true;
            showOverlay("welcome");
            if (overlay != null) {
                overlay.post(() -> {
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).completeNativeBoot(false);
                    }
                });
            } else if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).completeNativeBoot(false);
            }
        });
    }

    @PluginMethod
    public void present(PluginCall call) {
        String requestedMode = call.getString("mode", "welcome");
        getActivity().runOnUiThread(() -> {
            showOverlay(requestedMode);
            call.resolve();
        });
    }

    @PluginMethod
    public void completeBoot(PluginCall call) {
        boolean signedIn = Boolean.TRUE.equals(call.getBoolean("signedIn"));
        android.util.Log.i("MatchLaunchTiming", "route_decision_elapsed_ms=" +
            (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) +
            " signed_in=" + signedIn);
        JSObject timings = call.getObject("timings");
        if (timings != null) {
            String[] timingKeys = {
                "bridge_ready_ms", "page_load_ms", "session_restore_start_ms",
                "session_restore_complete_ms", "session_restore_duration_ms", "route_decision_ms"
            };
            for (String key : timingKeys) {
                if (timings.has(key)) {
                    android.util.Log.i("MatchLaunchTiming", key + "=" + timings.optDouble(key, -1));
                }
            }
        }
        getActivity().runOnUiThread(() -> {
            if (!nativeBootCompleted) {
                nativeBootCompleted = true;
                if (signedIn) {
                    removeOverlay();
                    revealWebView();
                } else {
                    showOverlay("welcome");
                    if (overlay != null) {
                        overlay.post(() -> {
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).completeNativeBoot(false);
                            }
                        });
                    } else if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).completeNativeBoot(false);
                    }
                }
            } else if (signedIn) {
                removeOverlay();
                revealWebView();
            }
            call.resolve();
        });
    }

    private void showOverlay(String requestedMode) {
        removeOverlay();
        uiState = new MatchNativeAuthState();
        uiState.setMode(requestedMode);
        uiState.setBiometricEnabled(getContext()
            .getSharedPreferences("match_app_preferences", android.content.Context.MODE_PRIVATE)
            .getBoolean("biometric_unlock_enabled", false));
        overlay = new ComposeView(getContext());
        MatchNativeAuthCallbacks callbacks = new MatchNativeAuthCallbacks() {
            @Override public void onSubmit(Bundle payload) {
                notifyListeners("submit", bundleToJson(payload));
            }
            @Override public void onGoogle() { startGoogleCredentialFlow(); }
            @Override public void onForgot() { notifyListeners("forgot", new JSObject()); }
            @Override public void onCancel() {
                if (uiState != null) {
                    uiState.setStatus("");
                    uiState.setError(false);
                    uiState.setLoading(false);
                    uiState.setMode("welcome");
                }
                notifyListeners("cancel", new JSObject());
            }
            @Override public void onBiometricPreferenceChanged(boolean enabled) {
                getContext().getSharedPreferences("match_app_preferences", android.content.Context.MODE_PRIVATE)
                    .edit().putBoolean("biometric_unlock_enabled", enabled).apply();
                if (uiState != null) uiState.setBiometricEnabled(enabled);
            }
        };
        MatchNativeAuthComposeHost.attach(overlay, uiState, callbacks);
        getActivity().addContentView(overlay, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    @PluginMethod
    public void setStatus(PluginCall call) {
        String message = call.getString("message", "");
        boolean error = Boolean.TRUE.equals(call.getBoolean("error"));
        boolean loading = Boolean.TRUE.equals(call.getBoolean("loading"));
        getActivity().runOnUiThread(() -> {
            if (uiState != null) {
                uiState.setStatus(message);
                uiState.setError(error);
                uiState.setLoading(loading);
            }
            call.resolve();
        });
    }

    @PluginMethod
    public void close(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            removeOverlay();
            if (nativeBootCompleted) revealWebView();
            call.resolve();
        });
    }

    private void revealWebView() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).revealNativeWebContent();
        } else if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().setVisibility(View.VISIBLE);
        }
    }

    private void removeOverlay() {
        if (overlay != null) {
            ViewGroup parent = (ViewGroup) overlay.getParent();
            if (parent != null) parent.removeView(overlay);
            overlay = null;
        }
        uiState = null;
    }

    private JSObject bundleToJson(Bundle bundle) {
        JSObject json = new JSObject();
        for (String key : bundle.keySet()) {
            Object value = bundle.get(key);
            if (value instanceof Bundle) json.put(key, bundleToJson((Bundle) value));
            else json.put(key, value);
        }
        return json;
    }

    private void startGoogleCredentialFlow() {
        if (uiState != null) {
            uiState.setStatus("");
            uiState.setLoading(true);
        }
        try {
            String serverClientId = getContext().getString(R.string.default_web_client_id);
            GetGoogleIdOption googleOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(false)
                .build();
            GetCredentialRequest request = new GetCredentialRequest.Builder().addCredentialOption(googleOption).build();
            CredentialManager manager = CredentialManager.create(getContext());
            Executor executor = getActivity().getMainExecutor();
            manager.getCredentialAsync(getActivity(), request, null, executor,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override public void onResult(GetCredentialResponse response) {
                        Credential credential = response.getCredential();
                        if (credential instanceof CustomCredential &&
                            GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                            try {
                                GoogleIdTokenCredential google = GoogleIdTokenCredential.createFrom(
                                    ((CustomCredential) credential).getData());
                                JSObject token = new JSObject();
                                token.put("idToken", google.getIdToken());
                                notifyListeners("googleToken", token);
                                if (uiState != null) {
                                    uiState.setLoading(false);
                                    uiState.setStatus("Verifying your Google account…");
                                }
                            } catch (Exception error) { showGoogleError(); }
                        } else showGoogleError();
                    }
                    @Override public void onError(GetCredentialException error) { showGoogleError(); }
                });
        } catch (Exception error) { showGoogleError(); }
    }

    private void showGoogleError() {
        if (uiState != null) {
            uiState.setLoading(false);
            uiState.setError(true);
            uiState.setStatus("Google sign-in could not be completed. Check your connection and try again.");
        }
    }
}
