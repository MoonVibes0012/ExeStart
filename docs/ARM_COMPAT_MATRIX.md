# ARM_COMPAT_MATRIX — ExeStart rev B

Target: transparan soal dukungan arsitektur per rev. Update tiap kali ada hasil build/test baru.

## Chipset / device matrix

| Perangkat kelas | Chipset | GPU | Android | ABI | Box64 | Wine | Test status |
|---|---|---|---|---|---|---|---|
| Referensi rev A/B (user) | Qualcomm arm64 | Adreno | 8.0–8.1 (API 26/27) | arm64-v8a | ✅ libbox64.so (API 26) | ❌ deferred | manual pending |
| Referensi rev A/B (user) | Qualcomm arm64 | Adreno | 9+ (API 28+) | arm64-v8a | ✅ | ❌ deferred | manual pending |
| Low-end | MediaTek arm64 | Mali | 8.0+ | arm64-v8a | ✅ (build sama) | ❌ | manual pending |
| Emulator x86_64 | Intel | — | — | x86_64 | ❌ (abiFilters arm64 only) | ❌ | out of scope rev B |

> Sandbox tidak punya emulator/perangkat — kolom test status diisi manual oleh user
> (checklist HANDOFF.md). Build verification (ELF AArch64 + NEEDED bionic) dilakukan
> otomatis di CI via `tools/check-arm-compat.sh`.

## ABI support per rev

| ABI | Box64 (DynaRec) | Box86/Box32 | Wine | Status |
|---|---|---|---|---|
| **arm64-v8a** | ✅ v0.3.8 pin `81c56d7`, API 26, NEEDED libc/libm/libdl | ⏳ rev B: eksperimen `-DBOX32=ON` (lihat §Box32) | ⏳ rev B: opsi B/C/A (docs/WINE_ANDROID8_MIGRATION.md) | **rev A/B target utama** |
| **armv7** (32-bit) | ❌ Box64 DynaRec ARM64 tak berlaku; butuh **Box86** (ptitSeb/box86, DynaRec ARM32 ada upstream) | n/a | ❌ | ❌ tidak direncanakan rev B — APK single-ABI arm64 (minSdk 26 device arm64 praktis semua) |
| x86_64 / x86 | (bukan target — guest-nya x86) | — | — | ❌ |

### Big.LITTLE (sched)
- Box64 DynaRec memakai `pthread` affinity default OS — di big.LITTLE, thread box64
  bisa pindah core (DynaRec block cache per-core dinonaktifkan? — Box64 menangani via
  ARM64 dynarec shared; tidak ada setting khusus rev B). Catatan: performa optimal
  = pin ke big core via `taskset` — rev C candidate (butuh root? `sched_setaffinity`
  untuk proses sendiri tidak butuh root).
- Wine thread scheduling: default. Tidak ada tindakan rev B.

### GPU (persiapan rev C — DXVK)
- **Adreno**: driver turnip/freedreno jalur Zink — referensi Winlator (reference only);
  rev B belum menyentuh.
- **Mali**: jalur Zink/panfrost — lebih berat; catat risiko.
- ExeStart rev B: **software rendering saja** (tanpa GPU offload) — konsisten batas
  rev A (console app tidak butuh GPU).

## Box32 (PE32/x86 32-bit) — eksperimen rev B

- Box64 v0.3.8 punya dukungan **BOX32** (jalankan ELF/x86 32-bit) — untuk PE32 via
  wine-wow64 dibutuhkan jalur berbeda (wowbox64). Rev B mencoba build box64 dengan
  `-DBOX32=ON` (hasil di progress tracker docs/WINE_ANDROID8_MIGRATION.md §4).
- `hello32.exe` (PE32 fixture) = test target ketika Box32/wow64 siap.

## Verifikasi build (otomatis)

```
tools/check-arm-compat.sh app/src/main/jniLibs/arm64-v8a/
# expect: ELF 64-bit · Machine: AArch64 · NEEDED hanya libc/libm/libdl
```
