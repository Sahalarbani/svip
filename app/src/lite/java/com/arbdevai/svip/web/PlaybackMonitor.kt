package com.arbdevai.svip.web

/**
 * Script pemantau status putar + metadata nyata video yang sedang diputar
 * (judul, channel, thumbnail, posisi, durasi) untuk MediaSession sistem.
 * Hanya disuntikkan pada halaman YouTube. Melapor saat berubah; posisi
 * dilaporkan per detik agar panel media sistem akurat.
 */
object PlaybackMonitor {
    val SCRIPT: String = """
        (function() {
          if (window.__svipMonitor) return;
          window.__svipMonitor = true;
          var last = null;
          function meta() {
            var title = document.title || '';
            var channel = '';
            var artwork = '';
            try {
              var ms = navigator.mediaSession;
              if (ms && ms.metadata) {
                if (ms.metadata.title) title = ms.metadata.title;
                if (ms.metadata.artist) channel = ms.metadata.artist;
                if (ms.metadata.artwork && ms.metadata.artwork.length) {
                  artwork = ms.metadata.artwork[
                    ms.metadata.artwork.length - 1].src || '';
                }
              }
            } catch (e) {}
            if (!channel) {
              var el = document.querySelector(
                'ytm-slim-owner-renderer .slim-owner-channel-name, ' +
                '.ytp-title-channel-name, [itemprop="author"] [itemprop="name"]');
              if (el) channel = (el.textContent || el.getAttribute('content') || '').trim();
            }
            if (!artwork) {
              var og = document.querySelector('meta[property="og:image"]');
              if (og) artwork = og.getAttribute('content') || '';
            }
            if (!artwork) {
              var m = location.search.match(/[?&]v=([\w-]{6,})/);
              if (m) {
                artwork = 'https://i.ytimg.com/vi/' + m[1] + '/hqdefault.jpg';
              }
            }
            return { title: title, channel: channel, artwork: artwork };
          }
          setInterval(function() {
            var v = document.querySelector('video');
            var playing = !!(v && !v.paused && !v.ended && v.readyState > 2);
            var hasVideo = !!(v && v.duration > 0 &&
              (playing || v.currentTime > 0));
            var info = meta();
            var positionMs = v ? Math.floor(v.currentTime * 1000) : 0;
            var durationMs = (v && isFinite(v.duration)) ?
              Math.floor(v.duration * 1000) : 0;
            var key = playing + '|' + hasVideo + '|' + info.title + '|' +
              info.channel + '|' + info.artwork + '|' +
              Math.floor(positionMs / 1000) + '|' + durationMs;
            if (key !== last) {
              last = key;
              if (window.SvipBridge) {
                window.SvipBridge.onPlaybackState(
                  playing, hasVideo, info.title, info.channel,
                  info.artwork, positionMs, durationMs);
              }
            }
          }, 1000);
        })();
    """.trimIndent()

    const val TOGGLE_SCRIPT: String =
        "(function(){var v=document.querySelector('video');" +
            "if(v){if(v.paused){v.play();}else{v.pause();}}})();"

    const val PLAY_SCRIPT: String =
        "(function(){var v=document.querySelector('video');if(v){v.play();}})();"

    const val PAUSE_SCRIPT: String =
        "(function(){var v=document.querySelector('video');if(v){v.pause();}})();"

    const val NEXT_SCRIPT: String =
        "(function(){var b=document.querySelector(" +
            "'.ytp-next-button, a.ytp-next-button, " +
            "[aria-label=\"Berikutnya\"], [aria-label=\"Next\"]');" +
            "if(b){b.click();return;}" +
            "var v=document.querySelector('video');" +
            "if(v&&isFinite(v.duration)){v.currentTime=v.duration;}})();"

    const val PREV_SCRIPT: String =
        "(function(){var b=document.querySelector(" +
            "'.ytp-prev-button, [aria-label=\"Sebelumnya\"], " +
            "[aria-label=\"Previous\"]');" +
            "if(b){b.click();return;}" +
            "var v=document.querySelector('video');" +
            "if(v){v.currentTime=0;}})();"

    fun seekScript(positionMs: Long): String =
        "(function(){var v=document.querySelector('video');" +
            "if(v){v.currentTime=" + (positionMs / 1000.0) + ";}})();"
}
