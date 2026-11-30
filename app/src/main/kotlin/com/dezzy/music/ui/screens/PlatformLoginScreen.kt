/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dezzy.music.R
import com.dezzy.music.platforms.AppleMusicPlatformClient
import com.dezzy.music.platforms.DeezerPlatformClient
import com.dezzy.music.platforms.ExternalPlatform
import com.dezzy.music.platforms.ExternalPlatformViewModel
import com.dezzy.music.platforms.SoundCloudPlatformClient
import com.dezzy.music.platforms.TidalPlatformClient
import com.dezzy.music.ui.component.IconButton
import com.dezzy.music.ui.component.glass.DezzyButton as Button
import com.dezzy.music.ui.component.glass.DezzyTextButton as TextButton
import com.dezzy.music.ui.utils.backToMain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

private const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private const val SPA_PROBE_JS_APPLE = """
(function() {
  try {
    var mk = window.MusicKit && window.MusicKit.getInstance ? window.MusicKit.getInstance() : null;
    var ut = (mk && mk.musicUserToken) ? String(mk.musicUserToken) : "";
    var dt = (mk && mk.developerToken) ? String(mk.developerToken) : "";
    if (!ut && window.localStorage) {
      for (var i = 0; i < localStorage.length; i++) {
        var k = localStorage.key(i) || "";
        if (k.indexOf("media-user-token") >= 0) {
          var v = localStorage.getItem(k);
          if (v && v.length > 20) { ut = v.replace(/^"|"$/g, ""); break; }
        }
      }
    }
    return JSON.stringify({ ut: ut, dt: dt });
  } catch (e) { return "{}"; }
})();
"""

private const val SPA_PROBE_JS_TIDAL = """
(function() {
  try {
    if (window.__dezzyTidalToken) return JSON.stringify({ at: window.__dezzyTidalToken });
    if (window.localStorage) {
      for (var i = 0; i < localStorage.length; i++) {
        var k = localStorage.key(i) || "";
        var raw = localStorage.getItem(k) || "";
        if (raw.indexOf("access_token") >= 0 || raw.indexOf("oAuthAccessToken") >= 0 || k.indexOf("_TIDAL_") >= 0) {
          try {
            var parsed = JSON.parse(raw);
            var t = parsed.access_token || parsed.oAuthAccessToken || (parsed.session && parsed.session.accessToken) || "";
            if (typeof t === "string" && t.length > 30) return JSON.stringify({ at: t });
          } catch (_) {}
        }
      }
    }
    return "{}";
  } catch (e) { return "{}"; }
})();
"""

private const val TIDAL_FETCH_HOOK_JS = """
(function() {
  if (window.__dezzyHooked) return;
  window.__dezzyHooked = true;
  var origFetch = window.fetch;
  if (origFetch) {
    window.fetch = function(input, init) {
      try {
        var h = (init && init.headers) || (input && input.headers);
        if (h) {
          var auth = (typeof h.get === "function") ? h.get("Authorization") : (h.Authorization || h.authorization);
          if (auth && String(auth).indexOf("Bearer ") === 0 && String(auth).length > 38) {
            window.__dezzyTidalToken = String(auth).substring(7).trim();
          }
        }
      } catch (_) {}
      return origFetch.apply(this, arguments);
    };
  }
})();
"""

