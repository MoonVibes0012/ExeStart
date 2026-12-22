# TEST_REPORT rev C (2026-12-22, commit 2389296)
## Rust (native/rust)
- cargo test --all-targets: 42 + 4 + 3 = 49 passed, 0 failed ✅
- cargo clippy --all-targets -- -D warnings: bersih, 0 warning ✅
## Kotlin/JVM
- ./gradlew testDebugUnitTest: PeValidatorExtFallbackTest 5 + PeValidatorTest 4 + LayoutSerializationTest 8 + MappingTest 7 + VirtualControllerTest 13 = **37 tests**, 0 failures ✅ (run 51159886670, workflow Unit tests)
## Python PE compat
- tests/test_pe_compat.py: 12 passed, 0 failed ✅
## Static check APK
- unzip -l: lib/arm64-v8a/libexestart_jni.so + assets/controller_presets.json ✅
- llvm-readelf -h: Machine AArch64 ✅
- llvm-nm -D: 16 simbol Java_com_onisonge_exestart_* ✅
- aapt dump badging: sdkVersion:'26' ✅ (minSdk 26, Android 8)
- apksigner verify: debug cert OK ✅
## Batas
- Tidak ada emulator/perangkat → pengujian runtime (overlay, cheat, wine) = uji manual di HP.
