# hello.exe — catatan smoke test (sandbox 2026-12-24)

Tujuan: memverifikasi fixture `tests/fixtures/exe/hello.exe` (kontrak regresi PE
yang dipakai `tests/test_pe_compat.py`) benar-benar cetak output yang diharapkan,
sebelum dijalankan lewat runtime Android (Box64/Wine).

## Lingkungan uji

- Host sandbox: Debian/Ubuntu x86_64, **tanpa `/dev/kvm`** (tidak ada flag
  `vmx`/`svm`, modul KVM tidak dimuat) → emulator Android/KVM tidak bisa jalan
  di sini; tidak ada build APK yang bisa dieksekusi langsung di mesin ini.
- `wine64` 6.0.3 (paket host, bukan runtime ExeStart) dipakai hanya untuk
  mengeksekusi PE fixture di Linux; hasil ini **bukan** bukti Box64/Hangover di
  Android.

## Hasil

| Fixture | Format | Eksekusi | Output | Exit |
|---|---|---|---|---|
| `tests/fixtures/exe/hello.exe` | PE32+ (x86-64) console | `wine64 hello.exe` | `Hello from Win32!` + `argv[0]: ...hello.exe` | 0 |
| `tests/fixtures/exe/hello32.exe` | PE32 (i386) console | `wine64 hello32.exe` | — | 123 (tidak ada dukungan 32-bit pada paket `wine64` host) |

Perintah yang dipakai:

```
WINEDEBUG=-all WINEDLLOVERRIDES="mscoree,mshtml=" \
WINEPREFIX=$HOME/wine-smoke WINEARCH=win64 \
/usr/lib/wine/wine64 tests/fixtures/exe/hello.exe
# Hello from Win32!
# argv[0]: .../tests/fixtures/exe/hello.exe
# exit 0
```

## Yang masih harus diuji di perangkat (di luar sandbox ini)

1. `hello.exe` lewat **Box64** (jalur utama no-wine di APK): stdout
   `Hello from Win32!` dan exit 0; ini ada di checklist `HANDOFF.md`.
2. Jalur Wine arm64/Hangover tetap eksperimen non-fatal; `ntdll.so` dengan
   ekspor `__wine_main` dan loader ELF AArch64 menjadi prasyarat tier `loader`.
3. Ukur trik storage: setelah BH-98…BH-101, pastikan tidak ada `core.*` baru
   di `filesDir/work/<exe>` dan breakdown guard tidak lagi melampaui 250 MB.

## Catatan arsitektur

- Host Wine di atas tidak menggantikan Box64: ExeStart memuat runtime khusus
  AArch64 (`libbox64.so` / `libwine64.so`) yang dibangun CI untuk Android.
- `hello32.exe` (PE32) berada pada jalur Box32 eksperimental (`libbox64-32.so`),
  bukan target utama build `arm64-v8a`.

## Rerun 2026-12-25 (host wine64 6.0.3)

- `hello.exe` → `Hello from Win32!` + `argv[0]`, **exit 0** (konsisten dengan tabel di atas).
- `hello32.exe` → **exit 123** (paket `wine64` tanpa dukungan 32-bit).
- Tetap bukan bukti runtime Android (Box64/Wine AArch64 bionic); lihat `docs/KVM_AUDIT.md` §7.
