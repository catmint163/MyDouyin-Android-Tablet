package dev.margbug.mydouyin.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.preload.BasePreloadManager
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.PreloadException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.coroutines.resume
import java.util.UUID

@OptIn(UnstableApi::class)
internal object DouyinPlaybackCache {
    private const val PRELOAD_DURATION_MS = 8_000L
    private const val PRELOAD_BYTE_LIMIT = 1024 * 1024L
    private const val LOAD_CHECK_BYTES = 32 * 1024
    private val processKey = UUID.randomUUID().toString()
    private var cache: SimpleCache? = null

    @Synchronized
    private fun getCache(context: Context): SimpleCache = cache ?: SimpleCache(
        context.cacheDir.resolve("douyin-preload"),
        LeastRecentlyUsedCacheEvictor(16 * PRELOAD_BYTE_LIMIT),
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
        val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(4_000).setReadTimeoutMs(4_000)
        // Keep the previous traffic ceiling even when 8 seconds would require more data.
        // Throw at the cap instead of returning EOF, so the cache never stores a truncated media length.
        var remaining = PRELOAD_BYTE_LIMIT
        val boundedUpstream = DataSource.Factory {
            val source = http.createDataSource()
            object : DataSource by source {
                override fun open(dataSpec: DataSpec): Long {
                    // Only prefetch the prefix. Seeking to MP4 metadata at the end could
                    // trigger an expensive HTTP skip on a server that ignores Range.
                    if (remaining == 0L || dataSpec.position != 0L) {
                        throw IOException("Outside the Douyin preload prefix")
                    }
                    val unknown = C.LENGTH_UNSET.toLong()
                    val length = if (dataSpec.length == unknown) remaining else minOf(dataSpec.length, remaining)
                    source.open(dataSpec.buildUpon().setLength(length).build())
                    // Do not report our capped range as the file's total length.
                    return unknown
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (length == 0) return 0
                    if (remaining == 0L) throw IOException("Douyin preload budget reached")
                    val count = source.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
                    if (count > 0) remaining -= count
                    return count
                }
            }
        }
        val cacheSources = cacheFactory(context, boundedUpstream)
        val preloadSources = DataSource.Factory {
            val source = cacheSources.createDataSource()
            object : DataSource by source {
                override fun open(dataSpec: DataSpec): Long = source.open(
                    // Progressive reads normally skip writing unknown-length requests.
                    // This one is explicitly bounded upstream and safe to cache.
                    dataSpec.buildUpon()
                        .setFlags(dataSpec.flags and DataSpec.FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN.inv())
                        .build()
                )
            }
        }
        val factory = ProgressiveMediaSource.Factory(preloadSources)
            .setContinueLoadingCheckIntervalBytes(LOAD_CHECK_BYTES)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0))
        val manager = DefaultPreloadManager.Builder(context.applicationContext) {
            DefaultPreloadManager.Status(
                DefaultPreloadManager.Status.STAGE_LOADED_FOR_DURATION_MS, PRELOAD_DURATION_MS
            )
        }.setMediaSourceFactory(factory).build()
        try {
            withTimeoutOrNull(8_000L) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    manager.addListener(object : BasePreloadManager.Listener {
                        override fun onCompleted(mediaItem: MediaItem) {
                            if (continuation.isActive) continuation.resume(Unit)
                        }

                        override fun onError(exception: PreloadException) {
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                    })
                    manager.add(MediaItem.fromUri(uri), 0)
                    manager.invalidate()
                }
            }
        } finally {
            manager.release()
        }
    }
}
