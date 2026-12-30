package com.beyondthebinary.match;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import androidx.compose.ui.platform.ComposeView;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException;
import androidx.credentials.CredentialManagerCallback;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.concurrent.Executor;
import android.util.Log;

@CapacitorPlugin(name = "MatchNativeAuth")
public class MatchNativeAuthPlugin extends Plugin {
    private ComposeView overlay;
    private MatchNativeAuthState uiState;
    private boolean nativeBootCompleted = false;
    private int previousSoftInputMode = -1;
    private Bundle lastAuthPayload;
    private boolean lastGoogleFlow = false;
    private long googleFlowStartedAtMs = 0L;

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
        String initialEmail = call.getString("email", "");
        getActivity().runOnUiThread(() -> {
            showOverlay(requestedMode, initialEmail);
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
        showOverlay(requestedMode, "");
    }

    private void showOverlay(String requestedMode, String initialEmail) {
        removeOverlay();
        // Compose must receive IME insets and resize its available viewport instead
        // of allowing the system keyboard to pan the entire native auth screen away.
        if (previousSoftInputMode == -1 && getActivity() != null) {
            previousSoftInputMode = getActivity().getWindow().getAttributes().softInputMode;
        }
        if (getActivity() != null) {
            getActivity().getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            );
        }
        uiState = new MatchNativeAuthState();
        uiState.setEmail(initialEmail);
        uiState.setMode(requestedMode);
        overlay = new ComposeView(getContext());
        MatchNativeAuthCallbacks callbacks = new MatchNativeAuthCallbacks() {
            @Override public void onSubmit(Bundle payload) {
                lastAuthPayload = new Bundle(payload);
                lastGoogleFlow = false;
                String mode = payload.getString("mode", "login");
                String email = payload.getString("email", "");
                String password = payload.getString("password", "");
                Log.i("MatchNativeAuth",
                    "submit_emitted mode=" + mode +
                    " email_present=" + (!email.trim().isEmpty()) +
                    " password_present=" + (!password.isEmpty()) +
                    " elapsed_ms=" + android.os.SystemClock.elapsedRealtime());
                notifyListeners("submit", bundleToJson(payload), true);
            }
            @Override public void onGoogle() { lastGoogleFlow = true; startGoogleCredentialFlow(); }
            @Override public void onFacebook() { notifyListeners("facebook", new JSObject(), true); }
            @Override public void onForgot() { notifyListeners("forgot", new JSObject(), true); }
            @Override public void onDiagnostics() {
                if ((getContext().getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
                if (uiState != null) {
                    uiState.setMode("diagnostics");
                    uiState.setStatus("");
                    uiState.setError(false);
                    uiState.setLoading(false);
                }
                notifyListeners("diagnostics", new JSObject());
            }
            @Override public void onRetry() {
                if (lastGoogleFlow) {
                    startGoogleCredentialFlow();
                } else if (lastAuthPayload != null) {
                    notifyListeners("retry", bundleToJson(lastAuthPayload));
                } else {
                    showGoogleError("There is no previous request to retry. Please start again.");
                }
            }
            @Override public void onCancel() {
                if (uiState != null) {
                    uiState.setStatus("");
                    uiState.setError(false);
                    uiState.setLoading(false);
                    uiState.setMode("welcome");
                }
                notifyListeners("cancel", new JSObject(), true);
            }
        };
        MatchNativeAuthComposeHost.attach(overlay, uiState, callbacks);
        getActivity().addContentView(overlay, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    @PluginMethod
    public void openExternal(PluginCall call) {
        String rawUrl = call.getString("url", "");
        try {
            android.net.Uri uri = android.net.Uri.parse(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme()) ||
                !"rxbdmgzmwhjnkcclyrcq.supabase.co".equalsIgnoreCase(uri.getHost())) {
                call.reject("The sign-in address is not an approved authentication URL.");
                return;
            }
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW, uri);
            intent.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
            getActivity().startActivity(intent);
            call.resolve();
        } catch (Exception error) {
            call.reject("Could not open the secure Facebook sign-in page.", error);
        }
    }
    @PluginMethod
    public void setStatus(PluginCall call) {
        String message = call.getString("message", "");
        boolean error = Boolean.TRUE.equals(call.getBoolean("error"));
        boolean loading = Boolean.TRUE.equals(call.getBoolean("loading"));
        boolean preserveMessage = Boolean.TRUE.equals(call.getBoolean("preserveMessage"));
        getActivity().runOnUiThread(() -> {
            if (uiState != null) {
                if (!preserveMessage) {
                    uiState.setStatus(message);
                    uiState.setError(error);
                }
                uiState.setLoading(loading);
            }
            call.resolve();
        });
    }

    @PluginMethod
    public void setDiagnostics(PluginCall call) {
        String details = call.getString("details", "No diagnostic details are available yet.");
        getActivity().runOnUiThread(() -> {
            if (uiState != null) uiState.setDiagnostics(details);
            call.resolve();
        });
    }

    @PluginMethod
    public void getInternetStatus(PluginCall call) {
        boolean available = false;
        try {
            ConnectivityManager manager = (ConnectivityManager) getContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            Network network = manager == null ? null : manager.getActiveNetwork();
            NetworkCapabilities capabilities = network == null || manager == null ? null : manager.getNetworkCapabilities(network);
            available = capabilities != null && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception ignored) { }
        JSObject result = new JSObject();
        result.put("internetAvailable", available);
        call.resolve(result);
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
        // Restore the host activity's original keyboard policy after the native
        // authentication overlay closes; the website keeps its own behavior.
        if (previousSoftInputMode != -1 && getActivity() != null) {
            getActivity().getWindow().setSoftInputMode(previousSoftInputMode);
            previousSoftInputMode = -1;
        }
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
        googleFlowStartedAtMs = android.os.SystemClock.elapsedRealtime();
        if (uiState != null) {
            uiState.setStatus("Verifying your Google account...");
            uiState.setError(false);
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
            final boolean[] completed = { false };
            final android.os.Handler timeoutHandler = new android.os.Handler(android.os.Looper.getMainLooper());
            final Runnable timeout = () -> {
                if (!completed[0]) {
                    completed[0] = true;
                    showGoogleError("Google sign-in timed out after 15 seconds. Check your connection and retry.");
                }
            };
            timeoutHandler.postDelayed(timeout, 15000);
            requestGoogleCredential(manager, request, serverClientId, false, completed, timeoutHandler, timeout, executor);
        } catch (Exception error) {
            logGoogleFailure("Could not start Credential Manager", error);
            showGoogleError(googleCredentialErrorMessage(error) + "\n" + error.getClass().getSimpleName() + ": " + (error.getMessage() == null ? "No additional message" : error.getMessage()));
        }
    }

    // GetGoogleIdOption is the quiet sign-in path. When it reports no available
    // credential, explicitly invoke Google's sign-in option so the account chooser
    // can be shown instead of failing with "No credentials available".
    private void requestGoogleCredential(
        CredentialManager manager,
        GetCredentialRequest request,
        String serverClientId,
        boolean explicitGoogleFallback,
        boolean[] completed,
        android.os.Handler timeoutHandler,
        Runnable timeout,
        Executor executor
    ) {
        manager.getCredentialAsync(getActivity(), request, null, executor,
            new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                @Override public void onResult(GetCredentialResponse response) {
                    if (completed[0]) return;
                    completed[0] = true;
                    timeoutHandler.removeCallbacks(timeout);
                    handleGoogleCredentialResponse(response);
                }

                @Override public void onError(GetCredentialException error) {
                    if (completed[0]) return;
                    if (!explicitGoogleFallback && error instanceof NoCredentialException) {
                        try {
                            GetSignInWithGoogleOption signInOption =
                                new GetSignInWithGoogleOption.Builder(serverClientId)
                                    .build();
                            GetCredentialRequest fallbackRequest =
                                new GetCredentialRequest.Builder()
                                    .addCredentialOption(signInOption)
                                    .build();
                            requestGoogleCredential(
                                manager, fallbackRequest, serverClientId, true,
                                completed, timeoutHandler, timeout, executor
                            );
                            return;
                        } catch (Exception fallbackError) {
                            completed[0] = true;
                            timeoutHandler.removeCallbacks(timeout);
                            logGoogleFailure("Explicit Google account chooser could not start", fallbackError);
                            showGoogleError("Google account selection could not be opened. " +
                                fallbackError.getClass().getSimpleName() + ": " +
                                (fallbackError.getMessage() == null ? "No additional message" : fallbackError.getMessage()));
                            return;
                        }
                    }
                    completed[0] = true;
                    timeoutHandler.removeCallbacks(timeout);
                    logGoogleFailure(
                        explicitGoogleFallback ? "Explicit Google sign-in failed" : "Credential Manager failed",
                        error
                    );
                    String detail = error.getMessage() == null ? "" : error.getMessage();
                    detail = detail.replaceAll("(?i)eyJ[A-Za-z0-9_-]+\\\\.[A-Za-z0-9_-]+\\\\.[A-Za-z0-9_-]+", "[TOKEN_REDACTED]");
                    String message = googleCredentialErrorMessage(error) + "\n" +
                        error.getClass().getSimpleName() + (detail.isEmpty() ? "" : ": " + detail);
                    showGoogleError(message);
                }
            });
    }

    private void handleGoogleCredentialResponse(GetCredentialResponse response) {
        Credential credential = response.getCredential();
        if (credential instanceof CustomCredential &&
            GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            try {
                GoogleIdTokenCredential google = GoogleIdTokenCredential.createFrom(
                    ((CustomCredential) credential).getData());
                JSObject token = new JSObject();
                token.put("idToken", google.getIdToken());
                notifyListeners("googleToken", token, true);
                if (uiState != null) {
                    uiState.setLoading(false);
                    uiState.setStatus("Verifying your Google account…");
                }
            } catch (Exception error) {
                logGoogleFailure("Credential parsing failed", error);
                showGoogleError("Google returned an invalid sign-in credential. Please try again.");
            }
        } else {
            Log.e("MatchGoogleSignIn", "Credential Manager returned an unsupported credential type.");
            showGoogleError("Google returned an unsupported sign-in credential. Please try again.");
        }
    }

    private String googleCredentialErrorMessage(Throwable error) {
        String detail = error == null || error.getMessage() == null ? "" : error.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (error instanceof java.io.IOException || (error.getCause() instanceof java.io.IOException) || error.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT).contains("network") || detail.contains("network") || detail.contains("timeout") || detail.contains("unable to resolve host")) {
            return "No network connection. Check your internet and try Google sign-in again.";
        }
        if (error instanceof NoCredentialException || detail.contains("no credentials available") || detail.contains("no credential available")) {
            return "No Google account is available to sign in on this device. Add a Google account in Android Settings, then try again.";
        }
        if (error instanceof GetCredentialProviderConfigurationException || detail.contains("developer error") || detail.contains("server client") || detail.contains("client id") || detail.contains("configuration") || detail.contains("audience")) {
            return "Google sign-in is not configured correctly. Please try again later.";
        }
        if (error instanceof GetCredentialCancellationException) {
            return "Google sign-in was cancelled. You can try again.";
        }
        return "Google sign-in failed. Please try again.";
    }

    private void logGoogleFailure(String stage, Throwable error) {
        String detail = error == null || error.getMessage() == null ? "" : error.getMessage();
        // Never log ID tokens, OAuth secrets, or complete credential payloads.
        detail = detail.replaceAll("[A-Za-z0-9._%+-]+\\.apps\\.googleusercontent\\.com", "[CLIENT_ID_REDACTED]");
        Log.e("MatchGoogleSignIn", stage + ": " +
            (error == null ? "UnknownException" : error.getClass().getName()) +
            (detail.isEmpty() ? "" : ": " + detail));
    }

    private void showGoogleError(String message) {
        if (uiState != null) {
            uiState.setLoading(false);
            uiState.setError(true);
            uiState.setStatus(message);
        }
        JSObject diagnostic = new JSObject();
        diagnostic.put("source", "Credential Manager");
        diagnostic.put("errorCode", "credential_manager_error");
        diagnostic.put("message", message);
        diagnostic.put("durationMs", Math.max(0L, android.os.SystemClock.elapsedRealtime() - googleFlowStartedAtMs));
        notifyListeners("googleCredentialError", diagnostic, true);
    }
}
