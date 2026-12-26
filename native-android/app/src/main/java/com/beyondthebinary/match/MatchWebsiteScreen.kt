package com.beyondthebinary.match

import android.content.Context
import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import com.beyondthebinary.match.auth.AuthSession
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
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            createMatchWebView(viewContext, session, onWebsiteSignOut, onSessionUpdated) { canGoBack = it }.also { created ->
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
    onBackStackChanged: (Boolean) -> Unit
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
                "session" -> {
                    val updated = payload.optJSONObject("session")?.let { parseWebSession(it, session) }
                    if (updated != null) onSessionUpdated(updated)
                }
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
