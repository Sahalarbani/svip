package com.arbdevai.svip

import android.Manifest
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.accounts.AccountManager
import android.content.ClipData
import android.content.ClipboardManager
import android.view.autofill.AutofillManager
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.arbdevai.svip.ui.SvipTheme
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.Autofill
import org.mozilla.geckoview.WebExtension

/**
 * SVIP versi utama: mesin GeckoView (Firefox) membuka YouTube murni
 * layar penuh, tanpa menu/UI tambahan. Background play tujuan utama:
 * sesi Gecko TIDAK pernah dinonaktifkan saat activity berhenti, dan
 * foreground service + MediaSession menjaga proses tetap hidup.
 * Adblock lewat ekstensi bawaan svip-adblock (pruning player
 * response + blokir host iklan), selalu nyala tanpa saklar.
 */
class MainActivity : ComponentActivity() {

    private var geckoView: GeckoView? = null
    private var session: GeckoSession? = null
    private var popupSession: GeckoSession? = null
    private var popupView by mutableStateOf<GeckoView?>(null)
    private var canGoBack: Boolean = false
    private var initialUrl: String = HOME_URL
    private lateinit var settings: SettingsStore

    private var loadProgress by mutableIntStateOf(0)
    private var errorMessage by mutableStateOf<String?>(null)
    private var updateStatus by mutableStateOf<String?>(null)
    private var updateProgress by mutableIntStateOf(-1)
    private var availableUpdate by mutableStateOf<UpdateInfo?>(null)
    private var lastUpdateCheckAttemptMs: Long = 0L
    private var updateCheckRunning: Boolean = false
    private var dismissedUpdateVersion: String? = null
    private var pendingInstallFile: java.io.File? = null
    private var permissionStep by mutableIntStateOf(3)
    private var showAccountPicker by mutableStateOf(false)
    private var accountPickerOffered: Boolean = false

    private var isPlaying: Boolean = false
    private var currentTitle: String = ""
    private var currentChannel: String = ""
    private var currentArtwork: Bitmap? = null
    private var positionMs: Long = 0L
    private var durationMs: Long = 0L
    private var lastServicePushMs: Long = 0L
    private var mediaSession: MediaSession? = null

