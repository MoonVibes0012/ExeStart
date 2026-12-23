# ExeStart R8 rules — see R8_RELEASE_POLICY.md
-keep class com.onisonge.exestart.ExeStartJni { *; }
-keep class com.onisonge.exestart.PeValidator { *; }
-keep class com.onisonge.exestart.PeValidator$Result { *; }
-keep class com.onisonge.exestart.PeValidatorExt { *; }
-keep class com.onisonge.exestart.PeValidatorExt$ExtResult { *; }
-keep class com.onisonge.exestart.cheat.GameTrainerBridge { *; }
-keep class com.onisonge.exestart.controller.GameControllerBridge { *; }
-keep class com.onisonge.exestart.LogCapture { *; }
-keepclasseswithmembernames class * { native <methods>; }

# JNI bridges and result models must survive R8/minification; method names and
# field layouts are part of the Kotlin/Rust FFI contract.
-keep class com.onisonge.exestart.ExeStartJni { *; }
-keep class com.onisonge.exestart.PeValidatorExt$ExtResult { *; }
-keep class com.onisonge.exestart.controller.** { *; }
-keep class com.onisonge.exestart.cheat.** { *; }
-keepclassmembers class com.onisonge.exestart.** {
    native <methods>;
    public <init>(...);
}
