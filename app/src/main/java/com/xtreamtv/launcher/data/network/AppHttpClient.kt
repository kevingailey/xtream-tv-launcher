package com.xtreamtv.launcher.data.network

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared singleton OkHttpClient so all app modules reuse one connection pool and dispatcher
 * thread pool instead of spawning 11 separate pools on a 1.67 GB RAM Fire TV Stick.
 */
object AppHttpClient {
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
