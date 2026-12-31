# Keep serialization metadata and generated serializers
-keepattributes *Annotation*,InnerClasses,Signature,Exceptions
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.xtreamtv.launcher.**$$serializer { *; }
-keepclassmembers class com.xtreamtv.launcher.** {
    *** Companion;
}
-keepclasseswithmembers class com.xtreamtv.launcher.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# SettingsParityTest / reflection & schema descriptors
-keep class com.xtreamtv.launcher.data.model.LauncherSettings { *; }
-keep class com.xtreamtv.launcher.data.settings.SettingDescriptor { *; }
-keep class com.xtreamtv.launcher.data.settings.SettingOption { *; }
-keep class com.xtreamtv.launcher.data.settings.SettingsPatch { *; }

# Gomobile / embedded Tailscale JNI bridge
-keep class go.** { *; }
-keep class tsbridge.** { *; }
-dontwarn go.**
-dontwarn tsbridge.**

# sherpa-onnx JNI bindings
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Strip verbose/debug/info logs in release builds (saves logd CPU & hides transcript strings)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# OkHttp / Coil
-dontwarn okhttp3.**
-dontwarn okio.**
