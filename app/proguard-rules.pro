# Typed navigation routes are resolved through their generated kotlinx.serialization serializers.
-keepclassmembers @kotlinx.serialization.Serializable class io.github.lefsurgith.target.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep line numbers for readable local crash reports (no telemetry, spec 10).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
