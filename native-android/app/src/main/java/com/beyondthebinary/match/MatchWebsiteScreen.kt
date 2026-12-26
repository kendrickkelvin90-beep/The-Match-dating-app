package com.beyondthebinary.match

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import com.beyondthebinary.match.auth.AuthSession
import org.json.JSONObject

private const val MATCH_ASSET_HOST = "match.beyondthebinarymedia.online"
private const val MATCH_ASSET_ORIGIN = "https://match.beyondthebinarymedia.online"

/** Hosts the existing Match website bundle after native authentication. */
@Composable
fun MatchWebsiteScreen(
    session: AuthSession,
    lightTheme: Boolean,
    onWebsiteSignOut: () -> Unit,
    onSessionUpdated: (AuthSession) -> Unit,
    onThemeUpdated: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var pendingFileChooser by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingWebPermission by remember { mutableStateOf<PermissionRequest?>(null) }
    var pendingGeolocation by remember { mutableStateOf<Pair<String, GeolocationPermissions.Callback>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = pendingFileChooser
        if (callback != null) {
            val data = result.data
            val uris = when {
                result.resultCode != android.app.Activity.RESULT_OK -> null
                data?.clipData != null -> Array(data.clipData!!.itemCount) { index -> data.clipData!!.getItemAt(index).uri }
                data?.data != null -> arrayOf(data.data!!)
                else -> null
            }
            callback.onReceiveValue(uris)
            pendingFileChooser = null
        }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val request = pendingWebPermission
        if (request != null) {
            val grantedResources = request.resources.filter { resource ->
                when (resource) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> grants[Manifest.permission.CAMERA] == true ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> grants[Manifest.permission.RECORD_AUDIO] == true ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    else -> false
                }
            }
            if (grantedResources.size == request.resources.size) request.grant(grantedResources.toTypedArray()) else request.deny()
            pendingWebPermission = null
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val pending = pendingGeolocation
        if (pending != null) {
            val allowed = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            pending.second.invoke(pending.first, allowed, false)
            pendingGeolocation = null
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            createMatchWebView(
                context = viewContext,
                session = session,
                lightTheme = lightTheme,
                onWebsiteSignOut = onWebsiteSignOut,
                onSessionUpdated = onSessionUpdated,
                onThemeUpdated = onThemeUpdated,
                onBackStackChanged = { canGoBack = it },
                onRequestPushPermission = { target ->
                    OneSignalManager.requestPushPermission { granted ->
                        val status = if (granted) {
                            "Notification permission granted. OneSignal is registering this device; check Subscriptions again shortly."
                        } else {
                            "Notification permission was not granted. Enable notifications for The Match in Android Settings, then try again."
                        }
                        val script = "(function(){var s=document.getElementById('pushNotificationStatus');if(s)s.textContent=" + JSONObject.quote(status) + ";})()"
                        target.post { target.evaluateJavascript(script, null) }
                    }
                },
                onCheckPushStatus = { target ->
                    val status = OneSignalManager.getPushSubscriptionStatus(viewContext)
                    val script = "(function(){var s=document.getElementById('firebaseTestPushStatus');if(s)s.textContent=" +
                        JSONObject.quote(status) +
                        ";var b=document.getElementById('testFirebasePush');if(b){b.disabled=false;b.textContent='Check Android push status';}})()"
                    target.post { target.evaluateJavascript(script, null) }
                },
                onChooseFiles = { callback ->
                    pendingFileChooser?.onReceiveValue(null)
                    pendingFileChooser = callback
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    fileChooserLauncher.launch(Intent.createChooser(intent, "Choose files"))
                },
                onRequestMediaPermissions = { request ->
                    pendingWebPermission?.deny()
                    pendingWebPermission = request
                    val permissions = buildList {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources) add(Manifest.permission.CAMERA)
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources) add(Manifest.permission.RECORD_AUDIO)
                    }.distinct()
                    if (permissions.isEmpty()) {
                        request.deny()
                        pendingWebPermission = null
                    } else mediaPermissionLauncher.launch(permissions.toTypedArray())
                },
                onRequestLocationPermission = { origin, callback ->
                    val fine = ContextCompat.checkSelfPermission(viewContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    val coarse = ContextCompat.checkSelfPermission(viewContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (fine || coarse) callback.invoke(origin, true, false) else {
                        pendingGeolocation = origin to callback
                        locationPermissionLauncher.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ))
                    }
                }
            ).also { created ->
                webView = created
                created.loadUrl("$MATCH_ASSET_ORIGIN/index.html")
            }
        },
        update = { }
    )

    BackHandler(enabled = canGoBack) { webView?.goBack() }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply {
                stopLoading()
                removeAllViews()
                destroy()
            }
            webView = null
        }
    }
}

