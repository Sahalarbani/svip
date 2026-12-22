package com.arbdevai.svip.web

/**
 * Script yang disuntikkan sejak document start (sebelum JavaScript halaman)
 * lewat AndroidX WebKit bila WebView mendukungnya.
 *
 * Akar masalah v1.0.0: YouTube memakai Page Visibility API untuk pause
 * otomatis saat halaman dianggap tersembunyi (aplikasi diminimize, layar
 * mati, masuk PiP). Tanpa spoof ini foreground service saja tidak cukup:
 * video berhenti, monitor melapor pause, service ikut berhenti.
 */
object DocumentScripts {

    /**
     * Membuat halaman selalu merasa terlihat, selama fitur background
     * aktif (localStorage svip_background != "0"). Teknik yang sama dipakai
     * ekstensi background-play YouTube: override document.hidden /
     * visibilityState dan cegat event visibilitychange di fase capture
     * sebelum listener halaman menerimanya.
     */
    val VISIBILITY_SCRIPT: String = """
        (function() {
          try {
            if (window.localStorage &&
                window.localStorage.getItem('svip_background') === '0') {
              return;
            }
          } catch (e) {}
          if (window.__svipVisibility) return;
          window.__svipVisibility = true;
          try {
            Object.defineProperty(document, 'hidden', {
              configurable: true,
              get: function() { return false; }
            });
            Object.defineProperty(document, 'visibilityState', {
              configurable: true,
              get: function() { return 'visible'; }
            });
            Object.defineProperty(document, 'webkitHidden', {
              configurable: true,
              get: function() { return false; }
            });
          } catch (e) {}
          try {
            var proto = Object.getPrototypeOf(document);
            Object.defineProperty(proto, 'hidden', {
              configurable: true,
              get: function() { return false; }
            });
            Object.defineProperty(proto, 'visibilityState', {
              configurable: true,
              get: function() { return 'visible'; }
            });
          } catch (e) {}
          document.hasFocus = function() { return true; };
          document.addEventListener('visibilitychange', function(e) {
            e.stopImmediatePropagation();
            e.preventDefault();
          }, true);
          window.addEventListener('visibilitychange', function(e) {
            e.stopImmediatePropagation();
            e.preventDefault();
          }, true);
        })();
    """.trimIndent()

    /** Origin yang boleh menerima script document-start SVIP. */
    val ALLOWED_ORIGINS: Set<String> = setOf(
        "https://*.youtube.com",
        "https://youtube.com",
        "https://*.youtube-nocookie.com",
        "https://youtu.be"
    )
}
