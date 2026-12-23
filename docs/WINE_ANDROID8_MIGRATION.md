# WINE_ANDROID8_MIGRATION — panduan permanen ExeStart rev B (2026-12-21)

> **Untuk agent berikutnya:** baca dokumen ini SEBELUM menyentuh `tools/build-hangover.sh`.
> Tanpa dokumen ini Anda akan mengulang 3 iterasi gagal rev A (repo 404, posix_spawnp,
> wine-tools 32-bit) dan membakar 4+ jam CI untuk nol. Semua pin, akar masalah, dan
> jalur keluar ada di sini. Terakhir diupdate: rev B (lihat §4 Progress tracker).

---

## 1. Executive summary

Status akhir rev B (jujur):

| Komponen | Status | Keterangan |
|---|---|---|
| Box64 bionic API 26 | ✅ **SUKSES** | `libbox64.so` AArch64, NDK r27c, `ANDROID_PLATFORM=android-26`, patch posix_spawn + opsi `-DANDROID=ON -DTERMUX=ON` (BH-10/11). Pin `81c56d7` (v0.3.8). Cached di CI. |
| Wine (Hangover arm64ec) bionic | 🟠 **LOADER TERBENTUK (CI), UJI PERANGKAT PENDING** | Iter 12 (run 51156644300 / `9713319`): `wine-api26-shim` membangun `loader/wine` + `server/wineserver` sebagai ELF64 PIE AArch64 bionic (interpreter `/system/bin/linker64`, NEEDED `libc.so`/`libdl.so`, target Android 26, NDK r27c) + 24 `.so` Unix (`ntdll.so`, `win32u.so`, …) dan pohon PE `.dll/.exe` 693 berkas. Tier `loader`, `WINE_OK=1`, APK `exestart-debug-apk-with-wine`. **Belum dieksekusi di perangkat**: ekstraksi `files/`, spawn `wineserver`, dan smoke `.exe` masih checklist manual. Blocker tersisa: tata letak prefix Wine vs `jniLibs/assets`, PE DLL runtime, dan validasi on-device. Detail §4. |
| APK | ✅ | `assembleDebug`, minSdk **26** (Android 8), no-wine fallback: Start → toast `Wine gagal start · exit 127` (by design, bukan crash). |

Yang sudah dicoba (3 iterasi rev A + akar masalahnya):
1. **Iterasi 1** — `configure: error: you must use the --with-wine-tools option when cross-compiling`.
   Cross-compile Wine tidak mau membangun host-tools sendiri → harus build `__tooldeps__` native dulu lalu `--with-wine-tools=`.
2. **Iterasi 2** — `Cannot build a 32-bit program` saat build wine-tools.
   Branch `arm64ec` Hangover membangun sebagian tools sebagai **PE 32-bit** (butuh toolchain llvm-mingw / mingw dev libs 32-bit yang tidak ada di runner polos).
3. **Iterasi 3** — `posix_spawnp undeclared` (dan `posix_spawn`).
   `posix_spawn*` **tidak ada di libc bionic < API 28**. Wine (dan wine-tools yang tercampur build bionic) memanggilnya langsung.

Kesimpulan rev A: porting Wine arm64ec → bionic = proyek multi-hari (pola sama dengan
packaging Termux yang memelihara ratusan patch). Kesimpulan rev B tetap sama, dengan
peta jalan incremental di §3 supaya iterasi berikutnya terarah dan timeboxed.

## 2. Akar masalah teknis (lengkap)

### 2.1 `posix_spawnp` tidak ada di bionic < API 28
- `posix_spawn`, `posix_spawnp`, dan seluruh `posix_spawn_file_actions_*` / `posix_spawnattr_*`
  masuk ke libc bionic di **API 28 (Android 9)**. Di API 26/27 deklarasi tidak ada
  (`#if __ANDROID_API__ >= 28` di `libc/include/spawn.h`) → compile error `undeclared`,
  bukan error link, karena header menyembunyikan prototipe.
- Dampak di 3 titik: (a) `wine` loader/server spawn (wineserver), (b) `msvcrt` `_wspawn*`
  family, (c) wine-tools yang tidak sengaja dibangun bionic.
