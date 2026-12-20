# DESIGN — ExeStart rev A

## Ringkas
APK Android (arm64-v8a, minSdk 28) yang menjalankan `.exe` Windows via Wine **bionic-native** (Hangover) + Box64 — tanpa VM, tanpa kontainer/proot, tanpa emulator, tanpa root. Tiga layer: Android Shell (Kotlin/Views) → JNI Bridge (C) → Wine+Box64 → guest PE.

## Keputusan utama
- **Wine build: Hangover bionic** (bukan wineandroid upstream, bukan prebuilt Winlator yang glibc/proot-based). Fallback: wineandroid (Wine 11.x).
- **Translator: Box64 DynaRec** (MIT, terbukti di Android). Fallback: FEXCore.
- **Packaging runtime:** binary Wine/Box64 di-rename `libwine64.so`/`libbox64.so` → `jniLibs/arm64-v8a/` → Android auto-extract ke `nativeLibraryDir`, dipanggil `execve` dari JNI. DLL support files → extract on first run.
- **Prefix: Rencana A** — generate runtime di HP (`filesDir/prefix`, wineboot saat run pertama). Lebih aman rev A: tidak menambah asset, tidak butuh Wine Linux host.
- **UI:** Views (bukan Compose) — hemat RAM/build di mesin 2 core/3 GB. Dark-only, token sesuai `UI_TOKENS.md`.
- **Exec model:** fork+execve dengan pipe fd (stdout/stderr) → reader thread → LogCapture Flow → log view. Exit code 127 = exec gagal → toast (tidak crash).

## Batas
Rev A: x86_64 PE utama (x86 32-bit via jalur WoW64/Box32 menyusul), console app dulu, tanpa GPU offload, tanpa .NET/driver/anti-cheat.
