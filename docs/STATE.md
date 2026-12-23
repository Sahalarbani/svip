# STATE SVIP

Terakhir diperbarui: 2026-12-23, rilis v1.1.0, pending uji HP. User tes v1.0.0: logo/UI jelek (desain final pending pilihan user), adblock tidak kerja, background tidak jalan, PiP tanpa suara.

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
- [x] Bagian 3 Logo B (commit 92f3528, CI 51146610509 success): pilihan user (S+play putih di atas merah jenuh
  squircle, tanpa gradasi) + pill putih tegas.
- [x] Bagian 4 Tanpa menu/pill/pengaturan, update popup saja (commit 78eb166, CI 51147253279 success).
- [x] Bagian 5 MediaSession terdeteksi sistem + izin di awal (commit d2fe061, CI 51147849498 success).
- [x] Bagian 6 Rilis v1.1.0 (commit rilis ini).

## Koreksi desain user (2026-12-23)

- TANPA menu/navbar/halaman pengaturan/pill sama sekali. Layar penuh
  YouTube murni. Logo B tetap.
- Adblock dan background play selalu nyala, tanpa saklar.
- PiP: tombol/menu dihapus. PiP otomatis saat keluar aplikasi
  dipertahankan dengan mekanisme bersuara Bagian 1; bila uji HP
  menunjukkan mengganggu/masih bisu, matikan sekalian dan fokus
  background play.
- In-app update: cek diam-diam tiap aplikasi dibuka (throttle 6 jam),
  popup Update/Nanti hanya bila ada versi baru.
- Hitungan iklan diblokir tetap dihitung internal, tidak ditampilkan
  karena tidak ada UI pengaturan.

## Evaluasi adblock-rust (usulan user "rustblok")

- adblock-rust (Brave) kuat untuk filter list network/cosmetic
  (EasyList/uBlock) dan cepat.
- Tetapi iklan YouTube terutama datang dari player response domain
  yang sama (adPlacements/playerAds), bukan request host terpisah,
  sehingga filter list saja tidak menyelesaikannya; script pruning
  tetap wajib.
- Integrasi Rust/JNI (cargo-ndk, .so per ABI) menambah ukuran APK dan
  kompleksitas build/maintenance.
- Keputusan v1.1.0: pruning + filter host/path + kosmetik yang ada
  dulu sampai terbukti di HP. adblock-rust tahap berikutnya bila
  filter list memang dibutuhkan. Tidak diklaim menyelesaikan iklan
  YouTube sendirian.

## Pending uji HP v1.1.0

- Login Google, iklan benar-benar tidak lolos (pre/mid-roll, feed).
- Background play minimize + layar mati, notifikasi/media panel kontrol.
- PiP otomatis bersuara; bila mengganggu/bisu, matikan PiP.
- MediaSession: panel media QS, lock screen, headset/Bluetooth,
  next/prev/seek, artwork/judul/channel nyata.
- Alur izin awal berurutan dan tidak muncul berulang setelah ditolak.
- Popup update muncul dari v1.0.0 ke v1.1.0 dan install berhasil.
- Logo B terbaca tegas di launcher.

## Perbaikan v1.1.1 (video tidak bisa diputar, log DevMCP 2026-12-23)

- Bukti log 02:28-02:30 WIB: pola berulang Chromium requestAudioFocus,
  lalu aplikasi requestAudioFocus CONTENT_TYPE_MUSIC clientId berbeda,
  lalu Chromium abandonAudioFocus + MediaSessionStack
  onPlaybackStateChanged, berulang tiap beberapa detik.
- Akar masalah dari kode: PlaybackBridge.onPlaybackState(playing=true)
  memanggil requestAudioFocus() AUDIOFOCUS_GAIN, dan listener
  AUDIOFOCUS_LOSS menjalankan PAUSE_SCRIPT. Request kedua dalam
  aplikasi yang sama mencuri fokus dari WebView Chromium, video pause,
  monitor melapor lagi, loop request/abandon tidak berhenti.
- [x] Bagian 1: request audio focus aplikasi dihapus sepenuhnya.
  Chromium pemilik audio focus media web; MediaSession dan foreground
  service tetap jalan. Tidak ada lagi jalur pause dari listener fokus.
