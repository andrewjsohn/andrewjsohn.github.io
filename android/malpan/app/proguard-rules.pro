# kotlinx.serialization keeps its generated serializers via the plugin; ML Kit ships its own consumer rules.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.andrewjsohn.malpan.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# MediaPipe (look mode) reaches its Java classes from native code and uses protobuf-lite reflection.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn com.google.auto.value.**
-dontwarn javax.lang.model.**
