# ExeStart 0.2.1-beta.1 — Wine-on-ARM experimental debug trial

**Status:** Pre-release / uji coba perangkat, bukan rilis produksi.
**Arsitektur:** `arm64-v8a`; minimum Android 8.0 (API 26).
**Build:** APK debug hasil GitHub Actions; Wine/Box64 native eksperimen dikemas dari aset CI.
**Referensi build APK:** commit `be3ad40ddfd7e2b0e78fae202152447170b9fe30`; CI run `51250512597` (Unit tests, Hangover/Wine + Box64, dan APK debug beres).

## Ringkasan

Rilis beta ini melanjutkan eksperimen Wine/Hangover di Android ARM64, menutup sejumlah bug PE/loader/build, memindahkan hotspot pemindaian folder ke Rust, dan menambahkan alur penandatanganan beta plus kebersihan manifest untuk mengurangi pemicu heuristik Play Protect. APK tetap bertanda debug karena belum memakai kunci rilis/Play upload yang konsisten; peringatan "unknown developer" masih mungkin muncul sampai aplikasi terdistribusi lewat Play Store dengan kunci resmi.

## Perbaikan utama

### Wine / Hangover runtime Android

- **BH-35 — alias loader dan wineserver di perangkat.** Setelah `ntdll.so` ditemukan, loader Wine mencari binary pada beberapa tata letak build/instalasi. APK kini menyalin `wine64/wine` ke `bin/`, `loader/`, root, `lib/wine/`, `dlls/ntdll/`, dan `aarch64-unix/`, serta menyediakan alias `wineserver`, lalu memberinya permission executable.
- **BH-38 — diagnostik errno saat exec loader gagal.** Patch build Wine membuat pesan `could not exec the wine loader` menyertakan `errno`; percobaan berikutnya dapat membedakan `ENOENT` (alias path belum ada), `EACCES` (noexec/SELinux pada data dir), atau `ENOEXEC` (format/linker tidak cocok).
- **BH-34 — sinkronisasi ulang aset saat APK naik versi.** Marker `.synced` kini menyimpan `versionCode`; bila APK di-upgrade, aset Wine diekstrak ulang sehingga DLL/loader baru tidak tertahan oleh marker lama.
- **BH-33 — tata letak `ntdll.so` sebelum exec loader.** Aset diekstrak ke `filesDir/wine`; `LD_LIBRARY_PATH`, `WINEDLLPATH`, dan `WINESERVER` mencakup beberapa kemungkinan layout, dan log mencatat binary terpilih serta path `ntdll.so`.
- **BH-32 — runtime extraction dan env path.** `assets/wine` diekstrak ke folder writable `filesDir` sebelum fork; variabel Wine disusun dari runtime Android, bukan dari layout host Linux.
- **BH-31 — gate `.done` basi dan diagnostik ELF.** Build tidak lagi salah lulus karena penanda lama; loader didiagnosis lewat PT_INTERP dan NEEDED.
- **BH-29/BH-30 — gate ELF AArch64.** Hanya file ELF AArch64 yang dapat dilaporkan sebagai loader Wine; file PE/MZ atau tool host tidak lagi salah diloloskan.
- **BH-23/BH-24 — tier aset yang jujur.** Artifact dibedah menjadi `loader`, `partial`, dan `none`; tidak lagi memberi nama "with-wine" pada build yang hanya berisi sebagian `.so`.
- **BH-22 — wiring `WINESERVER`/`WINEDLLPATH`.** Runtime Wine yang dikemas kini menerima path DLL dan server yang sesuai.

### Validasi PE dan stabilitas proses

- **BH-21 — offset Characteristics COFF.** Flag DLL kini dibaca di offset PE + 22, bukan salah struktur; validator Rust dan fallback Kotlin diperbaiki bersama fixture Python.
- **BH-25 — guard service controller.** Start/stop overlay tidak lagi melemah ke sistem saat diterima sistem.
- **BH-26 — audit ARM toleran terhadap `jniLibs` kosong.** Script audit tidak gagal hanya karena folder native kosong pada eksperimen tanpa Wine.

### CI, cache, dan keandalan build

- **BH-28 — cache `.deb` apt.** Paket dependens di-cache agar run berikutnya tidak mengunduh ulang.
- **BH-27 — cache key Hangover v3.** Perubahan script build memicu rebuild yang benar.
- NDK, Rust clippy, unit test Kotlin (37 test / 5 file / 0 gagal), tes Python PE-compat, dan packaging APK dengan aset Wine diverifikasi di Actions.

### Optimasi Rust

