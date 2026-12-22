// Blokir host/path iklan dikenal. googlevideo.com TIDAK pernah
// diblokir (stream video), ytimg dan login Google juga tidak.
const BLOCKED_HOSTS = [
  "doubleclick.net", "googlesyndication.com", "googleadservices.com",
  "googletagservices.com", "googletagmanager.com",
  "google-analytics.com", "adservice.google.com"
];
const BLOCKED_PATHS = ["/pagead/", "/api/stats/ads", "/ptracking"];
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
