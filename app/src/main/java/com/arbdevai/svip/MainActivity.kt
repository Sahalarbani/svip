package com.arbdevai.svip

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Message
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceResponse
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.arbdevai.svip.ui.SvipTheme
import com.arbdevai.svip.web.AdBlock
import java.io.ByteArrayInputStream
import java.net.URLDecoder

class MainActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var restoredState: Bundle? = null
    private var initialUrl: String = HOME_URL

    private var loadProgress by mutableIntStateOf(0)
    private var errorMessage by mutableStateOf<String?>(null)
    private var popupWebView by mutableStateOf<WebView?>(null)
    var adblockEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoredState = savedInstanceState?.getBundle(KEY_WEBVIEW_STATE)
        initialUrl = intent?.data?.toString() ?: HOME_URL
        setContent {
            SvipTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SvipScreen()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.toString()?.let { url -> webView?.loadUrl(url) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val state = Bundle()
        webView?.saveState(state)
        outState.putBundle(KEY_WEBVIEW_STATE, state)
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        popupWebView?.destroy()
        popupWebView = null
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    @Composable
    private fun SvipScreen() {
        BackHandler {
            val popup = popupWebView
            val view = webView
            when {
                popup != null -> closePopup()
                view != null && view.canGoBack() -> view.goBack()
                else -> finish()
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context -> createMainWebView(context) }
            )
            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent
                )
            }
            errorMessage?.let { message ->
                ErrorPanel(
                    message = message,
                    modifier = Modifier.align(Alignment.Center),
                    onRetry = {
                        errorMessage = null
                        webView?.reload()
                    }
                )
            }
        }
        popupWebView?.let { popup ->
            Dialog(onDismissRequest = { closePopup() }) {
                Surface(shape = RoundedCornerShape(16.dp)) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(560.dp),
                        factory = { popup }
                    )
                }
            }
        }
    }

    @Composable
    private fun ErrorPanel(message: String, modifier: Modifier, onRetry: () -> Unit) {
        // Panel glass tipis milik SVIP: permukaan melayang, aksen tetap solid.
        Column(
            modifier = modifier
                .padding(24.dp)
                .background(Color(0xCC121212), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                .padding(20.dp)
        ) {
            Text("Halaman gagal dimuat", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Coba lagi") }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createMainWebView(context: android.content.Context): WebView {
        val view = WebView(context)
        configureWebView(view)
        view.webViewClient = SvipWebViewClient()
        view.webChromeClient = SvipChromeClient()
        webView = view
        val state = restoredState
        if (state != null) {
            view.restoreState(state)
        } else {
            view.loadUrl(initialUrl)
        }
        return view
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(view: WebView) {
        val settings = view.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadsImagesAutomatically = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        // User-agent dibersihkan dari tanda WebView agar login Google
        // tidak ditolak sebagai disallowed_useragent.
        settings.userAgentString = cleanUserAgent(settings.userAgentString)
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(view, true)
    }

    private fun cleanUserAgent(raw: String?): String {
        if (raw.isNullOrBlank()) return DEFAULT_USER_AGENT
        return raw
            .replace("; wv", "")
            .replace("Version/4.0 ", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun closePopup() {
        popupWebView?.destroy()
        popupWebView = null
    }

    private inner class SvipWebViewClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            return handleNavigation(view, request.url)
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            return handleNavigation(view, Uri.parse(url))
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse? {
            if (adblockEnabled && AdBlock.shouldBlock(request.url)) {
                return WebResourceResponse(
                    "text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))
                )
            }
            return null
        }

        override fun onPageFinished(view: WebView, url: String?) {
            CookieManager.getInstance().flush()
            if (adblockEnabled && url != null && isInternalHost(Uri.parse(url).host)) {
                view.evaluateJavascript(AdBlock.COSMETIC_SCRIPT, null)
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (request.isForMainFrame) {
                errorMessage = "Koneksi bermasalah (${error.errorCode}). " +
                    "Periksa jaringan lalu coba lagi."
            }
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: SslError
        ) {
            // Sertifikat tidak valid selalu diblokir, tidak pernah dilanjutkan.
            handler.cancel()
            errorMessage = "Sertifikat keamanan situs tidak valid, halaman diblokir."
        }
    }

    private fun handleNavigation(view: WebView, uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return true
        return when (scheme) {
            "http", "https" -> {
                if (isInternalHost(uri.host)) {
                    false
                } else {
                    openExternal(uri)
                    true
                }
            }
            "intent" -> {
                val fallback = extractIntentFallback(uri)
                if (fallback != null) {
                    view.loadUrl(fallback)
                }
                true
            }
            "market", "tel", "mailto", "sms" -> {
                openExternal(uri)
                true
            }
            else -> true
        }
    }

    private fun isInternalHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase()
        return INTERNAL_SUFFIXES.any { suffix -> h == suffix || h.endsWith(".$suffix") }
    }

    private fun extractIntentFallback(uri: Uri): String? {
        val raw = uri.toString()
        val marker = "S.browser_fallback_url="
        val start = raw.indexOf(marker)
        if (start < 0) return null
        val rest = raw.substring(start + marker.length)
        val end = rest.indexOf(';')
        val encoded = if (end >= 0) rest.substring(0, end) else rest
        return try {
            val decoded = URLDecoder.decode(encoded, "UTF-8")
            if (decoded.startsWith("https://") || decoded.startsWith("http://")) {
                decoded
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            errorMessage = "Tidak ada aplikasi untuk membuka tautan ini."
        }
    }

    private inner class SvipChromeClient : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            loadProgress = newProgress
            if (newProgress >= 100) {
                errorMessage = null
            }
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message
        ): Boolean {
            val popup = WebView(view.context)
            configureWebView(popup)
            popup.webViewClient = SvipWebViewClient()
            popup.webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView) {
                    closePopup()
                }
            }
            popupWebView = popup
            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            closePopup()
        }
    }

    companion object {
        private const val HOME_URL = "https://m.youtube.com/"
        private const val KEY_WEBVIEW_STATE = "svip_webview_state"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val INTERNAL_SUFFIXES = listOf(
            "youtube.com",
            "youtu.be",
            "google.com",
            "google.co.id",
            "gstatic.com",
            "googleapis.com",
            "googleusercontent.com",
            "ytimg.com"
        )
    }
}
