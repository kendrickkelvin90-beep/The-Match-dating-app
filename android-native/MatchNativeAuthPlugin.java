package com.beyondthebinary.match;

import android.os.Bundle;
import android.view.ViewGroup;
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
import org.json.JSONException;
import java.util.concurrent.Executor;

@CapacitorPlugin(name = "MatchNativeAuth")
public class MatchNativeAuthPlugin extends Plugin {
    private ComposeView overlay;
    private MatchNativeAuthState uiState;

    @PluginMethod
    public void present(PluginCall call) {
        String requestedMode = call.getString("mode", "welcome");
        getActivity().runOnUiThread(() -> {
            removeOverlay();
            uiState = new MatchNativeAuthState();
            uiState.setMode(requestedMode);
            uiState.setBiometricEnabled(getContext()
                .getSharedPreferences("match_app_preferences", android.content.Context.MODE_PRIVATE)
                .getBoolean("biometric_unlock_enabled", false));

            overlay = new ComposeView(getContext());
            MatchNativeAuthCallbacks callbacks = new MatchNativeAuthCallbacks() {
                @Override
                public void onSubmit(Bundle payload) {
                    notifyListeners("submit", bundleToJson(payload));
                }

                @Override
                public void onGoogle() {
                    startGoogleCredentialFlow();
                }

                @Override
                public void onForgot() {
                    notifyListeners("forgot", new JSObject());
                }

                @Override
                public void onCancel() {
                    notifyListeners("cancel", new JSObject());
                    removeOverlay();
                }

                @Override
                public void onBiometricPreferenceChanged(boolean enabled) {
                    getContext().getSharedPreferences("match_app_preferences", android.content.Context.MODE_PRIVATE)
                        .edit().putBoolean("biometric_unlock_enabled", enabled).apply();
                    if (uiState != null) uiState.setBiometricEnabled(enabled);
                }
            };
            MatchNativeAuthComposeHost.attach(overlay, uiState, callbacks);
            getActivity().addContentView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ));
            call.resolve();
        });
    }

    @PluginMethod
    public void setStatus(PluginCall call) {
        String message = call.getString("message", "");
        boolean error = Boolean.TRUE.equals(call.getBoolean("error"));
        boolean loading = Boolean.TRUE.equals(call.getBoolean("loading"));
        getActivity().runOnUiThread(() -> {
            if (uiState != null) {
                uiState.setStatus(message);
                uiState.setIsError(error);
                uiState.setLoading(loading);
            }
            call.resolve();
        });
    }

    @PluginMethod
    public void close(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            removeOverlay();
            call.resolve();
        });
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
            try {
                if (value instanceof Bundle) {
                    json.put(key, bundleToJson((Bundle) value));
                } else {
                    json.put(key, value);
                }
            } catch (JSONException ignored) {
                // The payload is assembled locally from known primitive fields.
            }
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
            GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build();
            CredentialManager manager = CredentialManager.create(getContext());
            Executor executor = getActivity().getMainExecutor();
            manager.getCredentialAsync(
                getActivity(),
                request,
                null,
                executor,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        Credential credential = response.getCredential();
                        if (credential instanceof CustomCredential &&
                            GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                            try {
                                GoogleIdTokenCredential google = GoogleIdTokenCredential.createFrom(
                                    ((CustomCredential) credential).getData()
                                );
                                JSObject token = new JSObject();
                                token.put("idToken", google.getIdToken());
                                notifyListeners("googleToken", token);
                                if (uiState != null) {
                                    uiState.setLoading(false);
                                    uiState.setStatus("Verifying your Google account…");
                                }
                            } catch (Exception error) {
                                showGoogleError();
                            }
                        } else {
                            showGoogleError();
                        }
                    }

                    @Override
                    public void onError(GetCredentialException error) {
                        showGoogleError();
                    }
                }
            );
        } catch (Exception error) {
            showGoogleError();
        }
    }

    private void showGoogleError() {
        if (uiState != null) {
            uiState.setLoading(false);
            uiState.setIsError(true);
            uiState.setStatus("Google sign-in could not be completed. Check your connection and try again.");
        }
    }
}
