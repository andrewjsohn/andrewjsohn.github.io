# kotlinx.serialization keeps its generated serializers via the plugin; ML Kit ships its own consumer rules.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.andrewjsohn.malpan.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