    private val playbackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                PlaybackService.ACTION_TOGGLE ->
                    if (isPlaying) mediaSession?.pause()
                    else mediaSession?.play()
                PlaybackService.ACTION_PLAY -> mediaSession?.play()
                PlaybackService.ACTION_PAUSE -> mediaSession?.pause()
                PlaybackService.ACTION_NEXT -> mediaSession?.nextTrack()
                PlaybackService.ACTION_PREV -> mediaSession?.previousTrack()
                PlaybackService.ACTION_SEEK -> {
                    val pos = intent.getLongExtra(
                        PlaybackService.EXTRA_POSITION_MS, 0L
                    )
                    mediaSession?.seekTo(pos / 1000.0, false)
                }
                PlaybackService.ACTION_STOP -> {
                    mediaSession?.pause()
                    PlaybackService.stop(this@MainActivity)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsStore(this)
        initialUrl = intent?.data?.toString() ?: HOME_URL
        val filter = IntentFilter().apply {
            addAction(PlaybackService.ACTION_TOGGLE)
            addAction(PlaybackService.ACTION_PLAY)
            addAction(PlaybackService.ACTION_PAUSE)
            addAction(PlaybackService.ACTION_NEXT)
            addAction(PlaybackService.ACTION_PREV)
            addAction(PlaybackService.ACTION_SEEK)
            addAction(PlaybackService.ACTION_STOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                playbackReceiver, filter, Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            registerReceiver(playbackReceiver, filter)
        }
        permissionStep = nextPermissionStep()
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.toString()?.let { url -> session?.loadUri(url) }
    }

    override fun onResume() {
        super.onResume()
        session?.setActive(true)
        if (::settings.isInitialized) {
            permissionStep = nextPermissionStep()
            val pending = pendingInstallFile
            if (pending != null && pending.exists() &&
                packageManager.canRequestPackageInstalls()
            ) {
                pendingInstallFile = null
                UpdateManager.install(this, pending)
            }
            maybeAutoCheckUpdate()
        }
    }

    // Background play: onPause/onStop SENGAJA tidak menonaktifkan
    // sesi Gecko. Chromium WebView men-suspend media di titik ini
    // (terbukti log DevMCP v1.1.2); Gecko dibiarkan tetap aktif dan
    // foreground service menjaga prosesnya.
    override fun onPause() {
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(playbackReceiver)
        } catch (e: Exception) {
            // Receiver sudah terlepas.
        }
        PlaybackService.stop(this)
        popupSession?.close()
        session?.close()
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlaying && !isInPictureInPictureMode) {
            enterPip()
        }
    }

    private fun enterPip() {
        try {
            val toggle = RemoteAction(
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
                android.app.PendingIntent.getBroadcast(
                    this, 1,
                    Intent(PlaybackService.ACTION_TOGGLE)
                        .setPackage(packageName),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                        android.app.PendingIntent.FLAG_IMMUTABLE
                )
            )
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .setActions(listOf(toggle))
                .build()
            enterPictureInPictureMode(params)
        } catch (e: Exception) {
            // PiP tidak tersedia: background play tetap jalan.
        }
    }

    private fun runtime(): GeckoRuntime {
        return GeckoRuntimeHolder.getOrCreate(this)
    }

    private fun createSession(): GeckoSession {
        // suspendMediaWhenInactive=false: Gecko tidak menangguhkan
        // media saat sesi tidak aktif di latar (default-nya true dan
        // itulah salah satu penyebab background mati).
        val newSession = GeckoSession(
            GeckoSessionSettings.Builder()
                .suspendMediaWhenInactive(false)
                .allowJavascript(true)
                .build()
        )
        newSession.navigationDelegate = object :
            GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate
                    .ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (url != null &&
                    url.contains("accounts.google.com") &&
                    !accountPickerOffered
                ) {
                    accountPickerOffered = true
                    showAccountPicker = true
                }
            }

            override fun onCanGoBack(
                session: GeckoSession,
                canGoBack: Boolean
            ) {
                this@MainActivity.canGoBack = canGoBack
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                val uri = Uri.parse(request.uri)
                val scheme = uri.scheme?.lowercase()
                if (scheme != "http" && scheme != "https" &&
                    scheme != "about" && scheme != "data" &&
                    scheme != "blob"
                ) {
                    // Scheme aplikasi lain: serahkan ke sistem bila ada.
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, uri).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                        )
                    } catch (e: Exception) {
                        // Tidak ada aplikasi tujuan: abaikan.
                    }
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String
            ): GeckoResult<GeckoSession>? {
                // Popup (mis. login Google): sesi baru dalam dialog.
                val popup = GeckoSession()
                popupSession = popup
                popup.open(runtime())
                val view = GeckoView(this@MainActivity)
                view.setSession(popup)
                popupView = view
                return GeckoResult.fromValue(popup)
            }
        }
        newSession.contentDelegate = object :
            GeckoSession.ContentDelegate {
            override fun onTitleChange(
                session: GeckoSession,
                title: String?
            ) {
                if (!title.isNullOrBlank() && currentTitle.isBlank()) {
                    currentTitle = title
                }
            }

            override fun onFullScreen(
                session: GeckoSession,
                fullScreen: Boolean
            ) {
                setFullscreen(fullScreen)
            }

            override fun onCloseRequest(session: GeckoSession) {
                if (session == popupSession) {
                    popupView = null
                    popupSession?.close()
                    popupSession = null
                }
            }

            override fun onCrash(session: GeckoSession) {
                errorMessage =
                    "Mesin Gecko berhenti. Ketuk Coba lagi untuk memuat ulang."
            }
        }
        newSession.progressDelegate = object :
            GeckoSession.ProgressDelegate {
            override fun onProgressChange(
                session: GeckoSession,
                progress: Int
            ) {
                loadProgress = progress
            }

            override fun onPageStart(session: GeckoSession, url: String) {
                errorMessage = null
            }
        }
        newSession.mediaSessionDelegate = object :
            MediaSession.Delegate {
            override fun onActivated(
                session: GeckoSession,
                mediaSession: MediaSession
            ) {
                this@MainActivity.mediaSession = mediaSession
            }

            override fun onDeactivated(
                session: GeckoSession,
                mediaSession: MediaSession
            ) {
                if (this@MainActivity.mediaSession == mediaSession) {
                    this@MainActivity.mediaSession = null
                }
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                metadata: MediaSession.Metadata
            ) {
                this@MainActivity.mediaSession = mediaSession
                if (!metadata.title.isNullOrBlank()) {
                    currentTitle = metadata.title.orEmpty()
                }
                if (!metadata.artist.isNullOrBlank()) {
                    currentChannel = metadata.artist.orEmpty()
                }
                metadata.artwork?.getBitmap(512)?.accept { bitmap ->
                    if (bitmap != null) {
                        currentArtwork = bitmap
                        pushPlaybackService(force = true)
                    }
                }
                pushPlaybackService(force = true)
            }

            override fun onPlay(
                session: GeckoSession,
                mediaSession: MediaSession
            ) {
                this@MainActivity.mediaSession = mediaSession
                isPlaying = true
                pushPlaybackService(force = true)
            }

            override fun onPause(
                session: GeckoSession,
                mediaSession: MediaSession
            ) {
                this@MainActivity.mediaSession = mediaSession
                isPlaying = false
                pushPlaybackService(force = true)
            }

            override fun onStop(
                session: GeckoSession,
                mediaSession: MediaSession
            ) {
                this@MainActivity.mediaSession = mediaSession
                isPlaying = false
                pushPlaybackService(force = true)
            }

            override fun onPositionState(
                session: GeckoSession,
                mediaSession: MediaSession,
                state: MediaSession.PositionState
            ) {
                positionMs = (state.position * 1000).toLong()
                durationMs = (state.duration * 1000).toLong()
                pushPlaybackService(force = false)
            }
        }
        // Autofill Android: password manager/passkey sistem bisa
        // mengisi form login Google. Cookie Chrome TIDAK bisa
        // dipindah ke Gecko; ini jalur sah terdekat.
        newSession.autofillDelegate = object : Autofill.Delegate {
            override fun onSessionStart(session: GeckoSession) {
                val view = geckoView ?: return
                try {
                    getSystemService(AutofillManager::class.java)
                        ?.requestAutofill(view)
                } catch (e: Exception) {
                    // Autofill tidak tersedia: ketik manual tetap bisa.
                }
            }

            override fun onNodeFocus(
                session: GeckoSession,
                node: Autofill.Node,
                data: Autofill.NodeData
            ) {
                val view = geckoView ?: return
                try {
                    getSystemService(AutofillManager::class.java)
                        ?.notifyViewEntered(view)
                } catch (e: Exception) {
                    // Abaikan.
                }
            }

            override fun onSessionCommit(
                session: GeckoSession,
                node: Autofill.Node,
                data: Autofill.NodeData
            ) {
                val view = geckoView ?: return
                try {
                    getSystemService(AutofillManager::class.java)
                        ?.notifyViewExited(view)
                } catch (e: Exception) {
                    // Abaikan.
                }
            }

            override fun onSessionCancel(session: GeckoSession) {
                val view = geckoView ?: return
                try {
                    getSystemService(AutofillManager::class.java)
                        ?.notifyViewExited(view)
                } catch (e: Exception) {
                    // Abaikan.
                }
            }
        }
        newSession.open(runtime())
        newSession.setActive(true)
        return newSession
    }

    private fun pushPlaybackService(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastServicePushMs < 5000L) return
        lastServicePushMs = now
        PlaybackService.start(
            context = this,
            playing = isPlaying,
            title = currentTitle,
            channel = currentChannel,
            artwork = "",
            positionMs = positionMs,
            durationMs = durationMs,
            artworkBitmap = currentArtwork
        )
    }

    private fun setFullscreen(fullScreen: Boolean) {
        val controller = WindowInsetsControllerCompat(
            window, window.decorView
        )
        if (fullScreen) {
            requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            WindowCompat.setDecorFitsSystemWindows(window, false)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat
                    .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            WindowCompat.setDecorFitsSystemWindows(window, true)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    @Composable
    private fun SvipScreen() {
        BackHandler {
            when {
                popupView != null -> {
                    popupView = null
                    popupSession?.close()
                    popupSession = null
                }
                canGoBack -> session?.goBack()
                else -> finish()
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    val view = GeckoView(context)
                    view.setAutofillEnabled(true)
                    geckoView = view
                    val newSession = createSession()
                    session = newSession
                    view.setSession(newSession)
                    // Pasang ekstensi adblock/background DULU, baru
                    // muat YouTube. Memuat halaman sebelum ekstensi
                    // siap membuat content script tidak pernah jalan
                    // di halaman pertama (iklan lolos, spoof
                    // visibilitas tidak terpasang).
                    var loaded = false
                    val loadOnce = {
                        if (!loaded) {
                            loaded = true
                            newSession.loadUri(initialUrl)
                        }
                    }
                    GeckoRuntimeHolder.ensureExtension(this@MainActivity) {
                        runOnUiThread { loadOnce() }
                    }
                    android.os.Handler(android.os.Looper.getMainLooper())
                        .postDelayed({ loadOnce() }, 4000)
                    view
                }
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
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .background(Color(0xCC121212), RoundedCornerShape(16.dp))
                        .padding(20.dp)
                ) {
                    Text(message, color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        errorMessage = null
                        session?.reload()
                    }) {
                        Text("Coba lagi")
                    }
                }
            }
        }
        UpdateDialog()
        PermissionDialog()
        AccountPickerDialog()
        popupView?.let { popup ->
            Dialog(onDismissRequest = {
                popupView = null
                popupSession?.close()
                popupSession = null
            }) {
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
    private fun AccountPickerDialog() {
        if (!showAccountPicker) return
        AlertDialog(
            onDismissRequest = { showAccountPicker = false },
            title = { Text("Login lebih cepat") },
            text = {
                Text(
                    "Pilih email dari akun di HP ini, tidak perlu " +
                        "mengetik. Setelah itu kamu tinggal verifikasi " +
                        "atau isi password sekali. Sesi Chrome tidak " +
                        "bisa dipindah ke SVIP, tetapi setelah sekali " +
                        "masuk, login tersimpan di SVIP."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showAccountPicker = false
                    launchAccountPicker()
                }) { Text("Pilih email") }
            },
            dismissButton = {
                TextButton(onClick = { showAccountPicker = false }) {
                    Text("Ketik manual")
                }
            }
        )
    }

    private fun launchAccountPicker() {
        try {
            val intent = AccountManager.newChooseAccountIntent(
                null, null, arrayOf("com.google"), null, null, null, null
            )
            startActivityForResult(intent, REQUEST_ACCOUNT_PICKER)
        } catch (e: Exception) {
            // Picker tidak tersedia di ROM ini: ketik manual.
        }
    }

    @Deprecated("Account picker result")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_ACCOUNT_PICKER) return
        val email = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            ?: return
        // Kirim ke ekstensi untuk diisi ke form. Clipboard HANYA
        // bila port ekstensi tidak tersambung; menyalin selalu
        // membuat user mengira itu jalur utamanya (terbukti
        // sampah di HP 2026-12-23).
        val sent = GeckoRuntimeHolder.sendEmailToExtension(email)
        android.util.Log.i(
            "SVIPUpdate",
            "email picker dipilih, terkirim ke ekstensi=" + sent
        )
        if (sent) return
        try {
            val clipboard =
                getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("email", email)
            )
        } catch (e: Exception) {
            // Clipboard tidak tersedia.
        }
    }

    // ---- Update diam-diam tiap buka, popup hanya bila ada baru ----

    private fun maybeAutoCheckUpdate() {
        if (settings.lastSeenVersionCode != BuildConfig.VERSION_CODE) {
            settings.lastSeenVersionCode = BuildConfig.VERSION_CODE
            settings.lastUpdateCheckMs = 0L
            lastUpdateCheckAttemptMs = 0L
        }
        val now = System.currentTimeMillis()
        if (updateCheckRunning) return
        if (now - lastUpdateCheckAttemptMs < 60L * 1000L) return
        lastUpdateCheckAttemptMs = now
        settings.lastUpdateCheckMs = now
        updateCheckRunning = true
        Thread {
            val info = try {
                UpdateManager.checkLatest()
            } catch (e: Exception) {
                android.util.Log.w("SVIPUpdate", "cek update exception", e)
                null
            }
            runOnUiThread {
                updateCheckRunning = false
                if (info != null &&
                    info.versionName != dismissedUpdateVersion
                ) {
                    availableUpdate = info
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
                    updateStatus =
                        "Unduhan terverifikasi, membuka installer..."
                    if (!packageManager.canRequestPackageInstalls()) {
                        pendingInstallFile = file
                    }
                    UpdateManager.install(this, file)
                } else {
                    updateStatus =
                        "Unduhan gagal atau tidak terverifikasi. Coba lagi."
                }
            }
        }.start()
    }

    @Composable
    private fun UpdateDialog() {
        val info = availableUpdate ?: return
        AlertDialog(
            onDismissRequest = {
                if (updateProgress < 0) {
                    dismissedUpdateVersion = info.versionName
                    availableUpdate = null
                }
            },
            title = { Text("Update SVIP tersedia") },
            text = {
                Column {
                    Text(
                        "Versi " + info.versionName + " sudah tersedia. " +
                            "Pasang sekarang?"
                    )
                    if (updateProgress >= 0) {
                        Spacer(Modifier.height(12.dp))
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
                        Text(
                            status,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                if (updateProgress < 0) {
                    Button(onClick = { downloadAndInstall(info) }) {
                        Text("Update")
                    }
                }
            },
            dismissButton = {
                if (updateProgress < 0) {
                    TextButton(onClick = {
                        dismissedUpdateVersion = info.versionName
                        availableUpdate = null
                    }) {
                        Text("Nanti")
                    }
                }
            }
        )
    }

    // ---- Izin di awal, sekali, bahasa awam ----

    private fun nextPermissionStep(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !settings.askedNotificationPermission
        ) {
            return 0
        }
        if (!packageManager.canRequestPackageInstalls() &&
            !settings.askedInstallPermission
        ) {
            return 1
        }
        val power = getSystemService(PowerManager::class.java)
        if (power != null &&
            !power.isIgnoringBatteryOptimizations(packageName) &&
            !settings.askedBatteryPermission
        ) {
            return 2
        }
        return 3
    }

    @Composable
    private fun PermissionDialog() {
        val step = permissionStep
        if (step >= 3) return
        val title: String
        val body: String
        when (step) {
            0 -> {
                title = "Izinkan notifikasi?"
                body = "Agar tombol putar/jeda muncul saat musik diputar " +
                    "di latar belakang, SVIP butuh izin notifikasi."
            }
            1 -> {
                title = "Izinkan pasang update?"
                body = "Agar SVIP bisa memasang update-nya sendiri tanpa " +
                    "kamu unduh manual, izinkan pemasangan aplikasi " +
                    "untuk SVIP."
            }
            else -> {
                title = "Izinkan jalan di latar?"
                body = "Agar musik tidak dimatikan sistem saat layar mati, " +
                    "SVIP perlu pengecualian optimasi baterai."
            }
        }
        AlertDialog(
            onDismissRequest = { skipPermissionStep(step) },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                Button(onClick = { grantPermissionStep(step) }) {
                    Text("Izinkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { skipPermissionStep(step) }) {
                    Text("Nanti")
                }
            }
        )
    }

    private fun markPermissionAsked(step: Int) {
        when (step) {
            0 -> settings.askedNotificationPermission = true
            1 -> settings.askedInstallPermission = true
            else -> settings.askedBatteryPermission = true
        }
    }

    private fun skipPermissionStep(step: Int) {
        markPermissionAsked(step)
        permissionStep = nextPermissionStep()
    }

    private fun grantPermissionStep(step: Int) {
        markPermissionAsked(step)
        try {
            when (step) {
                0 -> requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10
                )
                1 -> startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + packageName)
                    )
                )
                else -> startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + packageName)
                    )
                )
            }
        } catch (e: Exception) {
            // Layar izin tidak tersedia di ROM ini; lanjut saja.
        }
        permissionStep = nextPermissionStep()
    }

    companion object {
        private const val HOME_URL = "https://m.youtube.com/"
        private const val REQUEST_ACCOUNT_PICKER = 42
    }
}

