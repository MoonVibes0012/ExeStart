# ExeStart R8 rules — see R8_RELEASE_POLICY.md
-keep class com.onisonge.exestart.ExeStartJni { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.onisonge.exestart.PeValidator$Result { *; }
-keep class com.onisonge.exestart.LogCapture { *; }
