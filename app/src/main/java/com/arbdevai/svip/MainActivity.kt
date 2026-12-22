package com.arbdevai.svip

import android.annotation.SuppressLint
import android.Manifest
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.os.Build
import android.util.Rational
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Message
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.arbdevai.svip.ui.SvipTheme
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.arbdevai.svip.web.AdBlock
import com.arbdevai.svip.web.DocumentScripts
import com.arbdevai.svip.web.PlaybackMonitor
import java.io.ByteArrayInputStream
import java.net.URLDecoder

class MainActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var restoredState: Bundle? = null
    private var initialUrl: String = HOME_URL

    private var loadProgress by mutableIntStateOf(0)
    private var errorMessage by mutableStateOf<String?>(null)
    private var popupWebView by mutableStateOf<WebView?>(null)
    private lateinit var settings: SettingsStore
    var adblockEnabled: Boolean = true
    var backgroundEnabled: Boolean = true
    var pipEnabled: Boolean = true
    private var showGlassBar by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var inPipMode by mutableStateOf(false)
    private var updateStatus by mutableStateOf<String?>(null)
    private var updateProgress by mutableIntStateOf(-1)
    private var availableUpdate by mutableStateOf<UpdateInfo?>(null)
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var isPlaying: Boolean = false
    private var currentTitle: String = ""
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var adsPrunedCount by mutableIntStateOf(0)

    private val playbackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                PlaybackService.ACTION_TOGGLE -> togglePlayback()
                PlaybackService.ACTION_STOP -> {
                    webView?.evaluateJavascript(PlaybackMonitor.PAUSE_SCRIPT, null)
                    abandonAudioFocus()
                    PlaybackService.stop(this@MainActivity)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsStore(this)
        adblockEnabled = settings.adblockEnabled
        backgroundEnabled = settings.backgroundEnabled
        pipEnabled = settings.pipEnabled
        restoredState = savedInstanceState?.getBundle(KEY_WEBVIEW_STATE)
        initialUrl = intent?.data?.toString() ?: HOME_URL
        val filter = IntentFilter().apply {
            addAction(PlaybackService.ACTION_TOGGLE)
            addAction(PlaybackService.ACTION_STOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(playbackReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
            }
        } else {
            registerReceiver(playbackReceiver, filter)
        }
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
        maybeAutoCheckUpdate()
    }

    private fun maybeAutoCheckUpdate() {
        val now = System.currentTimeMillis()
        if (now - settings.lastUpdateCheckMs < 24L * 60L * 60L * 1000L) return
        settings.lastUpdateCheckMs = now
        Thread {
            val info = try {
                UpdateManager.checkLatest()
            } catch (e: Exception) {
                null
            }
            if (info != null) {
                runOnUiThread {
                    availableUpdate = info
                    updateStatus = "Update tersedia: versi " + info.versionName
                }
            }
        }.start()
    }

    private fun checkUpdateManually() {
        updateStatus = "Memeriksa update..."
        settings.lastUpdateCheckMs = System.currentTimeMillis()
        Thread {
            val info = try {
                UpdateManager.checkLatest()
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                availableUpdate = info
                updateStatus = if (info != null) {
                    "Update tersedia: versi " + info.versionName
                } else {
                    "Sudah versi terbaru (" + BuildConfig.VERSION_NAME + ")"
                }
            }
        }.start()
    }

    private fun downloadAndInstall(info: UpdateInfo) {
        updateProgress = 0
        updateStatus = "Mengunduh versi " + info.versionName + "..."
        Thread {
            val file = UpdateManager.download(this, info) { progress ->
                runOnUiThread { updateProgress = progress }
            }
            runOnUiThread {
                updateProgress = -1
                if (file != null) {
                    updateStatus = "Unduhan terverifikasi, membuka installer..."
                    UpdateManager.install(this, file)
                } else {
                    updateStatus = "Unduhan gagal atau tidak terverifikasi. Coba lagi."
                }
            }
        }.start()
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
        keepWebViewAlive()
    }

    override fun onStop() {
        super.onStop()
        keepWebViewAlive()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    /**
     * Inti background play: WebView tidak pernah di-pause. v1.0.0 memang
     * tidak memanggil webView.onPause(), tetapi YouTube pause sendiri
     * lewat Page Visibility API dan Chromium menahan media saat Activity
     * berhenti. Spoof visibilitas (document start) + onResume/resumeTimers
     * di sini yang menjaga audio tetap jalan di latar dan di PiP.
     */
    private fun keepWebViewAlive() {
        if (backgroundEnabled && isPlaying) {
            webView?.onResume()
            webView?.resumeTimers()
        }
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val manager = getSystemService(AudioManager::class.java) ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS) {
                    hasAudioFocus = false
                    webView?.evaluateJavascript(PlaybackMonitor.PAUSE_SCRIPT, null)
                }
            }
            .build()
        audioFocusRequest = request
        hasAudioFocus =
            manager.requestAudioFocus(request) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val manager = getSystemService(AudioManager::class.java)
        val request = audioFocusRequest
        if (manager != null && request != null) {
            manager.abandonAudioFocusRequest(request)
        }
        audioFocusRequest = null
        hasAudioFocus = false
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(playbackReceiver)
        } catch (e: Exception) {
            // Receiver sudah terlepas.
        }
        abandonAudioFocus()
        PlaybackService.stop(this)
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
                fullscreenView != null -> exitFullscreen()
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
            if (!inPipMode) {
                GlassControlBar(modifier = Modifier.align(Alignment.BottomCenter))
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
        if (showSettings) {
            SettingsDialog()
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
    private fun GlassControlBar(modifier: Modifier) {
        LaunchedEffect(showGlassBar) {
            if (showGlassBar) {
                delay(5000)
                showGlassBar = false
            }
        }
        if (!showGlassBar) {
            Box(
                modifier = modifier
                    .padding(bottom = 68.dp)
                    .background(Color(0xE6121212), RoundedCornerShape(99.dp))
                    .border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(99.dp))
                    .clickable { showGlassBar = true }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    "SVIP",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            return
        }
        Row(
            modifier = modifier
                .padding(bottom = 68.dp)
                .background(Color(0xE6121212), RoundedCornerShape(99.dp))
                .border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(99.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Teks putih tegas; v1.0.0 merah karena warna primary tema.
            TextButton(onClick = { enterPip() }) {
                Text("PiP", color = Color.White)
            }
            TextButton(onClick = { togglePlayback() }) {
                Text("Putar/Jeda", color = Color.White)
            }
            TextButton(onClick = { webView?.reload() }) {
                Text("Muat ulang", color = Color.White)
            }
            TextButton(onClick = { showSettings = true }) {
                Text("Pengaturan", color = Color.White)
            }
        }
    }

    @Composable
    private fun SettingsDialog() {
        var adblock by mutableStateOf(adblockEnabled)
        var background by mutableStateOf(backgroundEnabled)
        var pip by mutableStateOf(pipEnabled)
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Pengaturan SVIP") },
            text = {
                Column {
                    SettingRow("Blokir iklan", adblock) { value ->
                        adblock = value
                        adblockEnabled = value
                        settings.adblockEnabled = value
                        webView?.evaluateJavascript(
                            "try{localStorage.setItem('svip_adblock','" +
                                (if (value) "1" else "0") + "')}catch(e){}",
                            null
                        )
                        webView?.reload()
                    }
                    Text(
                        "Iklan diblokir sesi ini: " +
                            (adsPrunedCount + AdBlock.blockedRequestCount),
                        style = MaterialTheme.typography.bodySmall
                    )
                    SettingRow("Putar di latar belakang", background) { value ->
                        background = value
                        backgroundEnabled = value
                        settings.backgroundEnabled = value
                        webView?.evaluateJavascript(
                            "try{localStorage.setItem('svip_background','" +
                                (if (value) "1" else "0") + "')}catch(e){}",
                            null
                        )
                        if (!value) PlaybackService.stop(this@MainActivity)
                    }
                    SettingRow("Picture-in-Picture", pip) { value ->
                        pip = value
                        pipEnabled = value
                        settings.pipEnabled = value
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { checkUpdateManually() }) {
                            Text("Cek update")
                        }
                        val info = availableUpdate
                        if (info != null && updateProgress < 0) {
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Button(onClick = { downloadAndInstall(info) }) {
                                Text("Pasang " + info.versionName)
                            }
                        }
                    }
                    if (updateProgress >= 0) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { updateProgress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Mengunduh " + updateProgress + "%",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    updateStatus?.let { status ->
                        Spacer(Modifier.height(8.dp))
                        Text(status, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "SVIP versi " + BuildConfig.VERSION_NAME,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "YouTube web di WebView sistem, tanpa iklan, " +
                            "background play, dan PiP.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text("Tutup") }
            }
        )
    }

    @Composable
    private fun SettingRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = onChange)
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
        view.addJavascriptInterface(PlaybackBridge(), "SvipBridge")
        installDocumentStartScripts(view)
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

    /**
     * Pasang script sejak document start agar spoof visibilitas berlaku
     * sebelum JavaScript YouTube membaca document.hidden. Bila WebView
     * sistem tidak mendukungnya, fallback injeksi di onPageStarted.
     */
    private fun installDocumentStartScripts(view: WebView) {
        if (!WebViewFeature.isFeatureSupported(
                WebViewFeature.DOCUMENT_START_SCRIPT
            )
        ) {
            return
        }
        try {
            WebViewCompat.addDocumentStartJavaScript(
                view,
                DocumentScripts.VISIBILITY_SCRIPT,
                DocumentScripts.ALLOWED_ORIGINS
            )
            WebViewCompat.addDocumentStartJavaScript(
                view,
                DocumentScripts.AD_PRUNE_SCRIPT,
                DocumentScripts.ALLOWED_ORIGINS
            )
        } catch (e: Exception) {
            // Fallback onPageStarted tetap berjalan.
        }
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

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            if (url != null && isInternalHost(Uri.parse(url).host)) {
                view.evaluateJavascript(DocumentScripts.VISIBILITY_SCRIPT, null)
                if (adblockEnabled) {
                    view.evaluateJavascript(DocumentScripts.AD_PRUNE_SCRIPT, null)
                }
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            CookieManager.getInstance().flush()
            if (url != null && isInternalHost(Uri.parse(url).host)) {
                if (adblockEnabled) {
                    view.evaluateJavascript(AdBlock.COSMETIC_SCRIPT, null)
                }
                view.evaluateJavascript(PlaybackMonitor.SCRIPT, null)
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

        override fun onShowCustomView(
            view: View,
            callback: WebChromeClient.CustomViewCallback
        ) {
            if (fullscreenView != null) {
                callback.onCustomViewHidden()
                return
            }
            fullscreenView = view
            fullscreenCallback = callback
            val decor = window.decorView as FrameLayout
            decor.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        override fun onHideCustomView() {
            exitFullscreen()
        }
    }

    private fun exitFullscreen() {
        val view = fullscreenView ?: return
        val decor = window.decorView as FrameLayout
        decor.removeView(view)
        fullscreenView = null
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            // Masuk PiP membuat Activity pause; tanpa ini audio PiP mati.
            webView?.onResume()
            webView?.resumeTimers()
        }
    }

    inner class PlaybackBridge {
        @JavascriptInterface
        fun onPlaybackState(playing: Boolean, hasVideo: Boolean, title: String) {
            runOnUiThread {
                // Bridge hanya dipercaya dari halaman YouTube/Google.
                val host = webView?.url?.let { Uri.parse(it).host }
                if (!isInternalHost(host)) return@runOnUiThread
                isPlaying = playing
                currentTitle = title.removeSuffix(" - YouTube").trim()
                if (playing) {
                    requestAudioFocus()
                }
                if (backgroundEnabled && hasVideo) {
                    // Pause tidak menghentikan service: notifikasi berubah
                    // jadi dijeda dan user bisa melanjutkan dari latar.
                    PlaybackService.start(this@MainActivity, playing, currentTitle)
                } else if (!hasVideo) {
                    abandonAudioFocus()
                    PlaybackService.stop(this@MainActivity)
                }
            }
        }

        @JavascriptInterface
        fun onAdsBlocked(count: Int) {
            runOnUiThread {
                val host = webView?.url?.let { Uri.parse(it).host }
                if (!isInternalHost(host)) return@runOnUiThread
                if (count in 1..10000) adsPrunedCount += count
            }
        }
    }

    fun togglePlayback() {
        webView?.evaluateJavascript(PlaybackMonitor.TOGGLE_SCRIPT, null)
    }

    fun enterPip() {
        if (!pipEnabled) return
        val toggle = android.app.PendingIntent.getBroadcast(
            this,
            3,
            Intent(PlaybackService.ACTION_TOGGLE).setPackage(packageName),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val action = RemoteAction(
            Icon.createWithResource(
                this,
                if (isPlaying) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                }
            ),
            if (isPlaying) "Jeda" else "Putar",
            if (isPlaying) "Jeda" else "Putar",
            toggle
        )
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(listOf(action))
            .build()
        enterPictureInPictureMode(params)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlaying && pipEnabled && !isInPictureInPictureMode) {
            enterPip()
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
