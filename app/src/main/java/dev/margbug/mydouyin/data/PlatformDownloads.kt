package dev.margbug.mydouyin.data

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.Executor

@OptIn(UnstableApi::class)
internal class PlatformDownloads private constructor(context: Context) {
    private val database = StandaloneDatabaseProvider(context)
    private val cache = SimpleCache(context.filesDir.resolve("offline-video"), NoOpCacheEvictor(), database)
    private val manager = DownloadManager(
        context, database, cache, DefaultHttpDataSource.Factory(), Executor(Runnable::run)
    ).apply {
        maxParallelDownloads = 1
        resumeDownloads()
    }
    val offlineDataSource = CacheDataSource.Factory().setCache(cache)
        .setCacheWriteDataSinkFactory(null)

    fun enqueue(card: PlatformCard, playback: PlatformPlayback): Boolean {
        val id = "${card.source}:${card.id}"
        if (manager.currentDownloads.any { it.request.id == id } || manager.downloadIndex.getDownload(id) != null) {
            return false
        }
        val request = DownloadRequest.Builder(id, Uri.parse(playback.streamUrl))
            .setMimeType(playback.mimeType)
            .setData(Json.encodeToString(PlatformCard.serializer(), card).encodeToByteArray())
            .build()
        manager.addDownload(request)
        return true
    }

    suspend fun list(source: String): List<Download> {
        val active = manager.currentDownloads.associateBy { it.request.id }
        return withContext(Dispatchers.IO) {
            manager.downloadIndex.getDownloads().use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val download = cursor.download
                        if (download.request.id.startsWith("$source:")) {
                            add(active[download.request.id] ?: download)
                        }
                    }
                }.sortedByDescending { it.startTimeMs }
            }
        }
    }

    fun remove(id: String) = manager.removeDownload(id)

    companion object {
        private var instance: PlatformDownloads? = null

        // DownloadManager is created and called on the main looper.
        fun get(context: Context): PlatformDownloads =
            instance ?: PlatformDownloads(context.applicationContext).also { instance = it }

        fun card(download: Download): PlatformCard? = runCatching {
            Json.decodeFromString<PlatformCard>(download.request.data.decodeToString())
        }.getOrNull()
    }
}

internal val PlatformPlayback.mimeType: String?
    get() = when (streamType.lowercase()) {
        "hls" -> "application/x-mpegURL"
        "dash" -> "application/dash+xml"
        else -> null
    }
