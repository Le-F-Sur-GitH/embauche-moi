# Anthropic Java SDK: Jackson binds request/response models by reflection.
-keep class com.anthropic.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-dontwarn com.anthropic.**
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-keep class kotlin.Metadata { *; }
-keep class kotlin.reflect.** { *; }
-dontwarn kotlin.reflect.**
# Optional server/annotation dependencies of the SDK that are never used on Android.
-dontwarn io.swagger.**
-dontwarn com.github.victools.**
-dontwarn io.opentelemetry.**
-dontwarn com.standardwebhooks.**
-dontwarn java.beans.**
-dontwarn javax.annotation.**