- Solusi umum: shim `compat/posix_spawnp_shim.c` (opsi A §3) — `fork` + `execv/execvp`
  + terapkan `file_actions` (dup2/open/close) + `sigprocmask` di child. Lihat
  `compat/posix_spawnp_shim.c` di repo (rev B) — sudah bisa dikompilasi untuk
  bionic API 26 dan berisi test host.
- Fungsi bionic lain yang berbeda dari glibc dan pernah/kemungkinan dihadapi Wine:

| Fungsi | API bionic | Dipakai oleh | Mitigasi |
|---|---|---|---|
| `posix_spawn` / `posix_spawnp` + `posix_spawn_file_actions_*` + `posix_spawnattr_*` | **28** | wineserver, kernel32 process | shim fork+exec (opsi A) |
| `getrandom` | **28** | wine crypto/uuid | fallback `/dev/urandom` (shim) |
| `getentropy` | **28** | idem | idem |
| `pthread_attr_getinheritsched` / `pthread_attr_setinheritsched` | **28** | box64 (sudah diatasi via `#ifndef TERMUX` upstream) | `-DTERMUX=ON` |
| `pthread_mutexattr_getprotocol` / `setprotocol` | **28** | box64/wine thread prio | idem |
| `renameat2` | **30** | fs ops (opsional wine) | guard `#if __ANDROID_API__ >= 30` |
| `membarrier` | **30** | wine `__WINE_CALL` barrier (jarang dipakai) | guard / no-op |
| `epoll_pwait2` | **34** | server socket (baru di wine 9+) | path lama `epoll_wait` |
| `dlvsym` | **26** ✅ | loader PE symbol res | aman di API 26 |
| `accept4`, `pipe2`, `dup3` | ≤ 26 ✅ | server socket/pipe | aman di API 26 |

> Verifikasi level API: `bionic/libc/platform/bionic/...` di AOSP, atau
> `ndk-sysroot` header (`$NDK/toolchains/llvm/prebuilt/*/sysroot/usr/include/spawn.h`).
> Selalu cek header NDK dulu, jangan percaya memori.

### 2.2 `--with-wine-tools` — wine-tools campuran 32-bit PE
- Cross Wine butuh host tools (`makedep`, `wmc`, `wrc`, `winegcc`, `widl`) dari build
  native. Branch `arm64ec` Hangover juga menghasilkan **tools PE 32-bit** untuk bagian
  emulation (arm64ec/x86), yang butuh **llvm-mingw** (bukan `x86_64-w64-mingw32` gnu biasa)
  dan header/libs 32-bit.
- Gejala: `Cannot build a 32-bit program` dari `configure` ketika menguji compiler
  tooldeps; atau `posix_spawnp undeclared` ketika bagian tools terlanjur dibangun
  dengan CC bionic (tercampur PE/bionic).
- Kebenaran penting: **build tools native (glibc Linux) HARUS tanpa env NDK**
  (`unset CC CXX AR RANLIB LD STRIP`), sedangkan cross build harus DENGAN env NDK.
  Rev A pernah salah urutan env → tools ikut kebuild bionic → posix_spawnp muncul lagi.
- llvm-mingw (mstorsjo) menyediakan toolchain PE x86_64 **Linux-hosted** yang bisa
  membangun bagian PE; rev B mencobanya (opsi C §3).

### 2.3 Repo 404 — struktur asli Hangover
- `AndreRH/hangover-wine` dan `AndreRH/hangover-wowbox64` **TIDAK ADA** (HTTP 404).
  Script asli rev A merujuk keduanya → gagal sejak clone.
- Struktur sebenarnya (**superproject + submodule**, branch bukan repo terpisah):
  - Superproject: `https://github.com/AndreRH/hangover` — pin `56e385b7ff490edd281b288f420677093563560b` (tag `hangover-11.16`).
  - Submodule **wine**: `https://github.com/AndreRH/wine` — branch **`arm64ec`** — pin `4ddf1ba125d126a583e064172e1c114a3f0e6de0`.
  - Submodule **box64** (wow64): `https://github.com/AndreRH/box64` — branch **`wow64`** — pin `2f130fab1d6e1a4ee8a71dc60cfdfcc839ad192a` (untuk wowbox64; jalur llvm-mingw, rev B+).
  - Runtime lib terkait: `libarm64ecfex.so` / PE dll emulator — butuh llvm-mingw.
