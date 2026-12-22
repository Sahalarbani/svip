# STATE SVIP

Terakhir diperbarui: 2026-12-23, perbaikan v1.1.0 berjalan. User tes v1.0.0: logo/UI jelek (desain final pending pilihan user), adblock tidak kerja, background tidak jalan, PiP tanpa suara.

## Status bagian

- [x] Bagian 1 Fondasi — commit b9ed3d8, CI 51139710440 success
- [x] Bagian 2 Adblock — commit 8e9e3f8, CI 51140560060 success
- [x] Bagian 3 Background play + PiP — commit cfd130e, CI 51141153144 success
- [x] Bagian 4 Fullscreen + glass shell + pengaturan — commit 1062f42, CI 51141645318 success
- [x] Bagian 5 Rilis v1.0.0 + in-app update — commit 558a3aa, CI 51142160702 success, asset SVIP-v1.0.0.apk 1901791 byte

## Catatan jujur

- Adblock WebView tidak bisa dijamin 100 persen; perlu uji di HP.
- Background play dibatasi Android/OEM yang bisa membunuh proses.
- Login, iklan lolos, background, PiP, fullscreen: pending uji HP,
  belum terbukti sampai user mengetes APK rilis.

## Known CI Failure Patterns

- (belum ada)

## Audit v1.0.0 (dari kode + laporan user 2026-12-23)

- Background mati: tidak ada spoof Page Visibility API, YouTube pause
  sendiri saat halaman hidden; tidak ada audio focus/WakeLock/MediaSession;
  monitor melapor pause lalu service langsung berhenti.
- PiP tanpa suara: masuk PiP membuat Activity pause dan halaman hidden,
  penyebab sama.
- Adblock tidak kerja: hanya blokir host/path + kosmetik; iklan player
  datang dari player response domain yang sama (adPlacements/playerAds).
- Teks pill merah: TextButton memakai warna primary tema (merah) di atas
  glass transparan.

## Perbaikan v1.1.0

- [x] Bagian 1 Background + PiP (commit dadea38, CI 51145171543 success): spoof visibilitas document-start
  (AndroidX WebKit 1.18.0), WebView tidak di-pause, audio focus,
  WakeLock parsial + MediaSession di service, service tidak berhenti
  saat pause.
- [x] Bagian 2 Adblock kuat (commit acb1257, CI 51145934899 success): pangkas adPlacements/playerAds/adSlots
  dari JSON player sejak document start + hitungan blokir jujur.
- [ ] Bagian 3 Logo B pilihan user (S+play putih di atas merah jenuh
  squircle, tanpa gradasi) + pill putih tegas.
- [ ] Bagian 4 Rilis v1.1.0. UI final menunggu mockup disetujui user;
  rilis ini hanya merapikan pill minimal.
