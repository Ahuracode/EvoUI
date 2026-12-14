# Keep Room and serialization metadata.
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn kotlinx.serialization.**
-keep,includedescriptorclasses class dev.evoui.**$$serializer { *; }
-keepclassmembers class dev.evoui.** {
    *** Companion;
}
-keepclasseswithmembers class dev.evoui.** {
    kotlinx.serialization.KSerializer serializer(...);
}