- Box64 jalur non-wow (dipakai rev A): `https://github.com/ptitSeb/box64` — pin `81c56d7155cdd7a4c49173a2fe4d7bdd87698683` (tag `v0.3.8`).

### 2.4 `-DTERMUX` — fallback bionic Box64
- Box64 upstream punya guard `#ifndef TERMUX` untuk 4 fungsi pthread yang hilang di
  API 26: `pthread_attr_getinheritsched`, `pthread_attr_setinheritsched`,
  `pthread_mutexattr_getprotocol`, `pthread_mutexattr_setprotocol`.
- CMake: `TERMUX=ON` adalah **opsi CMake** (bukan C flag) yang mengaktifkan stub itu
  DAN wrapper dir (`wrappediconv/termuxexec/androidsupport`). Tanpa `-DANDROID=ON`
  bersamaan, wrapper tidak ter-include (BH-11a).
- `TERMUX=ON` menuntut package `libandroid-sysv-semaphore` (Termux-only). Bionic
  sudah punya SysV sem sejak API 26 → `sed` hapus `android-sysv-semaphore` dari
  link line CMakeLists (BH-11b).
- **Wine sendiri TIDAK punya `#ifdef TERMUX`** (dicek rev B di source `AndreRH/wine`
  branch arm64ec: tidak ada guard TERMUX di loader/server). Termux membangun wine
  dengan patchset terpisah — artinya opsi D §3 bukan jalan pintas gratis.

### 2.5 API 26 vs 28 — ringkasan dampak untuk Wine
Wine 9.x/10.x memakai: posix_spawn family (28), getrandom (28), getentropy (28),
pthread inheritsched/protocol (28) pada jalur minimal; plus `renameat2` (30),
`membarrier` (30), `epoll_pwait2` (34) pada jalur baru yang bisa diguard.
Kesimpulan: **API 26 murni tanpa shim = mustahil**; API 26 + shim (opsi A) = teoritis
mungkin tapi belum terbukti; **API 28 = titik paling murah** (posix_spawn ada) dengan
sisa risiko glibc-ism (opsi B). Android 8 user tetap dilayani APK no-wine.

## 3. Strategi migrasi bertahap (5 opsi)

Urutan eksekusi rev B: **C → B → A → D → E** (murah → mahal). Setiap opsi punya
kriteria keluar eksplisit — jangan menggabung opsi dalam 1 iterasi CI.

### Opsi C — Skip/kualifikasi wine-tools (MURAH — coba dulu)
- Eksperimen: `./configure --without-wine-tools` → **expected error**: `you must use
  the --with-wine-tools option when cross-compiling` (flag tidak ada). Catat sebagai
  bukti negative-result di §4.
- Eksperimen riil: build wine-tools native **x86_64 glibc** dengan `--enable-archs=x86_64`
  (tanpa env NDK) — rev A sudah sampai `Cannot build a 32-bit program`. Fix rev B:
  pasang **llvm-mingw** + pastikan `--disable-tests` dan hindari target 32-bit:
  `--enable-archs=x86_64` saja di fase tools. Jika tools jadi → lanjut cross.
- Fitur yang hilang tanpa tools lengkap: tidak bisa `make install` wine penuh
  (makedep/wrc/wmc wajib). **Tidak ada jalan mem-bypass wine-tools untuk build penuh.**

### Opsi B — Wine untuk API 28+ dulu (MURAH-KODE, MENENGAH-RIKO)
- Ganti target: `CC=aarch64-linux-android28-clang CXX=...28-clang++`,
  `--host=aarch64-linux-android` — posix_spawn family langsung ada.
- Kriteria keluar: `libwine64.so` terproduksi (berapapun fungsionalitasnya) →
  **jalankan smoke test hello.exe di HP Android 9+** sebelum dipromosikan.
