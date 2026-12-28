# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.austinwebre.lahistoricalmarkers.model.**$$serializer { *; }
-keepclassmembers class com.austinwebre.lahistoricalmarkers.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.austinwebre.lahistoricalmarkers.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor / Coroutines / OkHttp
-keepclassmembers class * implements io.ktor.client.engine.HttpClientEngine { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**

# MapLibre Native
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**
