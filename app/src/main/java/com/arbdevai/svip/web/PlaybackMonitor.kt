package com.arbdevai.svip.web

/**
 * Script pemantau status putar. Hanya disuntikkan pada halaman YouTube.
 * Melapor ke bridge Android hanya saat status berubah.
 */
object PlaybackMonitor {
    val SCRIPT: String = """
        (function() {
          if (window.__svipMonitor) return;
          window.__svipMonitor = true;
          var last = null;
          setInterval(function() {
            var v = document.querySelector('video');
            var playing = !!(v && !v.paused && !v.ended && v.readyState > 2);
            var hasVideo = !!(v && v.duration > 0 &&
              (playing || v.currentTime > 0));
            var title = document.title || '';
            var key = playing + '|' + hasVideo + '|' + title;
            if (key !== last) {
              last = key;
              if (window.SvipBridge) {
                window.SvipBridge.onPlaybackState(playing, hasVideo, title);
              }
            }
          }, 1000);
        })();
    """.trimIndent()

    const val TOGGLE_SCRIPT: String =
        "(function(){var v=document.querySelector('video');" +
            "if(v){if(v.paused){v.play();}else{v.pause();}}})();"

    const val PAUSE_SCRIPT: String =
        "(function(){var v=document.querySelector('video');if(v){v.pause();}})();"
}
