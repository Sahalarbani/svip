package com.arbdevai.svip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

/**
 * Foreground service yang menjaga proses SVIP hidup saat video berputar
 * di latar belakang. WebView tetap di Activity; service ini menahan
 * proses, memegang WakeLock parsial selama berputar (layar mati tidak
 * menghentikan CPU/audio), menyediakan MediaSession untuk kontrol
 * lockscreen, dan menampilkan notifikasi kontrol.
 *
 * Service TIDAK berhenti hanya karena video pause: notifikasi berubah
 * jadi status dijeda agar user bisa melanjutkan dari latar. Berhenti
 * hanya lewat tombol Berhenti, tidak ada video, atau fitur dimatikan.
 */
class PlaybackService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val playing = intent?.getBooleanExtra(EXTRA_PLAYING, true) ?: true
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val notification = buildNotification(playing, title)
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
        updateMediaSession(playing, title)
        return START_STICKY
    }

    override fun onDestroy() {
        updateWakeLock(false)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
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
            // Batas 4 jam agar tidak menguras baterai bila proses macet.
            wakeLock?.acquire(4L * 60L * 60L * 1000L)
        } else {
            try {
                if (wakeLock?.isHeld == true) wakeLock?.release()
            } catch (e: Exception) {
                // WakeLock sudah terlepas.
            }
        }
    }

    private fun updateMediaSession(playing: Boolean, title: String) {
        if (mediaSession == null) {
            mediaSession = MediaSession(this, "SVIP").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() = broadcast(ACTION_TOGGLE)
                    override fun onPause() = broadcast(ACTION_TOGGLE)
                    override fun onStop() = broadcast(ACTION_STOP)
                })
                isActive = true
            }
        }
        val session = mediaSession ?: return
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(
                    MediaMetadata.METADATA_KEY_TITLE,
                    title.ifBlank { "SVIP" }
                )
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "YouTube")
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP
                )
                .setState(
                    if (playing) {
                        PlaybackState.STATE_PLAYING
                    } else {
                        PlaybackState.STATE_PAUSED
                    },
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (playing) 1f else 0f
                )
                .build()
        )
    }

    private fun broadcast(action: String) {
        sendBroadcast(Intent(action).setPackage(packageName))
    }

    private fun buildNotification(playing: Boolean, title: String): Notification {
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
        val toggleIntent = PendingIntent.getBroadcast(
            this,
            1,
            Intent(ACTION_TOGGLE).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getBroadcast(
            this,
            2,
            Intent(ACTION_STOP).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.ifBlank { "SVIP" })
            .setContentText(if (playing) "Sedang diputar" else "Dijeda")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                if (playing) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                if (playing) "Jeda" else "Putar",
                toggleIntent
            )
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Berhenti", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_TOGGLE = "com.arbdevai.svip.action.TOGGLE_PLAYBACK"
        const val ACTION_STOP = "com.arbdevai.svip.action.STOP_PLAYBACK"
        private const val CHANNEL_ID = "svip_playback"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_PLAYING = "playing"
        private const val EXTRA_TITLE = "title"

        fun start(context: Context, playing: Boolean, title: String) {
            val intent = Intent(context, PlaybackService::class.java).apply {
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_TITLE, title)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Android 12+ melarang start FGS dari latar pada kondisi
                // tertentu. Bila service sudah jalan, startService biasa
                // masih bisa memperbaruinya; bila tidak, jangan crash.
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
