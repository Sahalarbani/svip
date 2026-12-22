// SVIP Gecko background: blokir host iklan + pangkas data iklan
// dari respons youtubei (player/next) memakai filterResponseData.
// Ini lapis utama adblock: iklan pre/mid-roll datang dari JSON
// domain yang sama (adPlacements/playerAds/adSlots), bukan host
// terpisah. googlevideo.com tidak pernah disentuh.
const BLOCKED_HOSTS = [
  "doubleclick.net", "googlesyndication.com", "googleadservices.com",
  "googletagservices.com", "googletagmanager.com",
  "google-analytics.com", "adservice.google.com"
];
const BLOCKED_PATHS = ["/pagead/", "/api/stats/ads", "/ptracking"];
const AD_KEYS = {
  adPlacements: 1, playerAds: 1, adSlots: 1,
  adBreakHeartbeatParams: 1, adBreakParams: 1,
  adInferredBlockingStatus: 1
};
function prune(obj, depth) {
  if (!obj || typeof obj !== "object" || depth > 14) return obj;
  if (Array.isArray(obj)) {
    for (let i = 0; i < obj.length; i++) prune(obj[i], depth + 1);
    return obj;
  }
  for (const k in obj) {
    if (AD_KEYS[k]) { delete obj[k]; }
    else { prune(obj[k], depth + 1); }
  }
  return obj;
}
browser.webRequest.onBeforeRequest.addListener(
  function (details) {
    try {
      const url = new URL(details.url);
      const host = url.hostname;
      if (host.endsWith("googlevideo.com")) return {};
      for (const h of BLOCKED_HOSTS) {
        if (host === h || host.endsWith("." + h)) {
          return { cancel: true };
        }
      }
      for (const p of BLOCKED_PATHS) {
        if (url.pathname.indexOf(p) !== -1) return { cancel: true };
      }
      // Pangkas JSON youtubei player/next sebelum sampai halaman.
      if (host.endsWith("youtube.com") &&
          url.pathname.indexOf("/youtubei/") !== -1 &&
          url.pathname.indexOf("/player") !== -1) {
        const filter = browser.webRequest.filterResponseData(
          details.requestId
        );
        const decoder = new TextDecoder("utf-8");
        const encoder = new TextEncoder();
        let data = "";
        let passthrough = false;
        filter.ondata = function (event) {
          if (passthrough) { filter.write(event.data); return; }
          data += decoder.decode(event.data, { stream: true });
          if (data.length > 2000000) {
            passthrough = true;
            filter.write(encoder.encode(data));
            data = "";
          }
        };
        filter.onstop = function () {
          if (passthrough) { filter.close(); return; }
          try {
            data += decoder.decode();
            const json = JSON.parse(data);
            prune(json, 0);
            filter.write(encoder.encode(JSON.stringify(json)));
          } catch (e) {
            // Bukan JSON dikenal: kirim apa adanya (fail-safe).
            try { filter.write(encoder.encode(data)); } catch (e2) {}
          }
          filter.close();
        };
        filter.onerror = function () {
          try { filter.disconnect(); } catch (e) {}
        };
      }
    } catch (e) { /* URL tidak dikenal: biarkan lewat */ }
    return {};
  },
  { urls: ["<all_urls>"] },
  ["blocking"]
);

// Terima email pilihan account picker dari aplikasi, simpan untuk
// diisi content script login. Bukan cookie/token Chrome.
function connectNative() {
  try {
    const port = browser.runtime.connectNative("svip");
    port.onMessage.addListener(function (msg) {
      if (msg && msg.email) {
        browser.storage.local.set({ svipEmail: msg.email });
      }
    });
    port.onDisconnect.addListener(function () {
      setTimeout(connectNative, 2000);
    });
  } catch (e) {
    setTimeout(connectNative, 2000);
  }
}
connectNative();
