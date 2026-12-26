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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import com.beyondthebinary.match.auth.AuthSession
import com.onesignal.OneSignal
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val MATCH_ASSET_HOST = "appassets.androidplatform.net"
private const val MATCH_ASSET_ORIGIN = "https://appassets.androidplatform.net"
private const val MATCH_SUPABASE_STORAGE_KEY = "sb-rxbdmgzmwhjnkcclyrcq-auth-token"

/** Hosts the existing Match website bundle after native authentication. */
@Composable
fun MatchWebsiteScreen(
    session: AuthSession,
    onWebsiteSignOut: () -> Unit,
    onSessionUpdated: (AuthSession) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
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
                onWebsiteSignOut = onWebsiteSignOut,
                onSessionUpdated = onSessionUpdated,
                onBackStackChanged = { canGoBack = it },
                onRequestPushPermission = { target ->
                    coroutineScope.launch {
                        val accepted = runCatching { OneSignal.Notifications.requestPermission(true) }.getOrDefault(false)
                        val status = if (accepted) "Android notification permission is on. Delivery still needs Firebase FCM setup for The Match."
                            else "Notifications were not enabled. You can allow them in Android settings."
                        val buttonText = if (accepted) "Permission granted" else "Retry"
                        val script = "(function(){var s=document.getElementById('pushNotificationStatus');if(s)s.textContent=" + JSONObject.quote(status) + ";var b=document.getElementById('enablePushNotifications');if(b){b.disabled=false;b.textContent=" + JSONObject.quote(buttonText) + ";}})();"
                        target.post { target.evaluateJavascript(script, null) }
                    }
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
    onWebsiteSignOut: () -> Unit,
    onSessionUpdated: (AuthSession) -> Unit,
    onBackStackChanged: (Boolean) -> Unit,
    onRequestPushPermission: (WebView) -> Unit,
    onChooseFiles: (ValueCallback<Array<Uri>>) -> Unit,
    onRequestMediaPermissions: (PermissionRequest) -> Unit,
    onRequestLocationPermission: (String, GeolocationPermissions.Callback) -> Unit
): WebView {
    val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW

        WebViewCompat.addDocumentStartJavaScript(this, buildInitialSessionScript(session), setOf(MATCH_ASSET_ORIGIN))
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
                "push_logout" -> runCatching { OneSignal.logout() }
                "push_login" -> {
                    val userId = payload.optString("userId")
                    if (userId == session.userId) runCatching { OneSignal.login(userId) }
                }
                "push_permission" -> onRequestPushPermission(this)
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
                if (uri.scheme == "https" && uri.host == "match.beyondthebinarymedia.online") {
                    val path = uri.encodedPath?.takeIf { it.isNotBlank() && it != "/" } ?: "/index.html"
                    val localUri = uri.buildUpon().authority(MATCH_ASSET_HOST).encodedPath(path).build()
                    view.loadUrl(localUri.toString())
                    return true
                }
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

private fun buildInitialSessionScript(session: AuthSession): String {
    val expiresAtSeconds = session.expiresAtMillis / 1000L
    val expiresInSeconds = ((session.expiresAtMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
    val user = JSONObject()
        .put("id", session.userId)
        .put("email", session.email ?: JSONObject.NULL)
        .put("aud", "authenticated")
        .put("role", "authenticated")
        .put("app_metadata", JSONObject().put("provider", "email").put("providers", org.json.JSONArray().put("email")))
        .put("user_metadata", JSONObject())
    val storedSession = JSONObject()
        .put("access_token", session.accessToken)
        .put("refresh_token", session.refreshToken)
        .put("token_type", session.tokenType.ifBlank { "bearer" })
        .put("expires_in", expiresInSeconds)
        .put("expires_at", expiresAtSeconds)
        .put("user", user)
    return "(function(){try{localStorage.setItem('$MATCH_SUPABASE_STORAGE_KEY',${JSONObject.quote(storedSession.toString())});}catch(_){}})();"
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
