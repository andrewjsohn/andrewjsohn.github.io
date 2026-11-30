# Keep nothing special; Compose + Kotlin are R8-friendly.

# kotlinx.serialization: keep generated serializers for the network protocol.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class com.andrewjsohn.hitstay.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.andrewjsohn.hitstay.**$$serializer { *; }