private fun createMatchWebView(
    context: Context,
    session: AuthSession,
    lightTheme: Boolean,
    onWebsiteSignOut: () -> Unit,
    onSessionUpdated: (AuthSession) -> Unit,
    onThemeUpdated: (Boolean) -> Unit,
    onBackStackChanged: (Boolean) -> Unit,
    onRequestPushPermission: (WebView) -> Unit,
    onCheckPushStatus: (WebView) -> Unit,
    onChooseFiles: (ValueCallback<Array<Uri>>) -> Unit,
    onRequestMediaPermissions: (PermissionRequest) -> Unit,
    onRequestLocationPermission: (String, GeolocationPermissions.Callback) -> Unit
): WebView {
    val assetLoader = WebViewAssetLoader.Builder()
        .setDomain(MATCH_ASSET_HOST)
        .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.setGeolocationEnabled(true)
        settings.allowFileAccess = false
        // File inputs receive user-selected content:// URIs from Android's picker.
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW

        WebViewCompat.addDocumentStartJavaScript(this, buildInitialSessionScript(session, lightTheme), setOf(MATCH_ASSET_ORIGIN))
        WebViewCompat.addWebMessageListener(this, "MatchNativeBridge", setOf(MATCH_ASSET_ORIGIN)) {
                _, message, sourceOrigin, isMainFrame, _ ->
            if (!isMainFrame || sourceOrigin.host != MATCH_ASSET_HOST || sourceOrigin.scheme != "https") {
                return@addWebMessageListener
            }
            val rawMessage = message.data ?: return@addWebMessageListener
            val payload = runCatching { JSONObject(rawMessage) }.getOrNull()
                ?: return@addWebMessageListener
            when (payload.optString("type")) {
                "signed_out" -> onWebsiteSignOut()
                "push_logout" -> OneSignalManager.logout()
                "push_login" -> {
                    val userId = payload.optString("userId")
                    if (userId == session.userId) OneSignalManager.login(userId)
                }
                "push_permission" -> onRequestPushPermission(this)
                "push_status" -> onCheckPushStatus(this)
                "theme_changed" -> onThemeUpdated(payload.optString("theme") == "light")
                "history_changed" -> onBackStackChanged(payload.optBoolean("canGoBack", false))
                "open_external" -> {
                    val destination = runCatching { Uri.parse(payload.optString("url")) }.getOrNull()
                    if (destination != null &&
                        (destination.scheme == "https" || destination.scheme == "http")
                    ) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, destination).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
                "session" -> {
                    val updated = payload.optJSONObject("session")?.let { parseWebSession(it, session) }
                    if (updated != null) onSessionUpdated(updated)
                }
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                onChooseFiles(filePathCallback)
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                if (request.origin.scheme != "https" || request.origin.host != MATCH_ASSET_HOST) {
                    request.deny()
                    return
                }
                val alreadyGranted = request.resources.all { resource ->
                    when (resource) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        else -> false
                    }
                }
                if (alreadyGranted) request.grant(request.resources) else onRequestMediaPermissions(request)
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                val parsed = runCatching { Uri.parse(origin) }.getOrNull()
                if (parsed?.scheme != "https" || parsed.host != MATCH_ASSET_HOST) {
                    callback.invoke(origin, false, false)
                    return
                }
                onRequestLocationPermission(origin, callback)
            }
        }

        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                onBackStackChanged(view.canGoBack())
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                assetLoader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (uri.scheme == "https" && uri.host == MATCH_ASSET_HOST) return false
                if (uri.scheme == "https" || uri.scheme == "http") {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                return true
            }
        }
    }
}

