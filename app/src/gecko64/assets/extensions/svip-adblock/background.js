// SVIP Gecko background (v3.0): kembali ke perilaku v1.2.0 yang
// terbukti di HP user (feed jalan, background, tanpa iklan).
// filterResponseData DIBUANG: menahan respons youtubei sampai
// selesai membuat feed macet skeleton (v1.2.2-v1.2.3 browse/next,
// dan jalur itu tidak terbukti aman). Pangkas iklan kembali ke
// content script seperti v1.2.0. googlevideo.com tidak disentuh.
const BLOCKED_HOSTS = [
  "doubleclick.net", "googlesyndication.com", "googleadservices.com",
  "googletagservices.com", "googletagmanager.com",
  "google-analytics.com", "adservice.google.com"
];
const BLOCKED_PATHS = ["/pagead/", "/api/stats/ads", "/ptracking"];
console.log("[SVIP] ekstensi adblock v3.0 aktif");
browser.webRequest.onBeforeRequest.addListener(
  function (details) {
    try {
      const url = new URL(details.url);
      const host = url.hostname;
      if (host.endsWith("googlevideo.com")) return {};
      for (const h of BLOCKED_HOSTS) {
        if (host === h || host.endsWith("." + h)) return { cancel: true };
      }
      for (const p of BLOCKED_PATHS) {
        if (url.pathname.indexOf(p) !== -1) return { cancel: true };
      }
    } catch (e) { /* URL tidak dikenal: biarkan lewat */ }
    return {};
  },
  { urls: ["<all_urls>"] },
  ["blocking"]
);
// Diagnostik: buktikan respons feed/player selesai atau gagal.
// Hanya log, tidak menahan/mengubah respons apa pun.
try {
  browser.webRequest.onCompleted.addListener(
    function (d) {
      console.log("[SVIP] selesai " + d.statusCode + " " +
        d.url.split("?")[0]);
    },
    { urls: ["*://*.youtube.com/youtubei/*"] }
  );
  browser.webRequest.onErrorOccurred.addListener(
    function (d) {
      console.log("[SVIP] GAGAL " + d.error + " " +
        d.url.split("?")[0]);
    },
    { urls: ["*://*.youtube.com/youtubei/*"] }
  );
} catch (e) {}
// Terima email account picker dari aplikasi via native messaging
// GeckoView. Syaratnya permission "geckoViewAddons" di manifest;
// tanpa itu connectNative jatuh ke jalur native manifest desktop
// dan gagal "Native manifests are not supported on android"
// (terbukti log HP v1.2.5). Retry TERBATAS: kegagalan messaging
// tidak boleh jadi loop abadi atau menahan feed.
let nativeTries = 0;
function connectNative() {
  nativeTries++;
  try {
    const port = browser.runtime.connectNative("svip");
    port.onMessage.addListener(function (msg) {
      if (msg && msg.email) {
        browser.storage.local.set({ svipEmail: msg.email });
      }
    });
    port.onDisconnect.addListener(function () {
      const err = browser.runtime.lastError;
      console.log("[SVIP] port native putus: " +
        (err ? err.message : "tanpa error"));
      if (nativeTries < 10) setTimeout(connectNative, 3000);
    });
    console.log("[SVIP] connectNative dicoba ke-" + nativeTries);
  } catch (e) {
    console.log("[SVIP] connectNative gagal: " + e);
    if (nativeTries < 10) setTimeout(connectNative, 3000);
  }
}
connectNative();
