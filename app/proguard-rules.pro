# Project-specific ProGuard rules.

# Keep Room DAO interfaces.
-keep @androidx.room.Dao class * { *; }

# OkHttp/Okio publish consumer rules, but keep warnings quiet for transitive optional classes.
-dontwarn okhttp3.**
-dontwarn okio.**

# Tink references compile-time Error Prone annotations that are not packaged at runtime.
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
