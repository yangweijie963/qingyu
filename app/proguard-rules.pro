# Qingyu V4 — R8 / ProGuard keep rules for Release builds.

# ---- Kotlin / Coroutines ----
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# ---- Retrofit / OkHttp ----
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keep interface retrofit2.** { *; }
-keepclassmembers,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }

# ---- Moshi (Retrofit converter) ----
-keep class com.squareup.moshi.** { *; }
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keepclassmembers class com.qingyu.app.data.remote.** {
    <init>(...);
    <fields>;
}
-dontwarn com.squareup.moshi.**

# ---- Room ----
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# ---- Coil ----
-dontwarn coil.**
-keep class coil.** { *; }

# ---- App domain / DTO models used via reflection / Moshi ----
-keep class com.qingyu.app.data.remote.** { *; }
-keep class com.qingyu.app.domain.model.** { *; }
-keep class com.qingyu.app.data.local.** { *; }
