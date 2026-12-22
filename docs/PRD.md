# PRD SVIP

Keputusan diambil dari diskusi user 2026-12-23. User: "gas semua bagian",
nama aplikasi SVIP.

## Tujuan

YouTube murni/familiar UI/UX-nya, tapi tanpa iklan dan bisa play di
latar belakang. Bukan extractor, bukan Gecko. Engine WebView sistem
membuka YouTube web (m.youtube.com).

## Keputusan terkunci

- Package: com.arbdevai.svip
- Target Android 10+ (minSdk 29), HP user Redmi 9C Android 14,
  Helio G35, RAM 4 GB.
- Desain: struktur YouTube tetap; glass hanya tipis di permukaan
  kontrol milik SVIP (bar melayang/panel); aksen solid; radius moderat;
  tanpa gradasi pelangi; tanpa emoji di UI/commit/release notes;
  tidak menutupi navigasi YouTube.
- Library: Kotlin + Compose BOM 2026.12.00 (Compose 1.13.1,
  Material 3 1.5.0, terverifikasi dari rilis resmi AndroidX),
  AGP 9.1.1, Kotlin 2.4.0, compileSdk 37.1, targetSdk 36,
  OkHttp 5.5.1 untuk updater.
- GitHub: repo publik Sahalarbani/svip, push via PAT custom connector.
- Keystore rilis stabil di luar repo; in-app update dari GitHub Releases.

## Fitur per bagian

1. Fondasi: WebView YouTube, user-agent dibersihkan dari "; wv" dan
   "Version/4.0" agar login Google tidak ditolak disallowed_useragent,
   cookie pihak ketiga, popup OAuth, save/restore state, back
   navigation, halaman error + coba lagi, SSL error diblokir,
   scheme intent:// ditangani aman, link eksternal masuk akal.
2. Adblock: blokir host iklan/tracking dikenal di
   shouldInterceptRequest tanpa memblokir googlevideo.com, script
   kosmetik menyembunyikan slot iklan. Tidak dijamin 100 persen.
3. Background play + PiP: foreground service notifikasi kontrol,
   deteksi status putar via JS bridge origin YouTube, PiP API 29+.
4. Fullscreen landscape terkunci + bar kontrol glass + pengaturan
   minimal (adblock, background, PiP, cek update, tentang).
5. Rilis v1.0.0: in-app update (cek berkala + manual, unduh .part
   berprogres, verifikasi package/version/signature/digest, install
   via FileProvider, bersihkan APK lama), APK SVIP-v1.0.0.apk.

## Di luar cakupan

Extractor, Gecko, login selain lewat halaman Google di WebView,
download video, komentar custom, Shorts custom.

## Pembaruan keputusan 2026-12-23: dua versi

- SVIP utama = GeckoView 162, package com.arbdevai.svip.gecko,
  asset terpisah arm64-v8a dan armeabi-v7a (bukan fat APK).
- SVIP Lite = WebView, package com.arbdevai.svip, universal.
- Tanpa menu/UI tambahan, logo B, adblock+background selalu nyala,
  MediaSession terdeteksi sistem, izin di awal, update diam-diam
  tiap buka + popup hanya bila ada versi baru, updater per asset.
- Adblock Gecko ekstensi bawaan svip-adblock, bukan uBlock Origin.
