// SVIP Gecko content script (document_start).
// Spoof visibilitas lewat document.wrappedJSObject (trik Xray
// Firefox): mendefinisikan ulang properti yang terlihat halaman
// TANPA menyuntik <script> inline yang diblokir CSP YouTube.
// Injeksi script inline versi sebelumnya diduga tidak pernah jalan.
(function () {
  try {
    var pageDoc = document.wrappedJSObject;
    Object.defineProperty(pageDoc, "hidden", {
      configurable: true, get: function () { return false; }
    });
    Object.defineProperty(pageDoc, "visibilityState", {
      configurable: true, get: function () { return "visible"; }
    });
    pageDoc.hasFocus = function () { return true; };
  } catch (e) {}
  // Telan visibilitychange sebelum listener halaman menerimanya.
  document.addEventListener("visibilitychange", function (e) {
    e.stopImmediatePropagation();
    e.preventDefault();
  }, true);
  window.addEventListener("visibilitychange", function (e) {
    e.stopImmediatePropagation();
    e.preventDefault();
  }, true);
  // Kosmetik slot iklan.
  try {
    var style = document.createElement("style");
    style.textContent =
      "ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer," +
      "ytd-promoted-sparkles-web-renderer,.ytp-ad-module," +
      "ytd-display-ad-renderer,ytd-banner-promo-renderer" +
      "{display:none !important}";
    (document.head || document.documentElement).appendChild(style);
  } catch (e) {}
  // Jaga putar di latar: bila video berhenti sendiri saat halaman
  // tersembunyi padahal sebelumnya berputar dan user tidak menekan
  // jeda, putar lagi. Jeda manual user dihormati.
  var wasPlaying = false;
  var userPaused = false;
  setInterval(function () {
    try {
      var skip = document.querySelector(
        ".ytp-skip-ad-button,.ytp-ad-skip-button"
      );
      if (skip) skip.click();
      var video = document.querySelector("video");
      if (!video) return;
      if (!video.paused && !video.ended) {
        wasPlaying = true;
        userPaused = false;
      } else if (video.paused && wasPlaying && document.hidden) {
        if (!userPaused) {
          var p = video.play();
          if (p && p.catch) p.catch(function () {});
        }
      }
      if (!video.__svipHooked) {
        video.__svipHooked = true;
        video.addEventListener("pause", function () {
          if (!document.hidden) userPaused = true;
        });
      }
    } catch (e) {}
  }, 1000);
})();
