# Optimization cycles — compat / speed / efficiency

## Cycle 1 (rev A awal)
| Keputusan | Compat | Speed | Efficiency | Catatan |
|---|---|---|---|---|
| Hangover bionic (bukan proot/glibc) | ++ | + | + | tanpa rootfs, start cepat |
| Box64 DynaRec (bukan interpreter) | + | ++ | + | DynaCache 2025 |
| Views bukan Compose | = | n/a | ++ | build/CPU hemat di 3 GB RAM |
| Prefix Rencana A (runtime init) | = | − (first run ~10 s) | ++ | APK −5 MB |
| fork+execve via JNI (bukan ProcessBuilder) | + | + | = | kontrol fd penuh |
| Dark-only | = | n/a | + | rev B light via token swap |

## Cycle 2 (rev B)
| Keputusan | Compat | Speed | Efficiency | Catatan |
|---|---|---|---|---|
| JNI C → Rust cdylib | + | = (header ns-class; scan anti-cheat µs — fitur baru) | + | safety + testability; bench jujur di docs/RUST_MIGRATION_BENCH.md |
| Scan anti-cheat zero-alloc first-byte table | + | ~6× vs v1 alloc | + | BH-14; one-shot per import, bukan hot path |
| Virtual controller overlay Views | + | = | + | API 26 TYPE_APPLICATION_OVERLAY; tanpa Compose runtime |
| Preset layout JSON di assets | + | = | ++ | parser mini tanpa dep org.json di unit test host |
| Wine eksperimen non-fatal per-eksperimen | + | + | + | satu eksperimen gagal tidak mematikan box64/APK |
| BOX32 box64 stage terpisah | + | = | = | jalur PE32 (opsional; gagal ≠ fatal) |

## Cycle 3 (optimasi lanjutan tingkat 2 — sesi 2026-12-24)
Fokus: kebenaran runtime Windows (Wine/Box64/PE), I/O flash, dan memori di perangkat 2–3 GB.

| Keputusan | Compat | Speed | Efficiency | Catatan |
|---|---|---|---|---|
| Env lockdown penuh Wine/Box64 (BH-65) | ++ | = | + | `LD_*`/`DBUS`/`WAYLAND`/`DISPLAY`/`BOX32` dibuang; hilang risiko ELIBBAD dari `.so` host; PATH minimal |
| Staging binary idempoten (BH-68) | = | ++ | ++ | `libbox64.so` ±20 MB tidak disalin ulang ke alias tiap Start; banding ukuran + magic ELF |
| Prune aset basi saat re-extract (BH-68) | ++ | = | ++ | DLL/`.so` versi lama dibuang sebelum salin ulang; tidak ada campur versi saat upgrade APK |
| Tabel needle anti-cheat const statis (BH-67) | = | + | + | hilang `Vec` alloc per `parse`; scan tetap single-pass zero-copy |
| Preflight wajib ELF AArch64 valid (BH-69) | ++ | + | = | gagal cepat sebelum `fork()`, bukan exit 127 diam; endian little-endian dicek |
| Visibilitas errno `chdir` + fallback stderr (BH-70) | ++ | = | = | diagnostik lapangan membedakan ENOENT/EACCES/ENOEXEC; pesan `err:` tidak hilang |
| Diagnostik Wine err+warn + reset SIGPIPE (BH-73) | ++ | = | = | DLL/`err:module` hilang terlihat di log HP; EPIPE karena warisan JVM tidak menyesatkan emulator |
| Cleanup volatile saat Stop manual (BH-71) | = | = | ++ | trace/core/work/prefix tidak menumpuk antar-run yang dihentikan user |
| Workdir Box64 menyertakan `tmp/cache/xdg-data` (BH-66) | ++ | = | + | TMPDIR HOME fallback Box64 valid sejak start, bukan gagal tulis temp |