- Tile memory/GPU image_reader di log dicatat sebagai kemungkinan efek
  samping loop, belum terbukti penyebab terpisah.
- Bagian 1 commit 0a279b9, CI 51149980805 success.
- Audit jalur pause lain: PAUSE_SCRIPT hanya dari aksi eksplisit
  ACTION_PAUSE/ACTION_STOP service dan toggle; bridge monitor tidak
  memanggil pause. Spoof visibility tidak memanggil pause.
- [x] Bagian 2: pruning adblock fail-safe. Hanya struktur player
  response yang dikenal (playabilityStatus/streamingData/videoDetails/
  playerResponse/contents/responseContext) yang dipangkas; struktur
  asing dibiarkan utuh. Intersep fetch dihapus: merekonstruksi
  Response dengan header asli (content-encoding/content-length) bisa
  merusak player response. JSON.parse/Response.json/ytInitial tetap.
- Bagian 2 commit 422b030, CI 51150828242 success.
- [x] Bagian 3 Rilis v1.1.1 (versionCode 10101, keystore sama).
  Pending uji HP: video bisa diputar, tidak ada loop audio focus di
  log, iklan tidak lolos, background layar mati, PiP bersuara, panel
  media, popup update v1.1.0 ke v1.1.1.

## Perbaikan v1.1.2 (in-app update tidak bekerja dari v1.1.0)

- Akar masalah: maybeAutoCheckUpdate() di v1.1.0 memakai throttle
  6 jam (now - lastUpdateCheckMs < 6 jam return). User membuka
  v1.1.0 sekitar 02:28 WIB, v1.1.1 rilis 02:41, popup tidak muncul
  karena cek berikutnya baru sekitar 08:28. User harus update manual.
- Catatan jujur: versi terpasang lama tetap membawa throttle-nya,
  jadi user di v1.1.0 tetap harus manual sekali ke v1.1.1/v1.1.2.
  Perbaikan berlaku untuk update berikutnya.
- [x] Bagian 1: throttle 6 jam dihapus. Cek diam-diam setiap
  aplikasi dibuka (onCreate) dan dibawa ke depan (onResume), jeda
  minimal 60 detik antar percobaan hanya anti-spam API dalam satu
  sesi, guard anti-cek-berulang, penanda cek direset bila
  versionCode berubah, gagal jaringan diam dan dicoba lagi bukaan
  berikutnya, popup yang ditolak tidak menagih lagi dalam sesi yang
  sama. Audit jalur lain: parsing tag numerik, asset SVIP-*.apk
  diutamakan, URL kosong dilewati, User-Agent eksplisit, install
  tertunda dilanjutkan setelah izin install diberikan.
- Bagian 1 commit 7bbd3c8, CI 51152693720 success.
- [x] Bagian 2 Rilis v1.1.2 (versionCode 10102, keystore sama,
  logo B, tanpa menu/UI tambahan). Pending uji HP: popup update
  muncul saat aplikasi dibuka setelah rilis berikutnya, unduh dan
  install berhasil, tidak ada popup berulang dalam satu sesi.

## Keputusan dua versi (user 2026-12-23)

- Versi Gecko = "SVIP" (utama, package com.arbdevai.svip.gecko),
  versi WebView = "SVIP Lite" (package tetap com.arbdevai.svip).
  User tidak keberatan ukuran Gecko (Brave di HP-nya 0,90 GB).
- Alasan: WebView v1.1.2 background mati (Chromium men-suspend media
  saat activity berhenti; log DevMCP 02:51:11 play panel media,
  02:51:20 Chromium abandon audio focus + sesi dihapus), gambar
  gepeng diduga viewport, buffering awal, audio web mobile rendah.
- Updater terpisah tegas per asset: Lite hanya "SVIP-Lite-*",
  Gecko hanya "SVIP-Gecko-*", versi diparse dari nama asset.
  Catatan: updater Lite lama (<=1.1.2) mencari prefix "SVIP-" dan
  memakai tag; asset Lite WAJIB ditaruh pertama di rilis gabungan
  agar updater lama mengambil Lite, bukan Gecko.
