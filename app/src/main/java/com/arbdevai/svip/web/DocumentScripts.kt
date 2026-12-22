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


    /**
     * Pangkas data iklan dari player response YouTube sejak document
     * start. Ini lapis yang hilang di v1.0.0: iklan pre/mid-roll tidak
     * datang dari host iklan terpisah, melainkan dari JSON domain yang
     * sama (adPlacements/playerAds/adSlots). Teknik json-prune yang sama
     * dipakai uBlock Origin/Brave untuk YouTube.
     *
     * Jalur yang dicegat: JSON.parse, Response.prototype.json, setter
     * ytInitialPlayerResponse/ytInitialData, dan fetch ke endpoint
     * youtubei player/next. Semua dibungkus try/catch dan hanya menghapus
     * kunci iklan; data video tidak disentuh. Jumlah field yang dipangkas
     * dilaporkan ke bridge untuk hitungan jujur di UI.
     * Nonaktif bila localStorage svip_adblock == "0".
     */
    val AD_PRUNE_SCRIPT: String = """
        (function() {
          try {
            if (window.localStorage &&
                window.localStorage.getItem('svip_adblock') === '0') {
              return;
            }
          } catch (e) {}
          if (window.__svipAdPrune) return;
          window.__svipAdPrune = true;
          var AD_KEYS = {
            adPlacements: 1, playerAds: 1, adSlots: 1,
            adBreakHeartbeatParams: 1, adBreakParams: 1,
            adInferredBlockingStatus: 1
          };
          var pruned = 0;
          var reportTimer = null;
          function report() {
            if (reportTimer) return;
            reportTimer = setTimeout(function() {
              reportTimer = null;
              try {
                if (window.SvipBridge && pruned > 0) {
                  window.SvipBridge.onAdsBlocked(pruned);
                  pruned = 0;
                }
              } catch (e) {}
            }, 1000);
          }
          function prune(obj, depth) {
            if (!obj || typeof obj !== 'object' || depth > 12) return obj;
            try {
              if (Array.isArray(obj)) {
                for (var i = 0; i < obj.length; i++) prune(obj[i], depth + 1);
                return obj;
              }
              for (var k in obj) {
                if (AD_KEYS[k]) {
                  delete obj[k];
                  pruned++;
                } else {
                  prune(obj[k], depth + 1);
                }
              }
            } catch (e) {}
            if (pruned > 0) report();
            return obj;
          }
          function looksLikePlayerData(text) {
            return text && (text.indexOf('adPlacements') !== -1 ||
              text.indexOf('playerAds') !== -1 ||
              text.indexOf('adSlots') !== -1);
          }
          var origParse = JSON.parse;
          JSON.parse = function(text, reviver) {
            var result = origParse.call(JSON, text, reviver);
            try {
              if (typeof text === 'string' && looksLikePlayerData(text)) {
                prune(result, 0);
              }
            } catch (e) {}
            return result;
          };
          if (window.Response && Response.prototype.json) {
            var origJson = Response.prototype.json;
            Response.prototype.json = function() {
              return origJson.call(this).then(function(data) {
                try { prune(data, 0); } catch (e) {}
                return data;
              });
            };
          }
          ['ytInitialPlayerResponse', 'ytInitialData'].forEach(function(name) {
            try {
              var value = window[name];
              Object.defineProperty(window, name, {
                configurable: true,
                enumerable: true,
                get: function() { return value; },
                set: function(v) {
                  try { prune(v, 0); } catch (e) {}
                  value = v;
                }
              });
              if (value) prune(value, 0);
            } catch (e) {}
          });
          if (window.fetch) {
            var origFetch = window.fetch;
            window.fetch = function(input, init) {
              var url = '';
              try {
                url = typeof input === 'string' ? input :
                  (input && input.url) || '';
              } catch (e) {}
              var promise = origFetch.call(window, input, init);
              if (url.indexOf('/youtubei/v1/player') === -1 &&
                  url.indexOf('/youtubei/v1/next') === -1) {
                return promise;
              }
              return promise.then(function(response) {
                try {
                  var clone = response.clone();
                  return clone.text().then(function(text) {
                    if (!looksLikePlayerData(text)) return response;
                    var data = origParse.call(JSON, text);
                    prune(data, 0);
                    return new Response(JSON.stringify(data), {
                      status: response.status,
                      statusText: response.statusText,
                      headers: response.headers
                    });
                  }).catch(function() { return response; });
                } catch (e) {
                  return response;
                }
              });
            };
          }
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
