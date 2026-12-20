# FILE_SIZE_POLICY — ExeStart

Batas per file (git / source zip): **24 MB**.

Dilarang commit:
- `*.so` — termasuk `libwine.so` (~100–120 MB). Bangun via `tools/build-hangover.sh` ke `app/src/main/jniLibs/` (gitignored). Pengecualian: `libexestart_jni.so` di-build Gradle/NDK dari `native/` (source-nya yang di-commit).
- `*.apk`, `*.aab`, `*.gguf`, `*.keystore`, `*.jks`, `*.b64`, `keystore.properties`
- `jniLibs/` seluruhnya, `build/`, `native/target/`, `.gradle/`
- Font: hanya OFL/free (IBM Plex Mono / DejaVu Sans Mono), 1 varian jika > 1 MB — subset jika perlu.

Pengecualian commit: `tests/fixtures/exe/*.exe` (≤ 100 KB per file — test fixture PE).
