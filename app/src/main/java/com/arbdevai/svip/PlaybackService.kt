package com.arbdevai.svip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import java.net.URL

/**
 * Foreground service media SVIP. Aplikasi terdeteksi sebagai media player
 * Android lewat MediaSessionCompat: bisa dikontrol dari notifikasi media,
 * lock screen, panel media Quick Settings, dan tombol headset/Bluetooth.
 * Metadata (judul, channel, thumbnail, posisi, durasi) berasal dari video
 * nyata di WebView lewat JS bridge; bila belum tersedia, tampil "SVIP".
 *
 * Service tidak berhenti hanya karena pause; berhenti lewat tombol
 * Berhenti, tidak ada video, atau proses dimatikan sistem.
 */
class PlaybackService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSessionCompat? = null
    private var artworkBitmap: Bitmap? = null
    private var artworkUrl: String = ""
    private var lastPlaying: Boolean = false
    private var lastTitle: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        mediaSession = MediaSessionCompat(this, "SVIP").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = broadcast(ACTION_PLAY)
                override fun onPause() = broadcast(ACTION_PAUSE)
                override fun onStop() = broadcast(ACTION_STOP)
                override fun onSkipToNext() = broadcast(ACTION_NEXT)
                override fun onSkipToPrevious() = broadcast(ACTION_PREV)
                override fun onSeekTo(pos: Long) {
                    sendBroadcast(
                        Intent(ACTION_SEEK).setPackage(packageName)
                            .putExtra(EXTRA_POSITION_MS, pos)
                    )
                }
            })
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val playing = intent?.getBooleanExtra(EXTRA_PLAYING, true) ?: true
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val channel = intent?.getStringExtra(EXTRA_CHANNEL).orEmpty()
        val artwork = intent?.getStringExtra(EXTRA_ARTWORK).orEmpty()
        val positionMs = intent?.getLongExtra(EXTRA_POSITION_MS, 0L) ?: 0L
        val durationMs = intent?.getLongExtra(EXTRA_DURATION_MS, 0L) ?: 0L
        lastPlaying = playing
        lastTitle = title
        // Artwork bitmap langsung (Gecko MediaSession memberi bitmap,
        // bukan URL). Bila ada, pakai dan jangan unduh URL.
        val bitmapExtra: Bitmap? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_ARTWORK_BITMAP, Bitmap::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_ARTWORK_BITMAP) as? Bitmap
        }
        if (bitmapExtra != null) artworkBitmap = bitmapExtra
        updateMediaSession(playing, title, channel, artwork, positionMs, durationMs)
        val notification = buildNotification(playing, title, channel)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        updateWakeLock(playing)
        maybeLoadArtwork(artwork)
        return START_STICKY
    }

    override fun onDestroy() {
        updateWakeLock(false)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun maybeLoadArtwork(url: String) {
        if (url.isBlank() || url == artworkUrl) return
        artworkUrl = url
        Thread {
            val bitmap = try {
                URL(url).openStream().use { BitmapFactory.decodeStream(it) }
            } catch (e: Exception) {
                null
            }
            if (bitmap != null && artworkUrl == url) {
                artworkBitmap = bitmap
                // Perbarui metadata + notifikasi dengan artwork nyata.
                val session = mediaSession
                if (session != null) {
                    val current = session.controller.metadata
                    val builder = MediaMetadataCompat.Builder(current)
                    builder.putBitmap(
                        MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap
                    )
                    builder.putBitmap(
                        MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, bitmap
                    )
                    session.setMetadata(builder.build())
                }
                val manager = getSystemService(NotificationManager::class.java)
                manager.notify(
                    NOTIFICATION_ID,
                    buildNotification(lastPlaying, lastTitle, "")
                )
            }
        }.start()
    }

    private fun updateWakeLock(playing: Boolean) {
        if (playing) {
            if (wakeLock == null) {
                val power = getSystemService(PowerManager::class.java)
                wakeLock = power.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "SVIP:playback"
                ).apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(4L * 60L * 60L * 1000L)
        } else {
            try {
                if (wakeLock?.isHeld == true) wakeLock?.release()
            } catch (e: Exception) {
                // WakeLock sudah terlepas.
            }
        }
    }

    private fun updateMediaSession(
        playing: Boolean,
        title: String,
        channel: String,
        artwork: String,
        positionMs: Long,
        durationMs: Long
    ) {
        val session = mediaSession ?: return
        val metadata = MediaMetadataCompat.Builder()
            .putString(
                MediaMetadataCompat.METADATA_KEY_TITLE,
                title.ifBlank { "SVIP" }
            )
            .putString(
                MediaMetadataCompat.METADATA_KEY_ARTIST,
                channel.ifBlank { "YouTube" }
            )
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "YouTube")
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
        if (artwork.isNotBlank()) {
            metadata.putString(
                MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, artwork
            )
            metadata.putString(
                MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI, artwork
            )
        }
        artworkBitmap?.let { bitmap ->
            metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap)
            metadata.putBitmap(
                MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, bitmap
            )
        }
        session.setMetadata(metadata.build())
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_STOP or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackStateCompat.ACTION_SEEK_TO
                )
                .setState(
                    if (playing) {
                        PlaybackStateCompat.STATE_PLAYING
                    } else {
                        PlaybackStateCompat.STATE_PAUSED
                    },
                    positionMs,
                    if (playing) 1f else 0f,
                    SystemClock.elapsedRealtime()
                )
                .build()
        )
    }

    private fun broadcast(action: String) {
        sendBroadcast(Intent(action).setPackage(packageName))
    }

    private fun actionIntent(requestCode: Int, action: String): PendingIntent {
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            Intent(action).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(
        playing: Boolean,
        title: String,
        channel: String
    ): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Pemutaran SVIP",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Kontrol putar latar belakang SVIP" }
            )
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.ifBlank { "SVIP" })
            .setContentText(channel.ifBlank { if (playing) "Sedang diputar" else "Dijeda" })
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_previous,
                "Sebelumnya",
                actionIntent(4, ACTION_PREV)
            )
            .addAction(
                if (playing) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                if (playing) "Jeda" else "Putar",
                actionIntent(1, ACTION_TOGGLE)
            )
            .addAction(
                android.R.drawable.ic_media_next,
                "Berikutnya",
                actionIntent(5, ACTION_NEXT)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Berhenti",
                actionIntent(2, ACTION_STOP)
            )
        artworkBitmap?.let { builder.setLargeIcon(it) }
        mediaSession?.let { session ->
            builder.setStyle(
                MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        return builder.build()
    }

    companion object {
        const val ACTION_TOGGLE = "com.arbdevai.svip.action.TOGGLE_PLAYBACK"
        const val ACTION_PLAY = "com.arbdevai.svip.action.PLAY"
        const val ACTION_PAUSE = "com.arbdevai.svip.action.PAUSE"
        const val ACTION_NEXT = "com.arbdevai.svip.action.NEXT"
        const val ACTION_PREV = "com.arbdevai.svip.action.PREV"
        const val ACTION_SEEK = "com.arbdevai.svip.action.SEEK"
        const val ACTION_STOP = "com.arbdevai.svip.action.STOP_PLAYBACK"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_ARTWORK_BITMAP = "artwork_bitmap"
        private const val CHANNEL_ID = "svip_playback"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_PLAYING = "playing"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_CHANNEL = "channel"
        private const val EXTRA_ARTWORK = "artwork"
        private const val EXTRA_DURATION_MS = "duration_ms"

        fun start(
            context: Context,
            playing: Boolean,
            title: String,
            channel: String = "",
            artwork: String = "",
            positionMs: Long = 0L,
            durationMs: Long = 0L,
            artworkBitmap: Bitmap? = null
        ) {
            val intent = Intent(context, PlaybackService::class.java).apply {
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_CHANNEL, channel)
                putExtra(EXTRA_ARTWORK, artwork)
                putExtra(EXTRA_POSITION_MS, positionMs)
                putExtra(EXTRA_DURATION_MS, durationMs)
                if (artworkBitmap != null) {
                    putExtra(EXTRA_ARTWORK_BITMAP, artworkBitmap)
                }
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                try {
                    context.startService(intent)
                } catch (ignored: Exception) {
                    // Service tidak bisa dimulai sekarang.
                }
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }
}