- **BH-37 — pemindaian ukuran folder runtime dipindah ke JNI Rust.** Fungsi Kotlin `folderSizeMb()` memakai `walkTopDown()` pada folder Wine yang bisa berisi ratusan file; kini memanggil `ExeStartJni.directorySizeBytes(path, depth)`. Implementasi Rust memakai stack iteratif, melewati symlink, dan Kotlin tetap menyediakan fallback bila library native tidak tersedia. Tes Rust mencakup batas kedalaman 0/1/2 dan direktori yang hilang.
- Aset Unix `.so` duplikat yang tidak diperlukan dibuang saat staging, mengurangi I/O dan penyimpanan ekstraksi.
- PE validation, process-group spawn/stop, gamepad state, dan trainer scan tetap berjalan di Rust; Kotlin difokuskan pada UI dan orkestrasi.

### Penandatanganan beta dan kebersihan Play Protect

- Versi dinaikkan menjadi `versionCode 3`, `versionName 0.2.1-beta.1`.
- Konfigurasi signing `beta` membaca `EXESTART_KEYSTORE_BASE64`, `EXESTART_KEYSTORE_PASSWORD`, `EXESTART_KEY_ALIAS`, dan `EXESTART_KEY_PASSWORD` dari secrets CI; tanpa secret, rilis jatuh ke debug signing agar APK tetap bisa di-sideload untuk uji coba.
- Backup dan device-transfer dieksklusikan melalui aturan XML; `usesCleartextTraffic` dinonaktifkan.
- Aturan ProGuard/R8 mempertahankan entry JNI, validator result, bridge trainer, dan native method.

## Commit SHAs yang menyusun rilis ini

| Bug | Commit penuh | Ringkasan |
|---|---|---|
| BH-21 | `81372fe146bd8736f494b7d271d7c19d47ad5ad5` | PE Characteristics offset diperbaiki |
| BH-22 | `7f9ca96154c794403951d1097e5e989eea136771` | Wine env `WINESERVER`/`WINEDLLPATH` |
| BH-23/24 | `12f20eb7375ba2882e86b9d4b588fbfa5c4bdfbe` | Tier loader/partial/none yang jujur |
| BH-25 | `5074af99d09abee807f852100382709b2c9bfe81` | Guard virtual controller service |
| BH-26 | `2d0c1c97538757a1a9809192d2cf12b3759a770b` | Toleransi audit jniLibs kosong |
| BH-27 | `9ef4055d54cbb1b0c9cec4c986163c422f044731` | Cache key Hangover v3 |
| BH-28 | `b51a00d4208e2073e4903138d6991b01e7e93185` | Cache arsip `.deb` apt |
| BH-29 | `b4c61f0a1dd7d71a249075386c003c8e17325bfd` | Gate loader ELF AArch64 |
| BH-30 | `5d518a00b0b52d0c5825c5824a8b3b4debec46c2` | Penolakan PE/MZ sebagai loader |
| BH-31 | `9713319be990217f3a55199b8dc3e0ebdf7e130a` | Hapus gate `.done` basi + dump ELF |
| BH-32 | `dd66a3fb87766a079abd6f78acde9349a07609a3` | Ekstraksi runtime + path env Wine |
| BH-33 | `046b4792e22f1b819b0a15d5c2aa60a3e29a9433` | Staging layout `ntdll.so` di perangkat |
| CI BH-33 | `3a1bae8265b85427be5f0315abfbdd128cdaa30e` | Perbaikan clippy Rust dan KDoc Kotlin |
| BH-34 | `33be34e3a9282a38da795306acab800307f89c2d` | Re-ekstraksi saat `versionCode` berubah |
| BH-35/36 | `c9b28add7d745854c8271b9af82f2476e13fc869` | Alias loader/server + hardening beta |
| BH-37 | `1819230e039dec072e250f2d44d997763a392115` | Folder-size scan ke Rust JNI |
| BH-38 | `3db23689b6ca24e3c2b8f515501084fb27bd46c0` | Diagnostik errno loader + alias `aarch64-unix/wine` |
| BH-39 | `28544597498a90fc71987a4216811cfb57c3d78b` | Keep kontrak FFI/R8 untuk build release |

Dokumentasi pendukung eksperimen: `54cfcf518f1bf5af5790a901429d7214a5e16b46`.

## Catatan uji coba

- APK adalah build **debug** berukuran besar karena membawa aset Wine/Box64; instalasi manual dapat memicu pemeriksaan Play Protect.
- Hilangnya peringatan Play Protect sepenuhnya memerlukan kunci upload konsisten, penetapan aplikasi di Play Console, dan distribusi melalui Play Store; tidak bisa dijamin oleh APK sideload debug.
- Silakan kirim log layar Running terbaru bila Wine masih gagal. Kandidat kegagalan berikutnya: alias loader belum tepat untuk build tertentu, `wineserver` tidak start, dependency `.so` kurang, format PE tidak didukung Hangover, atau prefix `drive_c` belum siap.
