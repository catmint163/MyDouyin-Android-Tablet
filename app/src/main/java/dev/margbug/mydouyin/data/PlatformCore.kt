package dev.margbug.mydouyin.data

import android.content.Context
import dev.margbug.mydouyin.tv.core.CoreBridge
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

@Serializable
data class PlatformCard(
    val source: String,
    val id: String,
    val title: String = "",
    val author: String = "",
    val subtitle: String = "",
    val cover: String = "",
    val aspect: String = "",
    val isLive: Boolean = false,
    val extra: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class PlatformChannel(val id: String, val title: String, val kind: String = "")

@Serializable
data class PlatformShelf(val title: String = "", val items: List<PlatformCard> = emptyList())

@Serializable
data class PlatformFeed(
    val hero: PlatformCard? = null,
    val shelves: List<PlatformShelf> = emptyList(),
    val items: List<PlatformCard> = emptyList(),
    val nextCursor: String = "",
    val hasMore: Boolean = false
)

@Serializable
data class PlatformAuth(val signedIn: Boolean = false, val account: String = "", val canQr: Boolean = false)

@Serializable
private data class PlatformAuthStatus(val modes: Map<String, PlatformAuth> = emptyMap())

@Serializable
data class PlatformAuthCode(
    val sessionId: String,
    val qrUrl: String = "",
    val userCode: String = "",
    val verificationUrl: String = "",
    val expiresInSec: Int = 0,
    val hint: String = ""
)

@Serializable
data class PlatformAuthPoll(val status: String, val account: String = "", val message: String = "")

@Serializable
data class PlatformEpisode(val index: Int, val id: String = "", val title: String = "")

@Serializable
data class PlatformRoute(val id: String, val name: String = "", val episodes: List<PlatformEpisode> = emptyList())

@Serializable
data class PlatformDetail(val description: String = "", val routes: List<PlatformRoute> = emptyList())

@Serializable
data class PlatformPlayback(
    val streamUrl: String,
    val streamType: String = "",
    val durationSec: Double = 0.0,
    val resumePositionSec: Double = 0.0,
    val headers: Map<String, String> = emptyMap()
)

@Serializable
private data class PlatformEndpoint(val apiBaseUrl: String = "", val token: String = "", val error: String = "")

@Serializable
private data class ChannelResponse(val channels: List<PlatformChannel> = emptyList())

@Serializable
private data class SearchResponse(val sections: List<PlatformSearchSection> = emptyList())

@Serializable
private data class PlatformSearchSection(
    val source: String,
    val items: List<PlatformCard> = emptyList(),
    val error: String = ""
)

@Serializable
private data class PlatformPlayRequest(
    val source: String,
    val id: String,
    val routeId: String,
    val episodeIndex: Int,
    val episodeId: String,
    val extra: JsonObject
)

@Serializable
internal data class PlatformSubscription(val id: String, val name: String = "")

@Serializable
private data class PlatformSubscriptions(
    val subscriptions: List<PlatformSubscription> = emptyList(),
    val activeSubId: String = ""
)

@Serializable
internal data class PlatformLoginCookie(val name: String, val value: String)

/** Local client for MyDouyin v0.2.80's Android core API. */
internal class PlatformCore private constructor(endpoint: PlatformEndpoint) {
    private val api = endpoint.apiBaseUrl.toHttpUrl()
    private val token = endpoint.token
    private val http = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    fun imageUrl(card: PlatformCard): String? {
        val cover = card.cover.toHttpUrlOrNull() ?: return null
        if (cover.host == api.host && cover.port == api.port) {
            return cover.newBuilder().setQueryParameter("token", token).build().toString()
        }
        return url("image").addQueryParameter("url", cover.toString())
            .addQueryParameter("source", card.source)
            .addQueryParameter("token", token).build().toString()
    }

    suspend fun channels(source: String): List<PlatformChannel> =
        get<ChannelResponse>(url("modes", source, "channels")).channels

    suspend fun feed(source: String, channel: String, cursor: String = ""): PlatformFeed =
        get(url("modes", source, "feed").addQueryParameter("channel", channel).addQueryParameter("cursor", cursor))

    suspend fun search(source: String, query: String): List<PlatformCard> {
        val response = get<SearchResponse>(url("search").addQueryParameter("mode", source).addQueryParameter("q", query))
        val section = response.sections.firstOrNull { it.source == source } ?: return emptyList()
        if (section.error.isNotBlank()) throw IOException(section.error)
        return section.items
    }

    suspend fun detail(card: PlatformCard): PlatformDetail =
        get(url("modes", card.source, "detail")
            .addQueryParameter("id", card.id)
            .addQueryParameter("siteKey", card.extra["siteKey"]?.jsonPrimitive?.content)
            .addQueryParameter("extra", card.extra.toString()))

    suspend fun play(card: PlatformCard, route: PlatformRoute?, episode: PlatformEpisode?): PlatformPlayback =
        json.decodeFromString(
            request(
                url("play"),
                json.encodeToString(PlatformPlayRequest(card.source, card.id, route?.id.orEmpty(),
                    episode?.index ?: 0, episode?.id.orEmpty(), card.extra))
            )
        )

    suspend fun subscriptions(): Pair<List<PlatformSubscription>, String> {
        val current = get<PlatformSubscriptions>(url("tvbox", "sources"))
        return current.subscriptions to current.activeSubId
    }

    suspend fun addSubscription(name: String, address: String) {
        val parsed = address.toHttpUrlOrNull() ?: throw IOException("请输入有效的 HTTP 或 HTTPS 订阅地址")
        request(url("tvbox", "sources"), json.encodeToString(mapOf("kind" to "sub", "name" to name, "url" to parsed.toString())))
    }

    suspend fun activateSubscription(id: String) {
        request(url("tvbox", "sources", id, "activate"), "{}")
    }

    suspend fun updateProxy(address: String) {
        request(url("native", "proxy"), json.encodeToString(mapOf("proxyUrl" to address)))
    }

    suspend fun importTikTokLogin(cookies: List<PlatformLoginCookie>) {
        request(url("auth", "tiktok", "import"), json.encodeToString(cookies))
    }

    suspend fun auth(source: String): PlatformAuth =
        get<PlatformAuthStatus>(url("auth", "status")).modes[source] ?: PlatformAuth()

    suspend fun startLogin(source: String): PlatformAuthCode =
        json.decodeFromString(request(url("auth", source, "qr", "start"), "{}"))

    suspend fun pollLogin(source: String, session: String): PlatformAuthPoll =
        get(url("auth", source, "qr", "poll").addQueryParameter("sessionId", session))

    suspend fun logout(source: String) {
        request(url("auth", source, "logout"), "{}")
    }

    private fun url(vararg segments: String): HttpUrl.Builder =
        api.newBuilder().addPathSegments("api/v1").apply { segments.forEach { addPathSegment(it) } }

    private suspend inline fun <reified T> get(url: HttpUrl.Builder): T =
        json.decodeFromString(request(url))

    private suspend fun request(url: HttpUrl.Builder, body: String? = null): String {
        val request = Request.Builder().url(url.build()).header("Authorization", "Bearer $token").apply {
            if (body != null) post(body.toRequestBody("application/json".toMediaType()))
        }.build()
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            val content = it.body?.string().orEmpty()
                            if (!it.isSuccessful) {
                                val message = runCatching {
                                    json.parseToJsonElement(content).jsonObject["error"]?.jsonObject
                                        ?.get("message")?.jsonPrimitive?.content
                                }.getOrNull()
                                throw IOException(message ?: "请求失败（HTTP ${it.code}）")
                            }
                            content
                        }
                    }
                    continuation.resumeWith(result)
                }
            })
        }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
        private var client: PlatformCore? = null
        private const val PREFS = "platform_preferences"

        fun proxy(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("overseas_proxy", "").orEmpty()

        suspend fun saveProxy(context: Context, address: String) {
            val proxy = address.trim()
            if (proxy.isNotEmpty()) {
                val parsed = runCatching { java.net.URI(proxy) }.getOrNull()
                require(parsed?.scheme in setOf("http", "https", "socks5") && parsed?.host != null) {
                    "请输入 HTTP、HTTPS 或 SOCKS5 代理地址"
                }
            }
            get(context).updateProxy(proxy)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("overseas_proxy", proxy).apply()
        }

        suspend fun get(context: Context): PlatformCore = withContext(Dispatchers.IO) {
            synchronized(this@Companion) {
                client ?: run {
                    val data = context.filesDir.resolve("platform-core").apply { mkdirs() }
                    val cache = context.cacheDir.resolve("platform-core").apply { mkdirs() }
                    val endpoint = try {
                        json.decodeFromString<PlatformEndpoint>(
                            CoreBridge.startCore(
                                data.path,
                                cache.path,
                                """{"enableRemoteWeb":false,"systemProxy":${json.encodeToString(proxy(context))}}"""
                            )
                        )
                    } catch (error: LinkageError) {
                        throw IOException("七源内核未能加载", error)
                    }
                    val address = endpoint.apiBaseUrl.toHttpUrlOrNull()
                    if (endpoint.error.isNotBlank() || address?.host != "127.0.0.1" || endpoint.token.isBlank()) {
                        throw IOException(endpoint.error.ifBlank { "七源内核启动失败" })
                    }
                    PlatformCore(endpoint).also { client = it }
                }
            }
        }
    }
}
