# Modelos serializados con kotlinx.serialization
-keep,includedescriptorclasses class mx.atoledo.musica.data.**$$serializer { *; }
-keepclassmembers class mx.atoledo.musica.data.** {
    *** Companion;
}
-keepclasseswithmembers class mx.atoledo.musica.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
