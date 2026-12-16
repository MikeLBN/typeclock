# Saved widget styles are JSON made by kotlinx.serialization. The library ships its own rules;
# these keep the app's generated serializers too, so old saved styles always load.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class app.typeclock.**$$serializer { *; }
-keepclassmembers class app.typeclock.** {
    *** Companion;
}
-keepclasseswithmembers class app.typeclock.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Enum names are stored in the JSON.
-keepclassmembers enum app.typeclock.** { *; }