/**
 * Satu GeckoRuntime per proses (batas API GeckoView). Ekstensi
 * adblock bawaan dipasang sekali saat runtime dibuat; kegagalan
 * pemasangan dicatat diam-diam dan tidak menghalangi pemutaran
 * (status jujur di docs/STATE.md, pending uji HP).
 */
object GeckoRuntimeHolder {

    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var extensionReady: Boolean = false

    @Volatile
    private var extensionPort: WebExtension.Port? = null

    fun sendEmailToExtension(email: String): Boolean {
        val port = extensionPort ?: return false
        return try {
            port.postMessage(
                org.json.JSONObject().put("email", email)
            )
            true
        } catch (e: Exception) {
            android.util.Log.w(
                "SVIPUpdate", "kirim email ke ekstensi gagal", e
            )
            false
        }
    }

    /**
     * Pastikan ekstensi bawaan svip-adblock terpasang sebelum
     * halaman pertama dimuat. Callback selalu dipanggil (sukses
     * maupun gagal) agar pemuatan tidak menggantung.
     */
    fun ensureExtension(context: Context, onReady: () -> Unit) {
        if (extensionReady) {
            onReady()
            return
        }
        try {
            getOrCreate(context).webExtensionController
                .ensureBuiltIn(
                    "resource://android/assets/extensions/svip-adblock/",
                    "svip-adblock@arbdevai"
                )
                .accept(
                    { extension ->
                        if (extension != null) {
                            val controller =
                                getOrCreate(context).webExtensionController
                            controller.setAllowedInPrivateBrowsing(
                                extension, true
                            )
                            extension.setMessageDelegate(
                                object : WebExtension.MessageDelegate {
                                    override fun onConnect(
                                        port: WebExtension.Port
                                    ) {
                                        extensionPort = port
                                    }
                                },
                                "svip"
                            )
                        }
                        android.util.Log.i(
                            "SVIPUpdate",
                            "ekstensi aktif versi=" +
                                (extension?.metaData?.version ?: "?")
                        )
                        extensionReady = true
                        onReady()
                    },
                    {
                        // Gagal pasang: lanjut muat, adblock tidak
                        // diklaim bekerja (dicatat di STATE.md).
                        onReady()
                    }
                )
        } catch (e: Exception) {
            onReady()
        }
    }

    fun getOrCreate(context: Context): GeckoRuntime {
        runtime?.let { return it }
        return synchronized(this) {
            runtime ?: create(context.applicationContext)
                .also { runtime = it }
        }
    }

    private fun create(appContext: Context): GeckoRuntime {
        val settings = GeckoRuntimeSettings.Builder()
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .cookieBehavior(
                        ContentBlocking.CookieBehavior
                            .ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
                    )
                    .build()
            )
            .javaScriptEnabled(true)
            .loginAutofillEnabled(true)
            .build()
        return GeckoRuntime.create(appContext, settings)
    }
}
