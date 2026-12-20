# EXE_COMPAT_MATRIX — ExeStart rev B

Apa yang bisa dijalankan APK ExeStart, per rev. Validator: `PeValidatorExt`
(Rust, `native/rust/src/pe_validator.rs`) — kontrak 0x8664/0x014C/0xAA64.

## Matriks tipe .exe

| Tipe PE | Contoh | Rev A | Rev B | Rev C target | Catatan |
|---|---|---|---|---|---|
| Console PE32+ (x86_64) | `hello.exe` fixture | ✅ (butuh runtime wine — no-wine = exit 127) | ✅ fondasi penuh (validator Rust + UI warning) | ✅ | target utama rev A |
| Console PE32 (x86) | `hello32.exe` fixture | ❌ | ⏳ Box32/wowbox64 eksperimen (ARM_COMPAT_MATRIX §Box32) | ⏳ | butuh Box32 atau box86 |
| GUI Win32 PE32+ tanpa .NET/DirectX | notepad-like | ❌ | ⚠️ di-import + warning "GUI rev C" (butuh display driver) | ⏳ | butuh X11/winex11 di rev C |
| GUI dengan DirectX 3D | game 3D | ❌ | ❌ (import ditolak? tidak — warning) | ❌→⏳ rev D+ | DXVK out of scope rev B |
| .NET Framework (CLR) | app C# | ❌ | ❌ **warning + blok Start** ("Butuh .NET runtime — out of scope") | ❌ butuh wine-mono | out of scope |
| DLL (0x2000) | library | ❌ import ditolak | ⚠️ warning + **blok Start** ("bukan program") | ❌ | valid PE tapi bukan executable |
| Anti-cheat (EAC/BattlEye/dll.) | game online | ❌ | ❌ **warning + blok Start** ("tidak akan jalan") | ❌ | heuristik string import (≤2 MB awal) — bukan jaminan 100% |
| Steam / launcher besar | steam.exe | ❌ | ❌ (GUI + anti-cheat + DRM) | ❌ | out of scope |
| ARM64 PE (0xAA64) | Windows-on-ARM app | ⚠️ valid tapi unsupported | ⚠️ warning "arsitektur tidak didukung" | ❌ | tidak ada jalur (bukan x86 guest) |

## Aturan pesan (PeValidatorExt.warnings)

| Kondisi | Pesan | Severity |
|---|---|---|
| `!valid` | "Bukan file .exe yang valid" | ERROR (blok) |
| size > 500 MB | "File > 500 MB — terlalu besar" | ERROR (blok, ditolak saat import) |
| machine tak dikenal | "Arsitektur PE tidak dikenal (0x....)" | ERROR |
| isDLL | "File DLL — bukan program yang bisa dijalankan langsung" | ERROR |
| hasCLR | "Butuh .NET runtime — out of scope" | ERROR |
| hasAntiCheat | "Anti-cheat terdeteksi — tidak akan jalan" | ERROR |
| machine 0x014C | "32-bit .exe — butuh Box86 (rev B/C)" | WARN (boleh coba) |
| isGUI | "GUI Win32 — tampilan menyusul di rev C" | WARN |
| console x86_64 | "OK · console PE32+ · target utama rev A" | INFO |
| file < 64 B | "File terlalu kecil — bukan .exe" | ERROR (import) |
| magic MZ tidak ada | "Bukan file .exe yang valid (magic MZ tidak ada)" | ERROR (import) |
| PE sig rusak | "Header PE rusak" | ERROR (import) |
| 0 byte | "File 0 byte — bukan .exe" | ERROR (import) |

## `detect_features` — return contract (Rust ↔ Kotlin)

```
{ valid, machine, subsystem, size,
  is64bit, isDLL, hasCLR, hasAntiCheat, isConsole, isGUI }
```
- JNI: `PeValidatorExt.validateExt(ByteArray): ExtResult?` — `(ZIIIZZZZZZ)V`.
- Signature rev A `PeValidator.validate(ByteArray): Result?` TETAP (`(ZIII)V`).

## Batas validasi (jujur)

- Anti-cheat = heuristik string pada 2 MB pertama file — program bisa
  false-negative (string terenkripsi) → dipakai sebagai WARNING keras, bukan
  kepastian.
- Import membaca maks 64 MB pertama untuk validasi (header + heuristic);
  file > 500 MB ditolak (FILE_SIZE_POLICY konsisten).
- File terpotong di tengah import table → tetap dianggap valid bila header OK.
