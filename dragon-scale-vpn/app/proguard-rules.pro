# ProGuard / R8 rules for Dragon Scale VPN

# Keep WireGuard tunnel classes
-keep class com.wireguard.** { *; }

# Keep Retrofit service interfaces
-keep,allowobfuscation interface com.sovereign.dragonscale.network.VpnApiService
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Keep Gson data models
-keepclassmembers class com.sovereign.dragonscale.network.** {
    <fields>;
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Tink / EncryptedSharedPreferences (errorprone annotations not on classpath)
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi

# Keep crypto / EncryptedSharedPreferences
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }

# Tink optional download/util deps (not used at runtime in this app)
-dontwarn com.google.api.client.http.GenericUrl
-dontwarn com.google.api.client.http.HttpHeaders
-dontwarn com.google.api.client.http.HttpRequest
-dontwarn com.google.api.client.http.HttpRequestFactory
-dontwarn com.google.api.client.http.HttpResponse
-dontwarn com.google.api.client.http.HttpTransport
-dontwarn com.google.api.client.http.javanet.NetHttpTransport$Builder
-dontwarn com.google.api.client.http.javanet.NetHttpTransport
-dontwarn org.joda.time.Instant
