# Libraries reference optional classes that don't exist on Android.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn dadb.**
-dontwarn okio.**

# Keep the ADB library intact (it is driven through its public API only).
-keep class dadb.** { *; }

# Enums are saved by name in preferences.
-keepclassmembers enum com.openremote.app.model.** { *; }

# Test-framework / JDK-only classes dragged in by a dependency; never used on Android.
-dontwarn java.util.spi.ToolProvider
-dontwarn org.junit.**
-dontwarn org.opentest4j.**
-dontwarn org.apiguardian.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn org.slf4j.**