### Catatan ukur Cycle 3
- Tidak ada benchmark perangkat baru (sandbox tanpa HP); keuntungan speed/efficiency berupa pengurangan salinan besar tiap run dan alokasi per-parse, bukan angka mikrodetik. Bench jujur ditambah bila ada pengukuran perangkat di iterasi berikutnya.
- Compat adalah bobot utama Cycle 3: perubahan env/preflight/staging mencegah kegagalan eksekusi (127/ELIBBAD/temp-missing) yang sebelumnya hanya terlihat di log HP.

## Cycle 4 (toolchain lokal + kualitas kompilasi — sesi 2026-12-24 lanjutan)
Fokus: menjalankan gate di mesin (bukan hanya mengandalkan CI), menutup blocker kompilasi, dan mengurangi pekerjaan render/parser yang tidak perlu.

| Keputusan | Compat | Speed | Efficiency | Catatan |
|---|---|---|---|---|
| `buildFeatures.buildConfig=true` (BH-92) | ++ | = | = | Tanpa ini `compileDebugKotlin` gagal di AGP 8; gerbang Kotlin tidak pernah hijau |
| Parser angka JSON ketat (BH-90) | ++ | = | + | JSON preset rusak ditolak utuh, bukan memakai nilai kacau di layout runtime |
| `equals/hashCode` konsisten penuh (BH-91) | ++ | = | = | `HashSet`/`Map` kontrol tidak bisa kehilangan entri akibat hashCode beda |
| `pressedIds()` sekali per frame overlay (BH-95) | = | + | + | Tidak ada pembangun `HashSet` ganda tiap frame render; aman saat multi-touch |
| `PackageInfoCompat.getLongVersionCode` (BH-96) | + | = | + | Hilang warning deprecated; marker staging tahan versi panjang |
| Zero-warning `compileDebugKotlin` (BH-93/BH-94) | = | = | + | Redundansi `!!` dan variabel/parameter tak terpakai dibersihkan sebelum bertambah fitur |
| Manifest native-lib dikelola DSL (BH-97) | = | = | + | `extractNativeLibs` tidak lagi ganda di manifest sumber; merge deterministik lewat `useLegacyPackaging=true` |
| `RLIMIT_CORE=0` di child (BH-98) | ++ | = | ++ | Cegah core dump GB-an dari crash loop; sumber terbesar pertumbuhan disk tak terkontrol |
| Disk guard menghitung symlink file (BH-99) | + | = | + | Ukuran staging alias tidak lagi lolos dari perhitungan guard |
| Guard 512 MB pasca-staging + prune volatile (BH-100) | ++ | = | ++ | Fork dibatalkan sebelum emulator menulis; core/log/trace lama dibuang tiap siklus |
| Wipe penuh staging saat marker basi (BH-101) | + | = | ++ | Tidak ada penumpukan DLL/alias lintas versi di `filesDir/wine` |
| Remove file by path-identity (BH-102) | ++ | = | = | Index basi dari `forEachIndexed` tidak lagi bisa menghapus entri lain |
| Escape JSON kontrol di cheat table (BH-103) | ++ | = | + | Tabel dengan label multibaris/tab tetap valid saat dimuat ulang |
| Guard disk hanya pohon volatile (BH-105) | = | ++ | ++ | Tiap detik tidak lagi menelusuri pohon statis `filesDir/wine` ±350 MB; I/O guard turun drastis |
| Validasi PE baca 2 MiB pertama (BH-106) | + | + | ++ | Tidak ada alokasi heap 64 MiB per file saat import / refresh daftar; header & anti-cheat scan memang dibatasi 2 MiB |

### Catatan ukur Cycle 4
- Tidak ada benchmark perangkat; keuntungan speed/efficiency berupa penghapusan pekerjaan per-frame, per-parse, dan per-detik I/O guard, bukan angka mikrodetik.
- Verifikasi objektif yang ada: 51 Rust test + 12 PE Python + 40 JVM Kotlin test hijau, `clippy -D warnings` bersih, dan tidak ada warning Kotlin. Benchmark render overlay di perangkat ditunda sampai smoke Wine/Box64 berjalan.