- Jika sukses: CI menghasilkan artifact `exestart-debug-apk-wine-experimental`
  (APK terpisah, dibangun dengan override Gradle `MIN_SDK=28` — file APK eksperimental
  tidak mengubah minSdk APK utama yang tetap 26).
- Risiko sisa: glibc-ism lain (membarrier, renameat2, TLS layout, `__environ` behavior)
  → kalau runtime gagal `exec format`/segfault, turunkan ekspektasi: runtime butuh
  patchset ala Termux (bukan 1 iterasi).

### Opsi A — Shim posix_spawnp untuk API 26 (MENENGAH)
- File: `compat/posix_spawnp_shim.c` + `compat/posix_spawn_shim.h` (rev B — sudah ada,
  compile-verified vs NDK API 26: implementasi `posix_spawn`, `posix_spawnp`,
  `posix_spawn_file_actions_{init,destroy,adddup2,addopen,addclose}`,
  `posix_spawnattr_{init,destroy,setflags,...}` via `fork` + `execv/execvp`).
- Cara pakai di Wine: link shim ke binary yang butuh —
  `LDFLAGS="compat/posix_spawnp_shim.o"` / atau `make` dgn `EXTRALIBS`.
  Definisikan `-include compat/posix_spawn_shim.h` pada CFLAGS bionic <28 supaya
  deklarasi tersedia di semua TU.
- Kriteria keluar: wine cross-build API 26 tuntas compile+link. Runtime smoke test
  hello.exe exit 0. Jika link tuntas tapi runtime crash di spawn wineserver →
  debug via `WINEDEBUG=+all` (1 iterasi maks) lalu STOP → catat.

### Opsi D — `-DTERMUX` agresif (MURAH, EKSPEKTASI RENDAH)
- Sudah dicek (§2.4): Wine **tidak** punya guard TERMUX. Nilai eksperimen D hanya:
  build wine dengan `-DTERMUX -D__BIONIC__` di CFLAGS untuk melihat daftar error
  lain yang muncul SETELAH posix_spawn (inventaris patch yang dibutuhkan).
- Cara murah: jalankan `make -j2` dengan `keep-going`, grep error, append ke §4.
  Jangan fix — hanya inventaris.

### Opsi E — Prebuilt Wine bionic (MURAH-WAKTU, RISIKO KEPATUHAN)
- Sumber kandidat: (1) packaging **Termux** (`packages/wine`) — glibc via proot,
  TIDAK cocok tanpa proot; (2) **Winlator** — APK komersial-gratis, wine glibc
  + proot inside; **reference only**, jangan ekstrak binary-nya ke repo
  (lisensi + ukuran + kompatibilitas bionic tidak terjamin); (3) build artifact
  CI kita sendiri (opsi B/A) — satu-satunya jalur bersih.
- Aturan: jika suatu saat memakai prebuilt pihak ketiga: verifikasi hash (sha256),
  cek lisensi (Wine LGPL-2.1 → wajib dinamis-link + sertakan tautan sumber),
  dan jangan commit binary >1 MB ke repo (FILE_SIZE_POLICY).

## 4. Progress tracker

