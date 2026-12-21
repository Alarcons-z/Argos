package com.argos.client

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

class App : Application(), ImageLoaderFactory {
    override fun onCreate() { super.onCreate(); Cfg.init(this) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { Api.http }
        .respectCacheHeaders(false)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
        .diskCache {
            DiskCache.Builder().directory(cacheDir.resolve("argos_img"))
                .maxSizeBytes(Cfg.cacheMb * 1024L * 1024L).build()
        }
        .crossfade(true)
        .build()
}
