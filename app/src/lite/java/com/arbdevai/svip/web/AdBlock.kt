package com.arbdevai.svip.web

import android.net.Uri

/**
 * Pemblokir iklan WebView SVIP.
 *
 * Dua lapis: blokir request ke host iklan/tracking yang dikenal, dan
 * script kosmetik yang menyembunyikan slot iklan di halaman. Stream
 * video (googlevideo.com) dan domain login tidak pernah diblokir.
 * Adblock WebView tidak bisa dijamin 100 persen; YouTube bisa mengubah
 * pola iklannya sewaktu-waktu.
 */
object AdBlock {

    private val BLOCKED_SUFFIXES = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagservices.com",
        "googletagmanager.com",
        "google-analytics.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "securepubads.g.doubleclick.net",
        "static.doubleclick.net",
        "ad.doubleclick.net",
        "tpc.googlesyndication.com",
        "www.googleadservices.com"
    )

    private val NEVER_BLOCK_SUFFIXES = listOf(
        "googlevideo.com",
        "ytimg.com",
        "gstatic.com",
        "googleapis.com",
        "googleusercontent.com",
        "accounts.google.com"
    )

    private val BLOCKED_PATH_MARKERS = listOf(
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "/get_midroll_",
        "/adunit"
    )

    /** Jumlah request host/path iklan yang diblokir sesi ini. */
    @Volatile
    var blockedRequestCount: Int = 0
        private set

    fun shouldBlock(uri: Uri): Boolean {
        val host = uri.host?.lowercase() ?: return false
        if (NEVER_BLOCK_SUFFIXES.any { host == it || host.endsWith(".$it") }) {
            return false
        }
        if (BLOCKED_SUFFIXES.any { host == it || host.endsWith(".$it") }) {
            blockedRequestCount++
            return true
        }
        val path = uri.path?.lowercase() ?: return false
        if (host.endsWith("youtube.com") &&
            BLOCKED_PATH_MARKERS.any { path.contains(it) }
        ) {
            blockedRequestCount++
            return true
        }
        return false
    }

    /** Script kosmetik: sembunyikan slot iklan, klik tombol lewati iklan. */
    val COSMETIC_SCRIPT: String = """
        (function() {
          if (window.__svipAdblock) return;
          window.__svipAdblock = true;
          var style = document.createElement('style');
          style.textContent = [
            'ytm-companion-ad-renderer,',
            'ytm-promoted-video-renderer,',
            'ytm-promoted-sparkles-web-renderer,',
            'ytm-display-ad-renderer,',
            'ytm-in-feed-ad-layout-renderer,',
            'ytm-ad-slot-renderer,',
            'ytm-companion-slot-renderer,',
            'ytm-mealbar-promo-renderer,',
            'ytm-banner-promo-renderer,',
            'ytm-statement-banner-renderer,',
            'ytm-background-promo-renderer,',
            '.ytp-ad-player-overlay,',
            '.ytp-ad-action-interstitial,',
            '.ytp-ad-module,',
            '.ytp-ad-overlay-container,',
            '.ytp-ad-text-overlay,',
            '#masthead-ad,',
            '.ad-container { display: none !important; }'
          ].join('');
          (document.head || document.documentElement).appendChild(style);
          setInterval(function() {
            var skip = document.querySelector(
              '.ytp-skip-ad-button, .ytp-ad-skip-button, ' +
              '.ytp-ad-skip-button-modern, button.ytp-skip-ad-button');
            if (skip) { skip.click(); }
            var close = document.querySelector('.ytp-ad-overlay-close-button');
            if (close) { close.click(); }
            var player = document.querySelector('.html5-video-player');
            var video = document.querySelector('video');
            if (player && video &&
                player.classList.contains('ad-showing')) {
              video.muted = true;
              if (isFinite(video.duration) && video.duration > 0) {
                video.currentTime = video.duration;
              }
            }
          }, 500);
        })();
    """.trimIndent()
}