| Fase | Status | Commit / Ref | Notes |
|---|---|---|---|
| Audit script asli (404, pins) | ✅ | rev A | HB-01..09 |
| Box64 bionic API 26 | ✅ | `81c56d7` v0.3.8 + patch `box64-android26-posix_spawn.patch` | BH-10/11, 20 MB stripped, NEEDED libc/libm/libdl |
| Wine iter 1 (tooldeps env) | ✅ dieksekusi ❌ hasil | CI run 3 | `--with-wine-tools` wajib cross |
| Wine iter 2 (32-bit tools) | ✅ dieksekusi ❌ hasil | CI run 4 | `Cannot build a 32-bit program` |
| Wine iter 3 (posix_spawnp) | ✅ dieksekusi ❌ hasil | CI run 5 (50661915378) | `posix_spawnp undeclared` |
| Shim posix_spawn (opsi A) | ✅ kode + compile-check API 26 | rev B | `compat/posix_spawnp_shim.c`; runtime belum diuji |
| Skip wine-tools (opsi C) | ✅ dieksekusi | rev B CI run 50675275780 | `--without-wine-tools` dieksekusi saat wine-tools gagal; flag tidak valid (dokumentasi) |
| Wine API 28 (opsi B) | ⏳ re-run | rev B CI run 50675999221 | iter 1 (50675275780) gagal instan: BH-17 (rm -rf $CACHE) + path arg salah → diperbaiki, iter 2 berjalan |
| `-DTERMUX` inventaris (opsi D) | ✅ | rev B | Wine tanpa guard TERMUX — inventaris error di CI log |
| Prebuilt (opsi E) | ❌ tidak dipakai | — | alasan lisensi/bionic §3.E |
| Box64 BOX32 (PE32 jalur) | ❌ iter 1 | rev B CI 50675275780 | `-DBOX32=ON` compile gagal ±1,5 menit di v0.3.8 bionic; non-fatal; log di wine-status/box64-box32-configure.log |
| wine-tools host | ✅ OK 37 s | rev B CI 50675275780 | `make __tooldeps__` host sukses (bukti rev A error 32-bit tidak muncul di runner ubuntu-latest) |
| Wine exp iter 2 (nls seed + `make -k`) | ✅ dieksekusi ❌ hasil | `ddd7a83` / run 51096645185 | `locale.nls` + `c_*.nls` di-seed ke `wine-tools/nls/`; log per-eksperimen kini masuk artifact; build ~7,5 menit tetapi belum ada dist |
| Wine exp iter 3 (shim typedef + stub compat) | ✅ dieksekusi ❌ hasil | `38678e7` / run 51102690740 | heap-ABI `posix_spawn*`; stub `pipe2/sched_getcpu/process_vm_*/futimes`; sisa kelas error: PE ffmpeg/jxr `sys/cdefs.h`, simbol `wineserver`, signature `futimes(fd,tv)` |
| Wine exp iter 4 (rebuild shim + `LDEXECFLAGS` + `futimens`) | ✅ dieksekusi ❌ hasil | `6aecef5` / run 51109312390 | shim object selalu rebuild; objek compat masuk `wineserver` via `LDEXECFLAGS`; `futimes` memakai `futimens(fd,...)`; deteksi awal masih mengasumsikan `bin/wine64` |
| Wine exp iter 5 (diagnostik dist + layout terbuka) | ⚠️ di-cancel | `b769406` / run 51114232359 | mencoba mempertahankan dir ffmpeg/jxr + sysroot PE; build terlalu lama pada runner 180 menit; install log dan daftar file dist ditambahkan untuk iter berikut |
| Wine exp iter 6 (layout `arm64-v8a` exec_prefix) | ✅ dieksekusi ❌ dist kosong | `69cd47f` / run 51119019778 | `configure.ac` Android memakai `${prefix}/arm64-v8a`; `make install` tanpa `-k` berhenti pada error ffmpeg/jxr → `wine-dist` 0 file |
| Wine exp iter 7 (`make -k install` + dir output) | ✅ dist parsial / `with-wine` | `7d6e27d` / run 51124823022 | 1.855 file terinstall; 24 Unix `.so` (termasuk `ntdll.so`) + 254 arsip `.a` PE; APK artifact `exestart-debug-apk-with-wine` (23,9 MB); belum ada loader `bin/wine` dan DLL PE runtime |
| Wine exp iter 8 (paket runtime saja) | ✅ dieksekusi 🟡 parsial | `8022565` / run 51129539336 | `install_wine_dist()` hanya menyalin `.so`/`.dll`/`.exe`; arsip `.a` dan header tidak masuk APK. Hasil: 24 `.so` Unix (ntdll.dll→ntdll.so dst) + 693 PE file di build tree; **tanpa loader/bin/wine**; eksperimen `wine-api26-shim` "ok" hanya karena pohon dist parsial terdeteksi |
| Wine exp iter 9 (packaging tree PE) | ✅ dieksekusi 🟡 parsial | `59582c5` / run 51132947712 | Loader `wine`→`libwine64.so`, `wineserver`→`libwineserver.so`, dan pohon PE `.dll/.exe` build-tree disalin mempertahankan path relatif; loader/wineserver tetap MISSING di build tree (link PE pakai NDK clang tanpa target Windows) |
| Wine exp iter 10 (tier jujur + diagnostik loader) | ⏳ iter aktif | commit sesi ini | `wine_tier()`: `loader` (bisa jalan) / `partial` (pustaka Unix saja) / `none`; hanya tier loader yang menaikkan `WINE_OK=1`; retry `make loader/wine64 loader/wine server/wineserver` non-fatal → `wine-loader-errors.txt`; `wine-pe-gap.txt` inventaris ntdll.dll/kernel32.dll/user32.dll/wineserver/dst; workflow memakai `partial-wine` alih-alih `with-wine` untuk aset parsial (BH-23/24/29). `toolchain-targets.txt` merekam target NDK clang + ketersediaan llvm-mingw untuk merancang linker PE berikutnya |
| assets Wine parsial di APK | 🟡 parsial (bukan bukti jalan) | run 51129539336 | `assets/wine/aarch64-unix/*.so` terkemas; blocker berikutnya: loader PE (`bin/wine`) + wineserver + DLL PE runtime lengkap. Jalur tersulit: NDK clang tidak punya target `aarch64-windows` → linker PE butuh llvm-mingw/clang Windows target (opsi pending) |
| Wine exp iter 11 (rencana) | ⏳ siap dijalankan saat variabel diisi | kode siap (commit sesi ini) | Isi repository variable `EXESTART_LLVM_MINGW_URL` (rilis `llvm-mingw` mstorsjo, arsip `.tar.xz` Ubuntu) → script mengunduh ke `~/.cache/exestart-hangover/llvm-mingw`, menaruh `aarch64-w64-mingw32-*` di PATH, dan merekarmya di `toolchain-targets.txt`; sasaran berikut: link PE DLL + `loader/wine64`/`server/wineserver` tidak lagi berhenti di `clang: error: unsupported target` / `sys/cdefs.h not found`. Tanpa variabel, jalur build tidak berubah. |
| Wine exp iter 12 (loader ELF bionic terverifikasi statis) | ✅ build loader / ⏳ smoke device | `9713319` / run 51156644300 | BH-30/31: hanya ELF AArch64 yang dihitung; stale `.done` dibersihkan; `wine-loader-elf.txt` membuktikan `loader/wine` + `server/wineserver` = ELF64 PIE AArch64, interpreter `/system/bin/linker64`, NEEDED `libc.so`/`libdl.so`, `for Android 26, NDK r27c`. `file` di check-arm-compat mengonfirmasi. Dipaket: `libwine64.so` 20 KB + `libwineserver.so` 805 KB + 24 `.so` Unix + 693 PE berkas; artifact APK `with-wine` 193 MB. Belum ada eksekusi `.exe` di HP — berikutnya: ekstrak loader/dll ke `files/`, set `WINEDLLPATH`, jalankan `wineserver -p`, lalu `wine hello.exe`. |
| Wine exp iter 13 (smoke HP pertama + staging layout BH-33) | 🟠 loader jalan, ntdll path diperbaiki | `3a1bae8` / run 51217601477 | Uji HP pertama: proses memuat loader tetapi gagal `dlopen failed: library "/arm64/ntdll.so" not found` (exit 1) karena aset APK bukan prefix `dlopen` dan loader mencari di `bin/`, `loader/`, `dlls/ntdll/`, `lib/wine/<arch>/`. BH-33 menyalin runtime ke `filesDir/wine`, menaruh `wine64`/`wineserver`/`loader/wine`, menyalin semua `.so` Unix ke pola fallback, dan memperluas `LD_LIBRARY_PATH`/`WINEDLLPATH`/`WINESERVER`. CI hijau; uji ulang HP menunggu. |
| Wine exp iter 14 (exit 127 tanpa jejak — diagnostik + Box64) | 🟠 build hijau, smoke HP ulang tertunda | BH-40…BH-53 / run 51304232990 | Laporan HP `exit 127` diam: child kini menulis `execve(...) gagal: errno=N (strerror)`; `wineDiagnose` mencetak magic/machine/INTERP/NEEDED untuk loader, `ntdll.so`, dan Box64. Binary dipilih validasi ELF AArch64; kandidat `nativeLibraryDir` didahulukan (anti noexec filesDir). Box64 (`libbox64.so` 20 MB, NEEDED libc/libm/libdl) dipanggil untuk PE `0x8664`/`0x014C`; preflight tak membatalkan saat Wine absen asalkan Box64 ada. Artifak `exestart-debug-apk-with-wine` berisi 1.384 DLL PE flat + `ntdll.so __wine_main` + loader/server ELF AArch64. |