- Bagian 1: rename label Lite + updater asset terpisah, v1.1.3.
- Bagian 1 selesai: commit 30dc9a9, CI 51156077765 success.
- Bagian 2: flavor lite/gecko64/gecko32. GeckoView
  162.0.20261218144139 (terbaru terverifikasi maven.mozilla.org
  2026-12-23; AAR arm64 94.011.155 byte, armeabi-v7a 91.037.705
  byte), asset terpisah per ABI, bukan fat APK. Updater Gecko
  memilih ABI dari Build.SUPPORTED_ABIS. Lite universal tanpa
  native lib (tidak ada .so, tanpa abiFilters). Adblock Gecko:
  ekstensi bawaan svip-adblock (BUKAN uBlock Origin; uBlock tidak
  dibundel karena lisensi/ukuran/signing belum terbukti aman
  ditanam) berisi pruning adPlacements/playerAds/adSlots +
  blokir host iklan + kosmetik + spoof visibilitas. Terpasang atau
  tidaknya ekstensi di runtime pending uji HP, tidak diklaim.
  Minify/shrink dimatikan (risiko R8 Gecko terbukti di Sclone).
- CI 51156865866 merah: compileGecko64 MainActivity unresolved.
  Pola: java.srcDirs(...) di sourceSet flavor tidak mengambil
  src/gecko/java; diganti srcDir(...) aditif. Catatan Lite:
  APK berisi libandroidx.graphics.path.so kecil dari Compose
  untuk semua ABI dalam satu APK universal.
- Pola sourceSet flavor bersama (srcDirs/srcDir/setSrcDirs) tiga
  kali tidak mengambil src/gecko di AGP 9.1.1 (CI 51156865866,
  51157505592, 51158023315). Diganti direktori flavor standar
  src/gecko64 dan src/gecko32 (isi sama, beda artifact ABI).
- CI 51158450240 merah: GeckoView 162 MediaSession pindah
  top-level org.mozilla.geckoview.MediaSession, delegate-nya
  MediaSession.Delegate (bukan GeckoSession.MediaSessionDelegate).

## Audit pola CI merah 5x + run ke-6 (2026-12-23)

Kelompok akar masalah, bukan toolchain rusak:
1. Run 51156865866/51157505592/51158023315: SATU akar yang sama,
   sourceSet flavor bersama src/gecko tidak terbaca AGP 9.1.1
   lewat srcDirs/srcDir/setSrcDirs, MainActivity Gecko tidak ikut
   kompilasi. Tiga push mengulang tebakan API Gradle yang sama
   tanpa memeriksa seluruh pola dulu. Perbaikan terbukti:
   direktori flavor standar src/gecko64 + src/gecko32.
2. Run 51158450240/51158879627: kode Gecko ditulis dari ingatan
   API lama, bukan API 162 terverifikasi. MediaSession pindah
   top-level, delegate onPlay/onPause/onStop terpisah, seekTo dua
   argumen, metadata nullable. Semua instance diperiksa terhadap
   api.txt GeckoView dan diperbaiki sekaligus.
3. Run ke-6 51159224246: kompilasi semua flavor lolos, gagal
   packageLiteRelease karena android:extractNativeLibs=true di
   manifest ditolak AGP 9. Perbaikan menyeluruh satu commit:
   atribut manifest dihapus, packaging.jniLibs.useLegacyPackaging
   =true di Gradle.
Pelajaran: audit seluruh pola dan API target sebelum push,
jangan push-fix satu-satu.
- Bagian 2 selesai: commit 37e75c7, CI 51159577058 success
  (lite+gecko64+gecko32).
- Rilis gabungan v1.2.0: SVIP-Lite-v1.1.3.apk (pertama, agar
  updater Lite lama mengambil Lite), SVIP-Gecko-arm64-v8a-v1.2.0.apk,
  SVIP-Gecko-armeabi-v7a-v1.2.0.apk. Keystore sama untuk semua.
- Pending uji HP: background layar mati Gecko, adblock ekstensi
  benar-benar terpasang dan iklan tidak lolos, login Google,
  startup sat set, kualitas audio, PiP, panel media, popup update
  Lite dan Gecko, armeabi-v7a di HP 32-bit Android 10+.
