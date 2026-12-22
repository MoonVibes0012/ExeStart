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