## 5. Perintah build Wine (referensi — pin, env, error & solusi)

```bash
# Env NDK (untuk CROSS build saja — unset saat build wine-tools native!)
export ANDROID_NDK_HOME=/opt/android-sdk/ndk/27.2.12479018   # r27c
TC=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64
export PATH=$TC/bin:$PATH
export CC=aarch64-linux-android26-clang   # atau 28-clang untuk opsi B
export CXX=aarch64-linux-android28-clang++
export AR=llvm-ar RANLIB=llvm-ranlib LD=ld.lld STRIP=llvm-strip

# 1) tools native (glibc) — TANPA env NDK:
( cd $CACHE/wine-tools && \
  $CACHE/hangover/wine/configure --prefix=$PREFIX \
    --enable-archs=x86_64 --without-x --without-freetype --without-fontconfig \
    --without-cups --without-dbus --without-pulse --without-gstreamer \
    --without-oss --without-mingw --disable-tests && \
  make -j$(nproc) __tooldeps__ )

# 2) cross build (dengan env NDK):
( cd $CACHE/wine-build && \
  $CACHE/hangover/wine/configure --prefix=$PREFIX \
    --host=aarch64-linux-android --with-wine-tools=$CACHE/wine-tools \
    --enable-archs=aarch64 --without-x --without-freetype --without-fontconfig \
    --without-cups --without-dbus --without-pulse --without-gstreamer \
    --without-oss --without-mingw --disable-tests && \
  make -j$(nproc) && make install )
```