- Rilis v1.2.0 CI 51160189859 success, tetapi audit asset:
  Lite 27.068.565 byte (minify mati membuat dex Compose 26 MB,
  tidak layak untuk Lite) dan urutan asset API menaruh Gecko
  sebelum Lite sehingga updater Lite lama (prefix SVIP-) bisa
  mengunduh APK Gecko. Perbaikan menyeluruh v1.2.1: minify+shrink
  nyala lagi dengan keep org.mozilla.**, asset Gecko diganti
  prefix SVIPGecko- (tidak cocok prefix updater lama), Lite
  v1.1.4, Gecko v1.2.1. Risiko R8 Gecko pending uji HP.

## Audit tes HP Gecko v1.2.0 (user 2026-12-23 03:23)

Stats for nerds user: cbrand mozilla, Firefox 162.0, client MWEB,
fmt 243, afmt 251 Opus. Mesin benar Gecko, tetapi background
masih mati dan iklan masih ada. Audit kode:
- BUKAN uBlock Origin. Yang terpasang ekstensi bawaan sendiri
  svip-adblock (pruning + host block), tidak pernah diklaim uBlock.
- Akar bersama yang diduga: ekstensi dipasang async sementara
  halaman langsung dimuat (race), dan spoof visibilitas disuntik
  sebagai <script> inline yang diblokir CSP YouTube. Content
  script tidak pernah efektif di halaman pertama.
- Session tidak di-setActive(false) dan foreground service +
  MediaSession ada, tetapi GeckoSessionSettings default
  suspendMediaWhenInactive tidak dimatikan.
Perbaikan menyeluruh v1.2.2 satu commit:
- ensureBuiltIn ekstensi SEBELUM loadUri pertama (timeout 4 detik).
- Spoof visibilitas via document.wrappedJSObject (Xray Firefox),
  tanpa injeksi script inline; visibilitychange ditelan capture;
  penjaga putar ulang di latar menghormati jeda manual.
- suspendMediaWhenInactive(false) + useTrackingProtection(true).
- Adblock lapis utama filterResponseData: pangkas
  adPlacements/playerAds/adSlots dari JSON youtubei
  player/next/browse sebelum sampai halaman, fail-safe.
- Ekstensi versi 2.0 agar ensureBuiltIn memasang ulang.
Pending uji HP ulang: background layar mati, iklan, login.
- v1.2.2 CI 51162079193 success, asset Lite 1.915.211 byte,
  Gecko arm64 97.581.746, armeabi-v7a 94.608.038.
- Login v1.2.3: cookie Chrome tidak bisa dipindah ke Gecko dan
  token akun native hanya aplikasi Google privileged; tidak
  dijanjikan. Yang dikerjakan dari API GeckoView 162 terbukti:
  Autofill.Delegate diteruskan ke AutofillManager Android +
  loginAutofillEnabled + GeckoView autofill enabled (password
  manager/passkey sistem), account picker sistem
  (AccountManager.newChooseAccountIntent, tanpa izin akun
  tambahan) memilih email tanpa mengetik, email dikirim ke
  ekstensi via native messaging untuk diisi ke form, clipboard
  cadangan. Sesi persisten: profil Gecko tidak pernah dibersihkan
  aplikasi, cookie first-party tersimpan antar restart/update.
  Pending uji HP: picker muncul, email terisi, autofill muncul,
  sesi tetap login setelah restart/update.
- CI login 51163202263 merah: Autofill.Delegate API lama
  onAutofill/Notify sudah dihapus sejak GeckoView 104; diganti
  onSessionStart/onNodeFocus/onSessionCommit/onSessionCancel.
- Tes HP kedua user 03:39 WIB, versi sama v1.2.0 (lastUpdate
  03:23): background BISA termasuk layar mati dan iklan TIDAK ada.
  Bukti phone-tested jalur Gecko bekerja pada tes kedua.
  Penjelasan inkonsistensi cold vs warm: buka pertama profil Gecko
  baru dibuat dan ekstensi dipasang async sementara halaman
  langsung dimuat, content script kalah balapan; buka berikutnya
  ekstensi sudah persisten di profil dan aktif sejak
  document_start, sesi media terbentuk normal. v1.2.2+ memastikan
  ekstensi terpasang sebelum load pertama agar perilaku berhasil
  konsisten sejak cold start, tanpa membongkar jalur yang terbukti.
