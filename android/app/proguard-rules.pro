# Preserve JNI contract classes & native methods
-keep class dev.nullgate.app.vpn.NativeBridge { *; }
-keep interface dev.nullgate.app.vpn.VpnSocketProtector { *; }
-keep class * implements dev.nullgate.app.vpn.VpnSocketProtector {
    public boolean protectFd(int);
}

# Preserve kotlinx.serialization DTOs, enums, and serializers across R8 optimization
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.nullgate.app.vpn.**$$serializer { *; }
-keepclassmembers class dev.nullgate.app.vpn.** {
    *** Companion;
}
-keep,includedescriptorclasses class dev.nullgate.app.data.**$$serializer { *; }
-keepclassmembers class dev.nullgate.app.data.** {
    *** Companion;
}
-keepclassmembers enum dev.nullgate.app.data.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep @kotlinx.serialization.Serializable class dev.nullgate.app.** { *; }