Tabel error yang pernah muncul + solusi:

| Error | Penyebab | Solusi | Status |
|---|---|---|---|
| `you must use the --with-wine-tools option when cross-compiling` | cross tanpa tools host | build `__tooldeps__` dulu, `--with-wine-tools=` | ✅ rev A |
| `Cannot build a 32-bit program` | tooldeps arm64ec minta target PE/i386 | llvm-mingw, `--enable-archs=x86_64` saja di fase tools | ⏳ rev B |
| `posix_spawnp undeclared` | bionic <28 | shim (opsi A) atau API 28 (opsi B) | ⏳ rev B |
| `libandroid-sysv-semaphore` not found (box64) | TERMUX=ON menuntut pkg Termux | sed hapus dari CMakeLists | ✅ rev A (BH-11) |
| `pthread_*inheritsched/protocol` implicit | API 26 | `-DTERMUX=ON` (stub upstream) | ✅ rev A (BH-10) |

## 6. Referensi eksternal

- Superproject Hangover: https://github.com/AndreRH/hangover (tag `hangover-11.16`, pin `56e385b`)
- Wine submodule (branch `arm64ec`): https://github.com/AndreRH/wine (pin `4ddf1ba`)
- Box64: https://github.com/ptitSeb/box64 (tag `v0.3.8`, pin `81c56d7`); wow64 branch: `AndreRH/box64` pin `2f130fa`
- llvm-mingw (untuk PE tools / wowbox64): https://github.com/mstorsjo/llvm-mingw/releases
- WineHQ dokumentasi build: https://gitlab.winehq.org/wine/wine/-/wikis/Building-Wine
- Termux wine packaging (referensi pola patch — jangan ekstrak binary): https://github.com/termux/termux-packages
- Winlator: https://github.com/brunodev85/winlator — **reference only** (glibc/proot based)
- Bionic API levels: `$NDK/sysroot/usr/include/` (sumber kebenaran) + https://android.googlesource.com/platform/bionic/