- v1.2.3 CI 51163567496 success.
- Update v1.2.0 terbukti tidak bekerja di HP user (buka-tutup+kill,
  popup tidak muncul). Akar masalah: updater v1.2.0 mencari prefix
  asset "SVIP-Gecko-" tetapi asset sejak v1.2.1 diganti
  "SVIPGecko-" agar updater Lite lama tidak salah ambil; prefix
  tidak cocok, cek gagal senyap. v1.2.4: updater menerima kedua
  pola prefix, rilis menyertakan asset nama lama
  SVIP-Gecko-<abi>-v1.2.4.apk agar v1.2.0 ikut melihat update
  (updater Lite lama melewatinya karena sisa nama bukan numerik),
  kegagalan cek dicatat ke logcat tag SVIPUpdate, guard CI
  scripts/verify_update_assets.py menguji parsing nama asset nyata
  v1.2.0-v1.2.4 dan isolasi Lite/Gecko/ABI. Lite naik v1.1.5.
- v1.2.3 di HP user: feed macet skeleton abu-abu. Tersangka dari
  kode: filterResponseData menahan respons /browse dan /next
  (feed) sampai selesai; connectNative jalan sebelum aplikasi
  memasang setMessageDelegate sehingga port mati ("Native
  manifests are not supported on android"). v1.2.5: pruning hanya
  /player, cap 2 MB passthrough streaming, connectNative sambung
  ulang berkala sampai delegate siap. Belum terbukti HP.
- v1.2.5 di HP user (10:09 WIB): feed TETAP skeleton abu-abu.
  Log 10:19: connectNative gagal berulang tiap ~2 detik,
  "Native manifests are not supported on android". Akar terbukti
  dari dokumentasi GeckoView: runtime.connectNative/
  sendNativeMessage hanya tersedia bila permission
  "geckoViewAddons" ada di manifest ekstensi; manifest kita hanya
  nativeMessaging+storage, jadi jatuh ke jalur native manifest
  desktop yang tidak ada di Android. Retry loop v1.2.5 membuat
  error itu abadi.
- Bisect v1.2.0 (terbukti feed+background+tanpa iklan) vs
  v1.2.2+: perubahan yang masuk bersamaan dengan skeleton:
  filterResponseData menahan respons youtubei (browse/next di
  v1.2.2-1.2.3, player di v1.2.5), useTrackingProtection(true),
  content script wrappedJSObject menggantikan injeksi v1.2.0.
  ensureBuiltIn terbukti memasang ulang bila versi ekstensi
  berbeda, dan retry loop membuktikan ekstensi 2.2 benar jalan
  di v1.2.5, jadi bukan ekstensi lama di profil.
- v1.2.6 (ekstensi 3.0): kembali ke perilaku v1.2.0 yang
  terbukti — filterResponseData dibuang total, content script
  v1.2.0 dipulihkan, useTrackingProtection dibuang;
  suspendMediaWhenInactive(false) dan ensureBuiltIn sebelum
  load dipertahankan. Manifest tambah geckoViewAddons,
  connectNative retry terbatas 10x lalu berhenti. Log
  diagnostik: versi ekstensi aktif (logcat SVIPUpdate),
  console [SVIP] untuk respons youtubei selesai/gagal.
  Pending uji HP: feed termuat, background layar mati, iklan,
  login picker email terisi, popup update.
- v1.2.6 terbukti HP user 2026-12-23: feed termuat, popup
  update bekerja, ekstensi 3.0 tersambung, error native
  manifest berhenti. Login picker terbukti SAMPAH: daftar
  email muncul tapi klik hanya menyalin ke clipboard.
  Akar: login.js membaca storage SEKALI saat document_idle,
  padahal email dipilih sesudah halaman termuat; tidak ada
  storage.onChanged/pesan langsung, dan aplikasi menyalin
  clipboard tanpa syarat. v1.2.7 (ekstensi 3.1): background
  kirim pesan langsung ke tab accounts.google.com + storage,
  login.js dengarkan onChanged + runtime.onMessage, isi via
  native setter + InputEvent, tekan Berikutnya otomatis,
  clipboard hanya bila port ekstensi tidak tersambung.
  Log diagnostik [SVIP] login tanpa alamat email.
  Pending uji HP: email terisi + Berikutnya tertekan,
  background layar mati, iklan tetap hilang.
