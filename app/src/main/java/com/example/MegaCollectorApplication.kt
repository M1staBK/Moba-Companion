package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.remote.MlbbDexClient
import com.example.data.remote.MobaMetaRepository
import com.example.data.remote.RateLimitInterceptor
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class MegaCollectorApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // Each server gets its own request queue, paced to stay under its rate limit (see RequestGate).
        // Declared first, before any image or API request goes out.
        MlbbDexClient.declareRequestLimits()
        MobaMetaRepository.declareRequestLimits()
        // The image CDN: up to 6 at once, 30 ms apart, so preloading every picture stays gentle on it too.
        com.example.data.remote.RequestGates.declare("wsrv.nl", com.example.data.remote.RequestPolicy(minIntervalMs = 30L, maxInFlight = 6))
        // Daily background refresh at a fixed time of day (see DailySyncScheduler)
        runCatching { com.example.data.sync.DailySyncScheduler.schedule(this) }
        runCatching { com.example.data.sync.OfflinePack.schedule(this) }
    }

    override fun newImageLoader(): ImageLoader {
        val httpCacheDir = File(cacheDir, "mlbb_http_cache").apply { mkdirs() }
        val coilDiskCacheDir = File(cacheDir, "mlbb_card_art_cache").apply { mkdirs() }

        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 16
        }

        val okHttpClient = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .cache(Cache(httpCacheDir, 150L * 1024L * 1024L))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(RateLimitInterceptor())
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                val existingCacheControl = response.header("Cache-Control")
                if (existingCacheControl.isNullOrBlank() || existingCacheControl.contains("no-store", ignoreCase = true)) {
                    response.newBuilder()
                        .removeHeader("Pragma")
                        .header("Cache-Control", "public, max-age=604800")
                        .build()
                } else {
                    response
                }
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.30)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(coilDiskCacheDir)
                    .maxSizeBytes(220L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowHardware(true)
            .crossfade(100)
            .build()
    }
}
