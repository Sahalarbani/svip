// SVIP Gecko: suntik script ke konteks halaman (document_start)
// untuk spoof visibilitas + pangkas data iklan player response.
// Content script berjalan di dunia terisolasi, jadi override
// JSON.parse harus masuk lewat elemen script halaman.
(function () {
  var code = "(" + function () {
    if (window.__svipGecko) return;
    window.__svipGecko = true;
    // Halaman selalu merasa terlihat: background play.
    try {
      Object.defineProperty(document, "hidden", {
        configurable: true, get: function () { return false; }
      });
      Object.defineProperty(document, "visibilityState", {
        configurable: true, get: function () { return "visible"; }
      });
      document.hasFocus = function () { return true; };
      document.addEventListener("visibilitychange", function (e) {
        e.stopImmediatePropagation(); e.preventDefault();
      }, true);
      window.addEventListener("visibilitychange", function (e) {
        e.stopImmediatePropagation(); e.preventDefault();
      }, true);
    } catch (e) {}
    // Pangkas kunci iklan dari player response (fail-safe: hanya
    // kunci iklan dikenal yang dihapus, data video tidak disentuh).
    var AD_KEYS = {
      adPlacements: 1, playerAds: 1, adSlots: 1,
      adBreakHeartbeatParams: 1, adBreakParams: 1,
      adInferredBlockingStatus: 1
    };
    function prune(obj, depth) {
      if (!obj || typeof obj !== "object" || depth > 12) return obj;
      try {
        if (Array.isArray(obj)) {
          for (var i = 0; i < obj.length; i++) prune(obj[i], depth + 1);
          return obj;
        }
        for (var k in obj) {
          if (AD_KEYS[k]) { delete obj[k]; }
          else { prune(obj[k], depth + 1); }
        }
      } catch (e) {}
      return obj;
    }
    try {
      var origParse = JSON.parse;
      JSON.parse = function (text) {
        var result = origParse.apply(this, arguments);
        try { return prune(result, 0); } catch (e) { return result; }
      };
    } catch (e) {}
    try {
      var origJson = Response.prototype.json;
      Response.prototype.json = function () {
        return origJson.apply(this, arguments).then(function (data) {
          try { return prune(data, 0); } catch (e) { return data; }
        });
      };
    } catch (e) {}
    ["ytInitialPlayerResponse", "ytInitialData"].forEach(function (name) {
      try {
        var value = window[name];
        Object.defineProperty(window, name, {
          configurable: true,
          get: function () { return value; },
          set: function (v) {
            try { value = prune(v, 0); } catch (e) { value = v; }
          }
        });
        if (value) { try { prune(value, 0); } catch (e) {} }
      } catch (e) {}
    });
  } + ")();";
  var script = document.createElement("script");
  script.textContent = code;
  (document.head || document.documentElement).appendChild(script);
  script.remove();
  // Kosmetik: sembunyikan slot iklan + klik lewati iklan bila lolos.
  var style = document.createElement("style");
  style.textContent =
    "ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer," +
    "ytd-promoted-sparkles-web-renderer,.ytp-ad-module," +
    "ytd-display-ad-renderer,ytd-banner-promo-renderer" +
    "{display:none !important}";
  (document.head || document.documentElement).appendChild(style);
  setInterval(function () {
    try {
      var skip = document.querySelector(
        ".ytp-skip-ad-button,.ytp-ad-skip-button"
      );
      if (skip) skip.click();
    } catch (e) {}
  }, 1000);
})();
