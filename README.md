# SVIP

YouTube murni/familiar tanpa iklan, bisa play di latar belakang,
tanpa menu tambahan. Dua versi:

- **SVIP** (utama): mesin GeckoView 162 (Firefox), package
  `com.arbdevai.svip.gecko`. Asset terpisah per ABI:
  `SVIP-Gecko-arm64-v8a-*.apk` dan `SVIP-Gecko-armeabi-v7a-*.apk`.
- **SVIP Lite**: WebView sistem, package `com.arbdevai.svip`,
  satu APK universal `SVIP-Lite-*.apk`.

Target Android 10+ (minSdk 29). Update dari dalam aplikasi lewat
GitHub Releases; tiap versi hanya mengambil asset-nya sendiri,
Gecko memilih ABI dari perangkat.

Dokumen: [docs/PRD.md](docs/PRD.md), [docs/STATE.md](docs/STATE.md).
