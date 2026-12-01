# Jakarta Mail / Angus load providers and handlers by reflection.
-keep class org.eclipse.angus.** { *; }
-keep class jakarta.mail.** { *; }
-keep class jakarta.activation.** { *; }
-keep class com.sun.mail.** { *; }
-dontwarn org.eclipse.angus.**
-dontwarn jakarta.**
-dontwarn com.sun.mail.**
-dontwarn java.awt.**
-dontwarn javax.security.sasl.**