/**
 * Pantalla unificada de inicio de sesión in-app (WebView) para Deezer, SoundCloud,
 * Apple Music y Tidal. Extrae las credenciales únicamente en RAM, las cifra con
 * Keystore AES-256-GCM y lanza automáticamente la importación de biblioteca.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PlatformLoginScreen(
    navController: NavController,
    platform: ExternalPlatform,
    viewModel: ExternalPlatformViewModel = hiltViewModel(),
) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }
    var hasError by remember { mutableStateOf(false) }
    var webViewLoadError by remember { mutableStateOf<String?>(null) }
    var pageStarted by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentWebUrl by remember { mutableStateOf(platform.loginUrl) }
    val captureStarted = remember { AtomicBoolean(false) }

    fun finishAuthenticated(
        username: String,
        avatarUrl: String?,
        creds: com.dezzy.music.platforms.ExternalSessionCredentials,
    ) {
        scope.launch {
            withContext(Dispatchers.Main) {
                setStatusMessage(status = "Guardando sesión segura...", setter = { statusMessage = it })
                runCatching {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
            viewModel.sessionStore.saveAuthenticatedSession(
                platform = platform,
                credentials = creds,
                username = username,
                avatarUrl = avatarUrl,
            )
            viewModel.librarySync.requestSync(platform)
            withContext(Dispatchers.Main) {
                isProcessing = false
                navController.popBackStack()
            }
        }
    }

    fun attemptTokenVerification(primary: String, secondary: String = "") {
        if (primary.isBlank()) return
        if (!captureStarted.compareAndSet(false, true)) return
        isProcessing = true
        hasError = false
        statusMessage = "Conectando con ${platform.displayName}..."
        webViewRef?.stopLoading()
        webViewRef?.loadUrl("about:blank")

        scope.launch(Dispatchers.IO) {
            try {
                when (platform) {
                    ExternalPlatform.DEEZER -> {
                        val profile = DeezerPlatformClient.verifyArlSession(primary).getOrThrow()
                        finishAuthenticated(profile.username, profile.avatarUrl, profile.credentials)
                    }
                    ExternalPlatform.SOUNDCLOUD -> {
                        val profile = SoundCloudPlatformClient.verifyOAuthSession(primary, secondary).getOrThrow()
                        finishAuthenticated(profile.username, profile.avatarUrl, profile.credentials)
                    }
                    ExternalPlatform.APPLE_MUSIC -> {
                        val profile = AppleMusicPlatformClient.verifySession(primary, secondary).getOrThrow()
                        finishAuthenticated(profile.username, null, profile.credentials)
                    }
                    ExternalPlatform.TIDAL -> {
                        val profile = TidalPlatformClient.verifyBearerSession(primary).getOrThrow()
                        finishAuthenticated(profile.username, profile.avatarUrl, profile.credentials)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "PlatformLogin[${platform.id}] failed verification")
                captureStarted.set(false)
                withContext(Dispatchers.Main) {
                    isProcessing = false
                    hasError = true
                    statusMessage = e.message ?: "No se pudo verificar tu sesión en ${platform.displayName}"
                }
            }
        }
    }

    fun inspectCurrentWebSession(view: WebView?, url: String?) {
        if (captureStarted.get() || isProcessing || view == null) return
        when (platform) {
            ExternalPlatform.DEEZER -> {
                val arl = extractCookieFromOrigins(platform.cookieOrigins, "arl")
                val inLoginForm = url?.contains("account.deezer.com/login") == true
                if (!arl.isNullOrBlank() && !inLoginForm) {
                    attemptTokenVerification(arl)
                }
            }
            ExternalPlatform.SOUNDCLOUD -> {
                val oauth = extractCookieFromOrigins(platform.cookieOrigins, "oauth_token")
                if (!oauth.isNullOrBlank()) {
                    attemptTokenVerification(oauth)
                }
            }
            ExternalPlatform.APPLE_MUSIC -> {
                val cookieUserToken = extractCookieFromOrigins(platform.cookieOrigins, "media-user-token")
                view.evaluateJavascript(SPA_PROBE_JS_APPLE) { raw ->
                    val parsed = parseJsJsonObject(raw)
                    val ut = parsed?.optString("ut", "")?.takeIf { it.isNotBlank() } ?: cookieUserToken.orEmpty()
                    val dt = parsed?.optString("dt", "").orEmpty()
                    if (ut.isNotBlank()) {
                        attemptTokenVerification(ut, dt)
                    }
                }
            }
            ExternalPlatform.TIDAL -> {
                if (url?.contains("listen.tidal.com") == true) {
                    view.evaluateJavascript(TIDAL_FETCH_HOOK_JS, null)
                    view.evaluateJavascript(SPA_PROBE_JS_TIDAL) { raw ->
                        val at = parseJsJsonObject(raw)?.optString("at", "").orEmpty()
                        if (at.length > 30) {
                            attemptTokenVerification(at)
                        }
                    }
                }
            }
        }
    }

    // Watchdog de carga inicial
    LaunchedEffect(loadAttempt) {
        delay(15_000)
        if (!pageStarted && webViewLoadError == null && !isProcessing) {
            isLoading = false
            webViewLoadError = "${platform.displayName} no respondió. Revisa tu conexión e inténtalo de nuevo."
        }
    }

    // Monitor SPA discreto (útil en Apple Music / Tidal / OAuth cuando no hay recarga completa de página)
    LaunchedEffect(platform, isProcessing, hasError) {
        if (isProcessing || hasError) return@LaunchedEffect
        while (!captureStarted.get()) {
            delay(1_200)
            withContext(Dispatchers.Main) {
                inspectCurrentWebSession(webViewRef, currentWebUrl)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Iniciar sesión en ${platform.displayName}") },
            navigationIcon = {
                IconButton(
                    onClick = navController::navigateUp,
                    onLongClick = navController::backToMain,
                ) {
                    Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                }
            },
        )

        if (isLoading || isProcessing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    cookieManager.removeAllCookies(null)
                    cookieManager.flush()

                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(true)
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.userAgentString = MOBILE_CHROME_UA

                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message,
                            ): Boolean {
                                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                                val dummy = WebView(view.context)
                                dummy.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest,
                                    ): Boolean {
                                        this@apply.loadUrl(request.url.toString())
                                        return true
                                    }
                                }
                                transport.webView = dummy
                                resultMsg.sendToTarget()
                                return true
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                isLoading = true
                                pageStarted = true
                                webViewLoadError = null
                                if (url != null) currentWebUrl = url
                                if (platform == ExternalPlatform.TIDAL && url?.contains("listen.tidal.com") == true) {
                                    view?.evaluateJavascript(TIDAL_FETCH_HOOK_JS, null)
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isLoading = false
                                    webViewLoadError =
                                        "No se pudo cargar ${platform.displayName} (${error?.errorCode ?: "?"})."
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                if (url != null) currentWebUrl = url
                                runCatching { CookieManager.getInstance().flush() }
                                inspectCurrentWebSession(view, url)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val reqUrl = request?.url?.toString() ?: return false
                                currentWebUrl = reqUrl
                                if (reqUrl.startsWith("intent://")) {
                                    runCatching {
                                        val intent = Intent.parseUri(reqUrl, Intent.URI_INTENT_SCHEME)
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        ctx.startActivity(intent)
                                    }
                                    return true
                                }
                                inspectCurrentWebSession(view, reqUrl)
                                return false
                            }
                        }

                        loadUrl(platform.loginUrl)
                    }.also { webViewRef = it }
                },
            )

            if (webViewLoadError != null && !isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            text = webViewLoadError.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                webViewLoadError = null
                                isLoading = true
                                pageStarted = false
                                loadAttempt++
                                webViewRef?.loadUrl(platform.loginUrl)
                            },
                        ) { Text("Reintentar") }
                    }
                }
            }

            if (isProcessing || hasError) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        if (!hasError) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                        Text(
                            text = statusMessage.ifEmpty { "Conectando..." },
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        if (hasError) {
                            Spacer(modifier = Modifier.height(16.dp))
                            TextButton(
                                onClick = {
                                    hasError = false
                                    statusMessage = ""
                                    captureStarted.set(false)
                                    runCatching {
                                        CookieManager.getInstance().removeAllCookies(null)
                                        CookieManager.getInstance().flush()
                                    }
                                    loadAttempt++
                                    webViewRef?.loadUrl(platform.loginUrl)
                                },
                            ) { Text("Volver a intentar") }
                        }
                    }
                }
            }
        }
    }
}

private fun setStatusMessage(status: String, setter: (String) -> Unit) = setter(status)

private fun extractCookieFromOrigins(origins: List<String>, cookieName: String): String? {
    val cm = CookieManager.getInstance()
    for (origin in origins) {
        val found = extractCookieValue(cm.getCookie(origin), cookieName)
        if (!found.isNullOrBlank()) return found
    }
    return null
}

internal fun extractCookieValue(rawCookieHeader: String?, cookieName: String): String? {
    if (rawCookieHeader.isNullOrBlank() || cookieName.isBlank()) return null
    return rawCookieHeader.split(";")
        .mapNotNull { part ->
            val kv = part.trim().split("=", limit = 2)
            if (kv.size != 2 || kv[0].trim() != cookieName) return@mapNotNull null
            kv[1].trim().removeSurrounding("\"").takeIf { it.isNotBlank() }
        }
        .firstOrNull()
}

internal fun parseJsJsonObject(raw: String?): JSONObject? {
    if (raw.isNullOrBlank() || raw == "null") return null
    val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
        runCatching { JSONObject("{\"v\":$raw}").optString("v", "") }.getOrDefault(raw)
    } else {
        raw
    }
    return runCatching { JSONObject(unquoted) }.getOrNull()
}
