package dev.margbug.mydouyin.data

import android.content.Context
import dev.margbug.mydouyin.core.PlatformWebBridge
import dev.margbug.mydouyin.tv.core.CoreBridge
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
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
    val extra: JsonObject = JsonObject(emptyMap()),
    val authorId: String = "",
    val progressSec: Long = 0,
    val badge: String = "",
    val durationSec: Long = 0
)

@Serializable
data class PlatformChannel(val id: String, val title: String, val kind: String = "")

@Serializable
data class PlatformShelf(
    val title: String = "",
    val items: List<PlatformCard> = emptyList(),
    val id: String = "",
    val cursor: String = "",
    val hasMore: Boolean = false
)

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
data class PlatformDetail(
    val description: String = "",
    val routes: List<PlatformRoute> = emptyList(),
    val card: PlatformCard? = null,
    val related: List<PlatformCard> = emptyList(),
    val resumePositionSec: Long = 0,
    val resumeEpisodeIndex: Int = 0,
    val followed: Boolean = false
)

@Serializable
data class PlatformComment(
    val id: String,
    val author: String = "",
    val avatar: String = "",
    val text: String = "",
    val timeText: String = "",
    val likeCount: Long = 0,
    val replyCount: Long = 0,
    @Transient val pageCursor: String = ""
)

@Serializable
data class PlatformComments(
    val items: List<PlatformComment> = emptyList(),
    val nextCursor: String = "",
    val hasMore: Boolean = false
)

@Serializable
data class PlatformQuality(val id: String, val label: String, val active: Boolean = false)

@Serializable
data class PlatformSubtitle(val id: String, val label: String, val lang: String = "", val url: String, val format: String = "")

@Serializable
data class PlatformActions(
    val liked: Boolean = false,
    val collected: Boolean = false,
    val followed: Boolean = false,
    val likeCount: Long = 0,
    val commentCount: Long = 0
)

@Serializable
data class PlatformPlayback(
    val streamUrl: String,
    val streamType: String = "",
    val durationSec: Double = 0.0,
    val resumePositionSec: Double = 0.0,
    val headers: Map<String, String> = emptyMap(),
    val sessionId: String = "",
    val isLive: Boolean = false,
    val subtitle: String = "",
    val qualities: List<PlatformQuality> = emptyList(),
    val subtitles: List<PlatformSubtitle> = emptyList(),
    val actions: PlatformActions = PlatformActions()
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
    val extra: JsonObject,
    val quality: String = ""
)

@Serializable
private data class PlatformHistory(val items: List<PlatformCard> = emptyList())

@Serializable
private data class PlatformProgress(
    val sessionId: String,
    val source: String,
    val id: String,
    val positionSec: Long,
    val durationSec: Long,
    val finished: Boolean,
    val card: PlatformCard
)

