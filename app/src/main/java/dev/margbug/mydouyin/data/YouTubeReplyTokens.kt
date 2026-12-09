package dev.margbug.mydouyin.data

import android.content.Context
import android.util.LruCache
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The bundled TV core returns top-level comments without their reply continuations.
 * Resolve those continuations from the same public watch endpoint used by the desktop client.
 * Once a token is available, the TV core can page through the replies itself.
 */
internal class YouTubeReplyTokens(context: Context) {
    private val proxyAddress = PlatformCore.proxy(context)
    private val pages = LruCache<Pair<String, String>, Map<String, String>>(8)

    suspend fun find(videoId: String, comment: PlatformComment, pageCursor: String): String =
        withContext(Dispatchers.IO) {
            val key = videoId to pageCursor
            val tokens = pages.get(key) ?: tokensForPage(videoId, pageCursor).also { pages.put(key, it) }
            tokens[comment.id] ?: throw IOException("这条评论的回复暂时无法加载，请稍后重试。")
        }

    private fun tokensForPage(videoId: String, pageCursor: String): Map<String, String> {
        val http = baseHttp.newBuilder().apply {
            val address = proxyAddress.takeIf { it.isNotBlank() }?.let { runCatching { URI(it) }.getOrNull() }
            if (address?.host != null && address.userInfo == null && address.scheme in setOf("http", "socks5")) {
                val socks = address.scheme == "socks5"
                val port = if (address.port > 0) address.port else if (socks) 1080 else 80
                proxy(Proxy(if (socks) Proxy.Type.SOCKS else Proxy.Type.HTTP, InetSocketAddress(address.host, port)))
            }
        }.build()
        val cursor = pageCursor.ifBlank {
            next(http, "videoId", videoId).objects().mapNotNull { it["itemSectionRenderer"] as? JsonObject }
                .firstNotNullOfOrNull { section ->
                    if (section["sectionIdentifier"].text() == "comment-item-section" ||
                        section["targetId"].text() == "comments-section"
                    ) section.continuation() else null
                } ?: throw IOException("当前视频的回复暂时无法加载。")
        }
        val page = next(http, "continuation", cursor)
        val entities = page.at("frameworkUpdates", "entityBatchUpdate", "mutations").objects()
            .mapNotNull { mutation ->
                val key = mutation["entityKey"].text() ?: return@mapNotNull null
                val id = mutation.at("payload", "commentEntityPayload", "properties", "commentId").text()
                key to (id ?: key)
            }.toMap()
        return page.objects().mapNotNull { it["commentThreadRenderer"] as? JsonObject }.mapNotNull { thread ->
            val key = thread.at("commentViewModel", "commentViewModel", "commentKey").text()
            val id = if (key == null) thread.at("comment", "commentRenderer", "commentId").text()
                else entities[key] ?: key
            val token = thread.at("replies", "commentRepliesRenderer", "contents").continuation()
            if (id == null || token == null) null else id to token
        }.toMap()
    }

    private fun next(http: OkHttpClient, key: String, value: String): JsonElement {
        val body = buildJsonObject {
            put(key, value)
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", "zh-CN")
                    put("gl", "US")
                }
            }
        }
        val request = Request.Builder().url("$ORIGIN/youtubei/v1/next?prettyPrint=false")
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("YouTube 回复请求失败（HTTP ${response.code}）。")
            Json.parseToJsonElement(response.body?.string().orEmpty())
        }
    }

    private fun JsonElement?.at(vararg keys: String): JsonElement? =
        keys.fold(this) { node, key -> (node as? JsonObject)?.get(key) }

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

    private fun JsonElement?.objects(): Sequence<JsonObject> = sequence {
        when (this@objects) {
            is JsonObject -> {
                yield(this@objects)
                for (value in values) yieldAll(value.objects())
            }
            is JsonArray -> for (value in this@objects) yieldAll(value.objects())
            else -> Unit
        }
    }

    private fun JsonElement?.continuation(): String? = objects().firstNotNullOfOrNull {
        it.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").text()
    }

    private companion object {
        const val ORIGIN = "https://www.youtube.com"
        const val CLIENT_VERSION = "2.20261125.00.00"
        val baseHttp = OkHttpClient.Builder().followRedirects(false).callTimeout(16, TimeUnit.SECONDS).build()
    }
}
