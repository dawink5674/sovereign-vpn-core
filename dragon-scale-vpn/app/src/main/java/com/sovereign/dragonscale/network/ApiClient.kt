package com.sovereign.dragonscale.network

import com.sovereign.dragonscale.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Singleton Retrofit API client.
 * Base URL and API key are injected from BuildConfig.
 */
object ApiClient {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.BODY
        } else {
            HttpLoggingInterceptor.Level.NONE
        }
    }

    /** Attach API key to all requests (control plane requires auth for /api/peers*). */
    private val authInterceptor = Interceptor { chain ->
        val original = chain.request()
        val key = BuildConfig.API_KEY
        val request = if (key.isNotBlank()) {
            original.newBuilder()
                .header("Authorization", "Bearer $key")
                .header("X-API-Key", key)
                .build()
        } else {
            original
        }
        chain.proceed(request)
    }

    private val httpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(httpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val vpnApi: VpnApiService = retrofit.create(VpnApiService::class.java)
}