@Serializable
private data class PlatformInteraction(
    val source: String, val id: String, val authorId: String, val action: String, val on: Boolean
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

internal enum class TikTokRegion(val displayName: String, val language: String) {
    US("美国", "en"),
    JP("日本", "ja-JP"),
    GB("英国", "en"),
    SG("新加坡", "zh-Hans"),
    KR("韩国", "ko-KR"),
    TW("台湾", "zh-Hant");

    companion object {
        fun fromSetting(value: String) = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: US
    }
}

@Serializable
private data class PlatformSettings(val tiktokRegion: String = "US")

internal class PlatformRequestException(val code: String, message: String) : IOException(message)

internal fun Exception.requiresTikTokVerification(): Boolean =
    (this is PlatformRequestException && code == "need_companion" && message.orEmpty().contains("人机验证")) ||
        message.orEmpty().contains("tiktok: verification required", ignoreCase = true) ||
        message.orEmpty().contains("TikTok 要求人机验证")

/** Local client for the upstream Android core API. */
internal class PlatformCore private constructor(context: Context, endpoint: PlatformEndpoint) {
    private val api = endpoint.apiBaseUrl.toHttpUrl()
    private val token = endpoint.token
    private val http = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()
    // A cold WebView load and YouTube's signing can outlast ordinary API requests.
    private val webHttp = http.newBuilder()
        .readTimeout(70, TimeUnit.SECONDS)
        .callTimeout(70, TimeUnit.SECONDS)
        .build()
    private val webBridge = lazy {
        PlatformWebBridge(
            context, http, authorizedRequest(url("native", "bridge")).build(),
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
            tikTokLanguage = { _tikTokRegion.value?.language ?: TikTokRegion.US.language }
        )
    }
    private val settingsLock = Mutex()

    fun imageUrl(card: PlatformCard): String? = imageUrl(card.source, card.cover)

    fun imageUrl(source: String, address: String): String? {
        val cover = address.toHttpUrlOrNull() ?: return null
        if (cover.host == api.host && cover.port == api.port) {
            return cover.newBuilder().setQueryParameter("token", token).build().toString()
        }
        return url("image").addQueryParameter("url", cover.toString())
            .addQueryParameter("source", source)
            .addQueryParameter("token", token).build().toString()
    }

    suspend fun channels(source: String): List<PlatformChannel> =
        get<ChannelResponse>(url("modes", source, "channels")).channels

    suspend fun feed(source: String, channel: String, cursor: String = ""): PlatformFeed =
        get(url("modes", source, "feed").addQueryParameter("channel", channel).addQueryParameter("cursor", cursor),
            webSource = source.takeIf { it == "tiktok" })

    suspend fun search(source: String, query: String): List<PlatformCard> {
        val response = get<SearchResponse>(
            url("search").addQueryParameter("mode", source).addQueryParameter("q", query),
            webSource = source.takeIf { it == "tiktok" }
        )
        val section = response.sections.firstOrNull { it.source == source } ?: return emptyList()
        if (section.error.isNotBlank()) throw IOException(section.error)
        return section.items
    }

    suspend fun detail(card: PlatformCard): PlatformDetail =
        get(url("modes", card.source, "detail")
            .addQueryParameter("id", card.id)
            .addQueryParameter("siteKey", card.extra["siteKey"]?.jsonPrimitive?.content)
            .addQueryParameter("extra", card.extra.toString()),
            webSource = card.source.takeIf { it == "tiktok" })

    suspend fun play(
        card: PlatformCard,
        route: PlatformRoute? = null,
        episode: PlatformEpisode? = null,
        quality: String = ""
    ): PlatformPlayback =
        json.decodeFromString(
            request(
                url("play"),
                json.encodeToString(PlatformPlayRequest(card.source, card.id, route?.id.orEmpty(),
                    episode?.index ?: 0, episode?.id.orEmpty(), card.extra, quality)),
                webSource = card.source.takeIf { it == "youtube" || it == "tiktok" }
            )
        )

    suspend fun comments(card: PlatformCard, cursor: String = ""): PlatformComments =
        get(url("modes", card.source, "comments").addQueryParameter("id", card.id).addQueryParameter("cursor", cursor),
            webSource = card.source.takeIf { it == "tiktok" })

    suspend fun history(source: String): List<PlatformCard> =
        get<PlatformHistory>(url("hub", "history").addQueryParameter("limit", "200"))
            .items.filter { it.source == source }

    suspend fun recordProgress(card: PlatformCard, sessionId: String, positionMs: Long, durationMs: Long) {
        val position = positionMs / 1_000
        val duration = durationMs / 1_000
        val progress = PlatformProgress(sessionId, card.source, card.id, position, duration,
            duration > 0 && position >= duration - 2, card)
        request(url("play", "progress"), json.encodeToString(progress))
    }

    suspend fun interact(card: PlatformCard, action: String, on: Boolean): PlatformActions =
        json.decodeFromString(request(url("play", "interact"),
            json.encodeToString(PlatformInteraction(card.source, card.id, card.authorId, action, on)),
            webSource = card.source.takeIf { it == "tiktok" }))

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
        request(url("auth", "tiktok", "import"), json.encodeToString(cookies), webSource = "tiktok")
    }

    suspend fun tikTokRegion(): TikTokRegion = settingsLock.withLock {
        _tikTokRegion.value ?: TikTokRegion.fromSetting(get<PlatformSettings>(url("settings")).tiktokRegion)
            .also { _tikTokRegion.value = it }
    }

    suspend fun setTikTokRegion(region: TikTokRegion) = settingsLock.withLock {
        if (_tikTokRegion.value != region) {
            val settings = json.decodeFromString<PlatformSettings>(request(url("settings"),
                json.encodeToString(mapOf("tiktokRegion" to region.name)), method = "PUT"))
            val saved = TikTokRegion.fromSetting(settings.tiktokRegion)
            if (saved != region) throw IOException("内核未确认 TikTok 区域设置")
            _tikTokRegion.value = saved
        }
    }

    suspend fun refreshTikTokWebPage() {
        webBridge.value.resetTikTokPage()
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

    private suspend inline fun <reified T> get(url: HttpUrl.Builder, webSource: String? = null): T =
        json.decodeFromString(request(url, webSource = webSource))

    private fun authorizedRequest(url: HttpUrl.Builder): Request.Builder =
        Request.Builder().url(url.build()).header("Authorization", "Bearer $token")

    private suspend fun request(
        url: HttpUrl.Builder,
        body: String? = null,
        webSource: String? = null,
        method: String = if (body == null) "GET" else "POST"
    ): String {
        if (webSource == "tiktok" && _tikTokRegion.value == null) {
            try {
                tikTokRegion()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                // Older cores can still use their default region.
            }
        }
        if (webSource != null) webBridge.value.awaitConnection()
        val request = authorizedRequest(url).method(method, body?.toRequestBody("application/json".toMediaType())).build()
        return suspendCancellableCoroutine { continuation ->
            val call = (if (webSource == null) http else webHttp).newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            val content = it.body?.string().orEmpty()
                            if (!it.isSuccessful) {
                                val error = runCatching {
                                    json.parseToJsonElement(content).jsonObject["error"]?.jsonObject
                                }.getOrNull()
                                throw PlatformRequestException(
                                    error?.get("code")?.jsonPrimitive?.content.orEmpty(),
                                    error?.get("message")?.jsonPrimitive?.content ?: "请求失败（HTTP ${it.code}）"
                                )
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
        private val _tikTokRegion = MutableStateFlow<TikTokRegion?>(null)
        val tikTokRegion = _tikTokRegion.asStateFlow()
        private const val PREFS = "platform_preferences"
        // Each Go c-shared library needs its own JNI thread. Dispatchers.IO can reuse a
        // thread that already entered the Hongguo Go runtime, crashing this core on entry.
        private val coreDispatcher = Executors.newSingleThreadExecutor { task ->
            Thread(task, "platform-core-jni")
        }.asCoroutineDispatcher()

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

        suspend fun get(context: Context): PlatformCore = withContext(coreDispatcher) {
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
                    throw IOException("多源内核未能加载", error)
                }
                val address = endpoint.apiBaseUrl.toHttpUrlOrNull()
                if (endpoint.error.isNotBlank() || address?.host != "127.0.0.1" || endpoint.token.isBlank()) {
                    throw IOException(endpoint.error.ifBlank { "多源内核启动失败" })
                }
                PlatformCore(context.applicationContext, endpoint).also { client = it }
            }
        }
    }
}
