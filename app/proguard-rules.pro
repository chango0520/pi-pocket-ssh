# Keep JSch classes loaded dynamically via Class.forName (including bc.* Ed25519/X25519 path).
# BouncyCastle itself is intentionally NOT broadly kept so R8 can strip unused algorithms.
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn com.jcraft.jzlib.**
-dontwarn org.ietf.jgss.**
-dontwarn org.apache.tools.**
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.**

# Keep kotlinx.serialization metadata & generated serializers.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep,includedescriptorclasses class dev.pipocket.**$$serializer { *; }
-keepclassmembers class dev.pipocket.** {
    *** Companion;
}
-keepclasseswithmembers class dev.pipocket.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
