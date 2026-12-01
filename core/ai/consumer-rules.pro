# Anthropic Java SDK: it ships its own precise R8 rules (META-INF/proguard/anthropic-java-core.pro)
# keeping only what Jackson reads by reflection. No blanket -keep here: it would keep the whole SDK,
# Jackson and kotlin.reflect (about 30 MB of dex).
-dontwarn com.anthropic.**
-dontwarn com.fasterxml.jackson.**
-dontwarn kotlin.reflect.**
# Optional server/annotation dependencies of the SDK that are never used on Android.
-dontwarn io.swagger.**
-dontwarn com.github.victools.**
-dontwarn io.opentelemetry.**
-dontwarn com.standardwebhooks.**
-dontwarn java.beans.**
-dontwarn javax.annotation.**
