-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keep,includedescriptorclasses class com.tabana.OrunmilaR2.**$$serializer { *; }
-keepclassmembers class com.tabana.OrunmilaR2.** {
    *** Companion;
}
-keepclasseswithmembers class com.tabana.OrunmilaR2.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn okhttp3.**
-dontwarn okio.**