private fun buildInitialSessionScript(session: AuthSession, lightTheme: Boolean): String {
    val nativeSession = JSONObject()
        .put("access_token", session.accessToken)
        .put("refresh_token", session.refreshToken)
    val theme = JSONObject.quote(if (lightTheme) "light" else "dark")
    return """
        (function() {
          window.__MATCH_NATIVE_INITIAL_SESSION = $nativeSession;
          try { localStorage.setItem('theMatchTheme', $theme); } catch (_) {}
          function postNative(payload) {
            if (window.MatchNativeBridge && typeof window.MatchNativeBridge.postMessage === 'function') {
              window.MatchNativeBridge.postMessage(JSON.stringify(payload));
            }
          }
          var historyMarker = '__matchNativeHistoryIndex';
          var nativeHistoryIndex = Number(window.history.state && window.history.state[historyMarker]) || 0;
          function syncHistory() {
            postNative({ type: 'history_changed', canGoBack: nativeHistoryIndex > 0 });
          }
          function stateWithNativeIndex(state, index) {
            var nextState = state && typeof state === 'object' ? Object.assign({}, state) : {};
            nextState[historyMarker] = index;
            return nextState;
          }
          var originalPushState = window.history.pushState;
          window.history.pushState = function(state, title, url) {
            var nextState = stateWithNativeIndex(state, nativeHistoryIndex + 1);
            var result = originalPushState.call(this, nextState, title, url);
            nativeHistoryIndex = nextState[historyMarker];
            syncHistory();
            return result;
          };
          var originalReplaceState = window.history.replaceState;
          window.history.replaceState = function(state, title, url) {
            var nextState = stateWithNativeIndex(state, nativeHistoryIndex);
            var result = originalReplaceState.call(this, nextState, title, url);
            syncHistory();
            return result;
          };
          window.addEventListener('popstate', function(event) {
            nativeHistoryIndex = Number(event.state && event.state[historyMarker]) || 0;
            syncHistory();
          });
          var originalOpen = window.open;
          window.open = function(url, target, features) {
            try {
              var destination = new URL(url, window.location.href);
              if (destination.origin === window.location.origin) {
                window.location.href = destination.href;
                return window;
              }
              if (destination.protocol === 'https:' || destination.protocol === 'http:') {
                postNative({ type: 'open_external', url: destination.href });
              } else if (originalOpen) {
                return originalOpen.call(window, destination.href, target, features);
              }
            } catch (_) {}
            return null;
          };
          document.addEventListener('click', function(event) {
            var anchor = event.target && event.target.closest
              ? event.target.closest('a[target="_blank"]') : null;
            if (!anchor || event.defaultPrevented) return;
            var destination = new URL(anchor.href, window.location.href);
            event.preventDefault();
            window.open(destination.href, '_blank');
          }, true);
          syncHistory();
        })();
    """.trimIndent()
}

private fun parseWebSession(value: JSONObject, previous: AuthSession): AuthSession? {
    val accessToken = value.optString("access_token")
    val refreshToken = value.optString("refresh_token")
    val user = value.optJSONObject("user")
    val userId = user?.optString("id").orEmpty()
    if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank() || userId != previous.userId) return null
    val expiresAtSeconds = value.optLong("expires_at").takeIf { it > 0L }
        ?: ((System.currentTimeMillis() / 1000L) + value.optLong("expires_in"))
    if (expiresAtSeconds <= 0L) return null
    return AuthSession(
        accessToken = accessToken,
        refreshToken = refreshToken,
        tokenType = value.optString("token_type", "bearer"),
        expiresAtMillis = expiresAtSeconds * 1000L,
        userId = userId,
        email = user?.optString("email")?.takeIf { it.isNotBlank() && it != "null" },
        registrationAnswers = previous.registrationAnswers
    )
}
