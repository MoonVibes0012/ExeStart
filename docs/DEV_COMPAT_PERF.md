# DEV · Performa Universal, Compat Linux, Anti-Loop, Runtime Scanner (BH-114…BH-117)

Empat fungsi dev tambahan di panel Settings (kartu **DEVELOPER · PROFILE, COMPAT & GUARDS**),
selain quota storage BH-108. Semua keputusan inti dipisah ke objek murni Kotlin agar diuji unit JVM.

## BH-114 — Dukungan hardware universal (`dev/HardwareProfile.kt`)

Prinsip: **app menyesuaikan hardware** (bukan hardware yang dipaksa ke app), supaya waktu
optimasi manual dipangkas. `HardwareProfile.collect(context)` membaca:

| Input | Dipakai untuk |
|---|---|
| `Runtime.availableProcessors()` | tier + jumlah utas worker |
| `ActivityManager.MemoryInfo.totalMem` | batas tier LOW/HIGH |
| `Build.SUPPORTED_ABIS.first()` | catatan ABI di log |

Tier:

| Tier | Syarat | Utas | Load scale | Runtime |
|---|---|---|---|---|
| LOW | core ≤2 atau RAM < 1.5 GiB | 1 | 50% | senyap |
| BALANCED | sisanya | 2 | 75% | senyap |
| HIGH | core ≥6 dan RAM ≥4 GiB | 4 | 100% | log diagnostik ringan |

Tidak ada knob manual di UI: tier dibaca ulang tiap Settings dibuka dan tiap Run.

## BH-115 — Peningkatan kompatibilitas Linux (`dev/LinuxCompatTuner.kt`)

Menyusun environment konsisten untuk Wine/Box64 di bionic:

- `HOME`/`WINEPREFIX` → prefix privat; `TMPDIR/TMP/TEMP` → folder app (bukan `/tmp` bersama)
- `LD_LIBRARY_PATH` → `prefix/lib`
- `MALLOC_ARENA_MAX=2` (tekan fragmentasi heap di perangkat kecil)
- `LC_ALL=C.UTF-8`, `TZ` dari zona lokal
- `BOX64_LOG`, `BOX64_DYNAREC`, `BOX64_DYNACACHE=0`, `BOX64_TRACE=0`, `WINEDEBUG`, `WINEESYNC=0`

Peta ditulis ke `filesDir/dev-compat.env`. Mulai BH-119 dispatch native Rust
(`exec_wine`/`exec_box64`) membaca file ini sebagai overlay; kunci staging
aman dilindungi, kunci tunable tier menggantikan default. Di sesi awal knobs
juga dicetak ke log Run sebagai jejak keputusan.

## BH-116 — Anti-loop lapis 1 (`dev/LoopGuard.kt`)

Deteksi cerdas paling sederhana untuk uji coba: baris log yang setelah normalisasi
(lowercase, angka→`<n>`, path→`<path>`, hex→`<hex>`, spasi dilebihkan) sama berulang
≥8× dalam jendela 40 baris → latch trip → timer guard memanggil `stopActiveProcess()`.
Non-blocking, thread-safe, dan `reset()` tiap Run baru. Lapis berikutnya (mis. pola
fork/exit berulang, CPU spin tanpa output) tinggal menambahkan detektor di kelas ini.

## BH-117 — Kompatibilitas multi-bahasa/runtime (`dev/RuntimeClassifier.kt`)

Game EXE sering membawa runtime lain. Pemindai ringan pada 64 KiB pertama file:

| Family | Status | Bukti signature |
|---|---|---|
| Native C/C++ | didukung | fallback MZ |
| MSVC | didukung | `vcruntime140.dll`, `msvcrt.dll`, `msvcp140.dll` |
| VB6 | didukung | `msvbvm60.dll` |
| Delphi/Pascal | didukung | `Borland`, `Delphi`, `TPF0` |
| .NET / CLR | **belum native** | `mscoree.dll`, `_CorDMain`, `clr.dll` |
| Java/JVM | **belum native** | `jvm.dll`, `Ljava/`, `jvm.cfg` |
| Python | **belum native** | `python311.dll`, `Py_Main`, `pyinstaller` |

Hasil muncul sebagai `runtime hint` di log sebelum fork; runtime belum-native hanya
memberi peringatan (non-fatal), bukan membatalkan Run.

## BH-119 — Konsumsi `dev-compat.env` di dispatch Rust (`native/rust/src/jni_export.rs`)

- Anchor Wine = `WINEPREFIX`; anchor Box64 = `workDir` (fallback prefix).
- File dicari dengan menelusur ke atas hingga 8 direktori; `filesDir/dev-compat.env`
  ditemukan tanpa menambah parameter JNI baru (signature Kotlin tetap kompatibel).
- Parser baris `KEY=VALUE`; komentar/baris kosong/CRLF dilewati; tidak ada ekspansi shell.
- 18 kunci staging dilindungi dari overlay (prefix, home/temp, `LD_LIBRARY_PATH`,
  `WINEDLLPATH`, `WINESERVER`, `PATH`, dynacache/dump/trace, sync Wine).
- Kunci tunable aman (`BOX64_LOG`, `BOX64_DYNAREC`, `WINEDEBUG`, `MALLOC_ARENA_MAX`,
  `TZ`, `EXESTART_TIER`, `EXESTART_LOAD_SCALE`) di-upsert menggantikan default native.
- Test Rust: proteksi kunci, upsert menggantikan entri lama, penemuan file di filesDir.

## BH-120 — Panduan runtime tak didukung (`RuntimeClassifier.unsupportedAdvice`)

`.NET/CLR`, Java/JVM, dan Python melaporkan baris advice non-fatal sebelum fork
(contoh: “Butuh Mono/.NET runtime di dalam Wine; belum didukung native ExeStart”).
Supported runtime (Native C, MSVC, VB6, Delphi) tidak menampilkan warning tambahan.

## Gate

Unit test tambahan: BH-114 5, BH-115 4, BH-116 6, BH-117 8, BH-120 2 → total
Kotlin **71/71 PASS**. Rust lib **47/47 PASS** (3 test BH-119), clippy
`-D warnings` bersih; `assembleDebug` sukses; kartu UI baru ada di Settings
setelah section quota storage.