## 7. Test methodology

1. **Verifikasi ELF** (wajib, otomatis di CI): `tools/check-arm-compat.sh` —
   `file` = aarch64 ELF shared, `readelf -h` Class 64-bit Machine AArch64,
   `readelf -d` NEEDED **hanya** `libc.so`/`libm.so`/`libdl.so` (TIDAK boleh
   `libpthread`/`librt`/`libdl_static` — tanda bocor glibc).
2. **Verifikasi minSdk**: `aapt dump badging app-debug.apk | grep sdkVersion` →
   `sdkVersion:'26'` (APK utama; APK eksperimental wine dilarang menggantikan utama).
3. **Smoke test device**: import `tests/fixtures/exe/hello.exe` (PE32+ console) →
   Run → Start → expect log `Hello from Win32!` + **exit 0**; `hello32.exe` (PE32)
   = jalur Box32/wow64 (rev B/C) — catat hasil di matrix.
4. **adb logcat**: `adb logcat | grep -Ei "exestart|wine|box64"` untuk trace spawn
   wineserver. WINEDEBUG=-all di JNI; untuk debug device ganti sementara `+all`.
5. Negative control rev B (tanpa wine): Start → toast `Wine gagal start · exit 127`,
   app tidak crash (regression test manual di HP).

## 8. Peringatan untuk agent berikutnya

- **TIMEBOX**: maksimal **4 jam** kerja Wine per sesi, **maksimal 4 iterasi CI**
  wine-spesifik per sesi. Lewat itu → STOP, update §4, lapor jujur, rilis fallback
  no-wine. Fallback no-wine adalah status rilis yang VALID, bukan kegagalan.
- Sandbox kecil (2 core/3.9 GB/9.8 GB): **jangan build wine di sandbox** — pakai CI
  (16 GB RAM). Wine build dir bisa >3 GB; disk sandbox tidak cukup bersama SDK/NDK/Rust.
- Jangan pernah `--with-wine-tools` tanpa membangun tools dulu; jangan buat tools
  dengan env NDK (campuran bionic/PE = sumber error iterasi 2-3 rev A).
- Jangan pakai branch floating (`main`) — semua pin SHA (§2.3).
- `libwine64.so` ~100-120 MB → JANGAN commit (FILE_SIZE_POLICY); hanya artifact CI.
- Kalau satu opsi gagal 2x dengan error yang sama → opsi itu ditutup untuk rev ini,
  pindah opsi berikutnya. Jangan tuning buta flag.

## 9. Batasan lisensi

| Komponen | Lisensi | Kewajiban |
|---|---|---|
| Wine (incl. branch arm64ec Hangover) | **LGPL-2.1** | Dynamic-link OK; wajib menyediakan sumber/tautan sumber versi terpakai (pin SHA); larang static-link wine ke app; jangan redistribute binary tanpa sumber |
| Hangover (fex-emu parts) | **LGPL-2.1** | idem |
| Box64 | **MIT** | sertakan copyright notice; boleh statis/dinamis |
| Box86 | BSD-3 (portions) | sertakan notice |
| ExeStart (kode kita) | proyek internal | jangan commit token/keystore |

APK debug sideload-only rev A/B: wajib menulis pin SHA wine/box64 di docs (§2.3)
untuk memenuhi kewajiban "corresponding source" bila APK dibagikan.

## 10. Sumber daya sandbox (batas rev B)

| Resource | Nilai | Implikasi |
|---|---|---|
| CPU | 2 core | cargo/gradle serial-ish; `make -j2` maksimum; wine dilarang |
| RAM | 3.9 GB (avail ~3.3) | `-Xmx1536m` Gradle sudah diset; jangan daemon paralel |
| Disk | 9.8 GB (~9.7 free) | SDK+NDK+Rust+Gradle ≈ 5 GB; sisa <4 GB → TIDAK untuk wine build dir |
| Internet | OK | clone/patch/push/CI OK |
| Emulator | TIDAK ADA | test controller/overlay = manual di HP + unit test JVM |
| CI | ubuntu-latest 4 core/16 GB | tempat satu-satunya iterasi wine & build APK |
