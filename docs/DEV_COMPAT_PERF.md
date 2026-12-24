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

Peta ditulis ke `filesDir/dev-compat.env` sebagai kontrak yang bisa dibaca dispatch
native Rust (`exec_wine`/`exec_box64` iterasi berikutnya); di sesi ini knobs juga dicetak
ke log Run sebagai jejak keputusan.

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

## Gate

Unit test tambahan: BH-114 5, BH-115 4, BH-116 6, BH-117 8 → total Kotlin **69/69 PASS**.
`assembleDebug` sukses; kartu UI baru ada di Settings setelah section quota storage.
