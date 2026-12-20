# Android 8 (API 26) Compatibility Audit — rev A

Date: 2026-12-21 · Auditor: automated agent · Result: **minSdk lowered 28 → 26, no API-level regressions found**

## What was checked

| Area | Item | Verdict |
|---|---|---|
| Gradle | `app/build.gradle.kts` `minSdk` | **Changed 28 → 26** |
| Gradle | `targetSdk = 35`, `compileSdk = 35` | Kept (normal: compileSdk > minSdk) |
| Gradle | Dependencies: core-ktx 1.13.1, appcompat 1.7.0, recyclerview 1.3.2, material 1.12.0, lifecycle 2.8.4 | All minSdk ≤ 21 — safe on API 26 |
| Gradle | AGP 8.5.2 / Kotlin 1.9.24 / JDK 17 | Fine with minSdk 26 |
| Manifest | `foregroundServiceType` (API 29+) | Not used — nothing to guard |
| Manifest | `requestLegacyExternalStorage` (API 29) | Not used — app uses SAF (`ACTION_OPEN_DOCUMENT`), no storage permission needed |
| Manifest | Runtime permissions | Not required (SAF only) |
| Kotlin | `Build.VERSION.SDK_INT >= 28/29/33` guards | No such usages — grep clean |
| Kotlin | API surface audit (`MainActivity`, `ExeFilePicker`, `WinePrefixMgr`, `LogCapture`, `ExeStartJni`, `PeValidator`) | All APIs used are API ≤ 26: programmatic Views, `Theme.Material.NoActionBar` (21+), `statusBarColor`/`navigationBarColor` (21+), `ACTION_OPEN_DOCUMENT` (19+), `ParcelFileDescriptor.createPipe` (1+), custom `Toast.view` (deprecated in 30, still functional — intentional, dark-only UI) |
| Native | `android.platform=android-28` in box64 build (tools/build-hangover.sh) | Lowered to `android-26` — box64 runs fine on API 26 |
| JNI | `libexestart_jni.so` built by CMake with NDK | NDK min API controlled by `ANDROID_PLATFORM` — set to 26 in workflow |

## Notes

- Android 8.0/8.1 (API 26/27) devices are arm64 — `abiFilters arm64-v8a` is compatible.
- `extractNativeLibs="true"` keeps `.so` extraction to `nativeLibraryDir` identical across API levels.
- No behavior is gated behind API level in rev A; the app degrades gracefully (toast `exit 127`) when the Wine runtime is absent, on all supported API levels.
