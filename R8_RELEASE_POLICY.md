# R8_RELEASE_POLICY — ExeStart

Kelas yang dipanggil JNI **tidak boleh** di-obfuscate/renamed:
- `com.onisonge.exestart.ExeStartJni` (semua method native)
- `com.onisonge.exestart.PeValidator$Result` (dibangun via JNI `NewObject`)
- Semua method `native <methods>` (keepclasseswithmembernames)

Aturan di `app/proguard-rules.pro`:
```
-keep class com.onisonge.exestart.ExeStartJni { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.onisonge.exestart.PeValidator$Result { *; }
-keep class com.onisonge.exestart.LogCapture { *; }
```

Verifikasi sebelum release: `apksigner verify --print-certs`, lalu uji jalur JNI di perangkat (Start → log streaming muncul).
