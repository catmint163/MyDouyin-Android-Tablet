package dev.margbug.mydouyin.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(UnstableApi::class)
internal object DouyinPlaybackCache {
    private const val PRELOAD_BYTES = 1024 * 1024L
    private val processKey = UUID.randomUUID().toString()
    private var cache: SimpleCache? = null

    @Synchronized
    private fun getCache(context: Context): SimpleCache = cache ?: SimpleCache(
        context.cacheDir.resolve("douyin-preload"),
        LeastRecentlyUsedCacheEvictor(16 * PRELOAD_BYTES),
        StandaloneDatabaseProvider(context)
    ).also { cache = it }

    private fun cacheFactory(context: Context, upstream: DataSource.Factory) =
        CacheDataSource.Factory()
            .setCache(getCache(context.applicationContext))
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory { spec -> "$processKey:${spec.key ?: spec.uri}" }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    // Only the preloader writes data. Playback uses the cached prefix and streams the rest.
    fun playbackFactory(context: Context): DataSource.Factory {
        val upstream = DefaultDataSource.Factory(context)
        return DataSource.Factory {
            runCatching { cacheFactory(context, upstream).setCacheWriteDataSinkFactory(null).createDataSource() }
                .getOrElse { upstream.createDataSource() }
        }
    }

    suspend fun preload(context: Context, url: String) {
        val uri = Uri.parse(url)
        if (uri.lastPathSegment != "media.mp4") return
        withContext(Dispatchers.IO) {
            val upstream = DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(4_000)
                .setReadTimeoutMs(4_000)
            val source = cacheFactory(context, upstream).createDataSource()
            val prefix = DataSpec.Builder().setUri(uri).setLength(PRELOAD_BYTES).build()
            val writer = CacheWriter(source, prefix, null, null)
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { writer.cancel() }
                continuation.resumeWith(runCatching { writer.cache() })
            }
        }
    }
}
