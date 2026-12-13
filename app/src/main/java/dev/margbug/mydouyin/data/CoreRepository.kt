package dev.margbug.mydouyin.data

import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

internal class DouyinSearchLoginRequired : IllegalStateException("抖音要求登录后才能搜索")

class CoreRepository {
    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun ready(): CoreState.Ready {
        return when (val s = CoreManager.state.value) {
            is CoreState.Ready -> s
            is CoreState.Error -> throw IllegalStateException(s.message)
            is CoreState.Initializing -> throw IllegalStateException("Go core is still initializing")
        }
    }

    private fun enc(v: String): String = URLEncoder.encode(v, StandardCharsets.UTF_8.name())

    private suspend inline fun <reified T> get(path: String): T = withContext(Dispatchers.IO) {
        val r = ready()
        val req = Request.Builder()
            .url("${r.baseUrl}$path")
            .header("X-Core-Token", r.token)
            .get()
            .build()
        execute(req)
    }

    private suspend inline fun <reified T> post(path: String, bodyJson: String = "{}"): T = withContext(Dispatchers.IO) {
        val r = ready()
        val req = Request.Builder()
            .url("${r.baseUrl}$path")
            .header("X-Core-Token", r.token)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()
        execute(req)
    }

    private suspend inline fun <reified T> delete(path: String): T = withContext(Dispatchers.IO) {
        val r = ready()
        val req = Request.Builder()
            .url("${r.baseUrl}$path")
            .header("X-Core-Token", r.token)
            .delete()
            .build()
        execute(req)
    }

    private inline fun <reified T> execute(req: Request): T {
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    json.decodeFromString<ApiErrorResponse>(raw).error
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP ${resp.code}: $raw"
                throw IllegalStateException(errMsg)
            }
            return json.decodeFromString<T>(raw)
        }
    }

    suspend fun releaseStream(routeId: String) {
        if (routeId.isBlank()) return
        runCatching {
            post<Map<String, Boolean>>("/api/stream/release", """{"routeId":${json.encodeToString(routeId)}}""")
        }
    }

    internal suspend fun dyLiveMessages(webRid: String, roomId: String, visitor: String, cursor: String, extra: String): ByteArray =
        withContext(Dispatchers.IO) {
            val endpoint = ready()
            val path = "/api/dy/live/messages?web_rid=${enc(webRid)}&room_id=${enc(roomId)}&visitor=${enc(visitor)}" +
                "&cursor=${enc(cursor)}&extra=${enc(extra)}"
            val request = Request.Builder().url(endpoint.baseUrl + path).header("X-Core-Token", endpoint.token).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("直播消息连接暂不可用")
                response.body?.bytes() ?: error("直播消息为空")
            }
        }

    // --- Douyin ---
    private val emojiLock = Mutex()
    private var emojiCatalog: Map<String, String>? = null

    internal suspend fun dyEmojiCatalog(): Map<String, String> = emojiLock.withLock {
        emojiCatalog ?: get<Map<String, String>>("/api/dy/emoji").entries.associate { (name, url) ->
            name.trim().removeSurrounding("[", "]").removeSurrounding("【", "】") to url
        }.also { if (it.isNotEmpty()) emojiCatalog = it }
    }

    internal suspend fun dySocial(section: String, cursor: String): DyUserPosts =
        get("/api/dy/social?section=${enc(section)}&cursor=${enc(cursor.ifBlank { "0" })}")

    internal suspend fun dyFollowedLive(): List<DyVideo> =
        get<DyVideoListResponse>("/api/dy/live/following").items

    suspend fun dyFeed(): List<DyVideo> = get<DyVideoListResponse>("/api/dy/feed").items

    suspend fun dyPicks(tab: Int = 0, reset: Boolean = false): DyVideoListResponse =
        get("/api/dy/picks?tab=$tab&reset=${if (reset) 1 else 0}")

    internal suspend fun dyDramaPage(page: Int): List<DyVideo> =
        get<DyVideoListResponse>("/api/dy/picks?tab=300214&page=$page").items

    internal suspend fun dySearch(q: String, cursor: Int, searchId: String): DySearchResponse {
        try {
            return get("/api/dy/search?q=${enc(q)}&cursor=$cursor&searchId=${enc(searchId)}")
        } catch (failure: IllegalStateException) {
            // The same upstream status is handled by MyDouyin's desktop search.
            if (failure.message.orEmpty().contains("status 2483")) throw DouyinSearchLoginRequired()
            throw failure
        }
    }

    suspend fun dyHot(): List<DyHotItem> = get<DyHotResponse>("/api/dy/hot").items

    suspend fun dyVideo(videoId: String): DyVideo =
        get<DyVideoDetailResponse>("/api/dy/video?id=${enc(videoId)}").video

    suspend fun dyPlay(url: String, vod: Boolean = true): StreamPlayResponse =
        post("/api/dy/play", """{"url":${json.encodeToString(url)},"vod":$vod}""")

    suspend fun dyComments(videoId: String, reset: Boolean = false): CommentsResponse =
        get("/api/dy/comments?id=${enc(videoId)}&reset=${if (reset) 1 else 0}")

    internal suspend fun dyCommentPrompt(videoId: String): String =
        get("/api/dy/comments/prompt?id=${enc(videoId)}")

    internal suspend fun dyVideoPanel(section: String, id: String, cursor: String, seen: String): DyUserPosts =
        get("/api/dy/video/panel?section=${enc(section)}&id=${enc(id)}&cursor=${enc(cursor)}&seen=${enc(seen)}")

    suspend fun dyReplies(videoId: String, cid: String, cursor: Int): CommentsResponse =
        get("/api/dy/replies?id=${enc(videoId)}&cid=${enc(cid)}&cursor=$cursor")

    suspend fun dyDanmaku(videoId: String, durationMs: Long, startMs: Long): List<DanmakuItem> =
        get<DanmakuResponse>("/api/dy/danmaku?id=${enc(videoId)}&durationMs=$durationMs&startMs=$startMs").items

    suspend fun dyLiveList(reset: Boolean = false): List<DyVideo> =
        get<DyVideoListResponse>("/api/dy/live/list?reset=${if (reset) 1 else 0}").items

    suspend fun dyLivePlay(
        webRid: String,
        hlsUrl: String = "",
        forceDirect: Boolean = false
    ): DyLivePlayResponse = post(
        "/api/dy/live/play",
        """{"webRid":${json.encodeToString(webRid)},"hlsUrl":${json.encodeToString(hlsUrl)},"forceDirect":$forceDirect}"""
    )

    suspend fun dySelf(): DySelfResponse = get("/api/dy/self")

    internal suspend fun dyShareContacts(): List<DyContact> = get("/api/dy/share/contacts")

    internal suspend fun dyMessages(): List<DyChat> = get("/api/dy/messages")

    internal suspend fun dyNotices(before: Long = 0L): DyNoticePage = get("/api/dy/notices?before=$before")

    internal suspend fun dyUnreadNotices(): Int = get("/api/dy/notices/unread")

    suspend fun dyAuthor(authorId: String): DyUser? =
        get<DySelfResponse>("/api/dy/user?secUid=${enc(authorId)}").user

    suspend fun dyAuthorPosts(authorId: String, cursor: String, own: Boolean, section: String): DyUserPosts =
        get("/api/dy/user/posts?sec_uid=${enc(authorId)}&cursor=${enc(cursor)}&own=$own&section=${enc(section)}")

    suspend fun dyLiveRoom(webRid: String): DyVideo =
        get<DyVideoDetailResponse>("/api/dy/live/room?web_rid=${enc(webRid)}").video

    suspend fun dySaveCookies(cookieString: String): DySelfResponse =
        post("/api/dy/cookies", """{"cookieString":${json.encodeToString(cookieString)}}""")

    // --- Hongguo ---
    suspend fun hgDiscover(channel: String = "", cursor: String = ""): HgDiscoverResponse =
        get("/api/hg/discover?channel=${enc(channel)}&cursor=${enc(cursor)}")

    suspend fun hgRank(content: String = "", board: String = "", cursor: String = ""): HgRankResponse =
        get("/api/hg/rank?content=${enc(content)}&board=${enc(board)}&cursor=${enc(cursor)}")

    suspend fun hgSearch(q: String, cursor: String = ""): HgDiscoverResponse =
        get("/api/hg/search?q=${enc(q)}&cursor=${enc(cursor)}")

    suspend fun hgHot(): HgHotResponse = get("/api/hg/hot")

    suspend fun hgSeries(id: String): HgSeriesDetailResponse =
        get("/api/hg/series?id=${enc(id)}")

    suspend fun hgPlay(episodeId: String, quality: String = ""): StreamPlayResponse =
        post("/api/hg/play", """{"episodeId":${json.encodeToString(episodeId)},"quality":${json.encodeToString(quality)}}""")

    suspend fun hgComments(seriesId: String, episodeId: String = "", cursor: String = ""): CommentsResponse =
        get("/api/hg/comments?seriesId=${enc(seriesId)}&episodeId=${enc(episodeId)}&cursor=${enc(cursor)}")

    suspend fun hgDanmaku(seriesId: String, episodeId: String, startMs: Long = 0, cursor: String = ""): DanmakuResponse =
        get("/api/hg/danmaku?seriesId=${enc(seriesId)}&episodeId=${enc(episodeId)}&startMs=$startMs&cursor=${enc(cursor)}")

    // --- Bilibili ---
    suspend fun biliPartitions(): BiliPartitionsResponse = get("/api/bili/partitions")

    suspend fun biliRecommend(idx: Int = 1): List<BiliVideo> =
        get<BiliVideoListResponse>("/api/bili/recommend?idx=$idx").items

    suspend fun biliRegion(tid: Int, page: Int = 1): BiliVideoListResponse =
        get("/api/bili/region?tid=$tid&page=$page")

    suspend fun biliPopular(page: Int = 1): BiliVideoListResponse =
        get("/api/bili/popular?page=$page")

    suspend fun biliRanking(rid: Int = 0): List<BiliVideo> =
        get<BiliVideoListResponse>("/api/bili/ranking?rid=$rid").items

    suspend fun biliSearch(q: String, page: Int = 1): BiliVideoListResponse =
        get("/api/bili/search?q=${enc(q)}&page=$page")

    suspend fun biliHot(): List<BiliHotWord> = get<BiliHotResponse>("/api/bili/hot").items

    suspend fun biliDetail(bvid: String): BiliDetailResponse =
        get("/api/bili/detail?bvid=${enc(bvid)}")

    suspend fun biliPlay(bvid: String, cid: Long, qn: Int = 80): BiliPlayResponse =
        post("/api/bili/play", """{"bvid":${json.encodeToString(bvid)},"cid":$cid,"qn":$qn}""")

    suspend fun biliDanmaku(cid: Long, durationMs: Long): List<DanmakuItem> =
        get<DanmakuResponse>("/api/bili/danmaku?cid=$cid&durationMs=$durationMs").items

    suspend fun biliComments(aid: Long, offset: String = "", sort: Int = 3): CommentsResponse =
        get("/api/bili/comments?aid=$aid&offset=${enc(offset)}&sort=$sort")

    suspend fun biliReplies(aid: Long, rpid: Long, page: Int = 1): CommentsResponse =
        get("/api/bili/replies?aid=$aid&rpid=$rpid&page=$page")

    suspend fun biliAuthStatus(): BiliAuthStatusResponse = get("/api/bili/auth/status")

    suspend fun biliAuthQr(): BiliQrResponse = post("/api/bili/auth/qr")

    suspend fun biliAuthPoll(key: String): BiliQrPollResponse =
        get("/api/bili/auth/poll?key=${enc(key)}")

    suspend fun biliLogout() {
        post<Map<String, Boolean>>("/api/bili/auth/logout")
    }

    suspend fun biliInteract(action: String, video: BiliVideo, enabled: Boolean = true): BiliInteractResponse =
        post("/api/bili/interact",
            """{"action":${json.encodeToString(action)},"bvid":${json.encodeToString(video.bvid)},"aid":${video.aid},"like":$enabled}""")

    suspend fun biliLiveRecommend(page: Int = 1): BiliLiveListResponse =
        get("/api/bili/live/recommend?page=$page")

    suspend fun biliLivePlay(roomId: Long, qn: Int = 0): BiliLivePlayResponse =
        post("/api/bili/live/play", """{"roomId":$roomId,"qn":$qn}""")

    // --- Hub ---
    suspend fun hubHistory(): List<HubHistoryItem> =
        get<HubHistoryResponse>("/api/hub/history").items

    suspend fun saveHistory(item: HubHistoryItem) {
        runCatching {
            post<Map<String, Boolean>>("/api/hub/history", json.encodeToString(item))
        }
    }

    suspend fun clearHistory() {
        delete<Map<String, Boolean>>("/api/hub/history")
    }

    suspend fun hubSearch(q: String, sources: String = "douyin,hongguo,bili"): HubSearchResponse =
        get("/api/hub/search?q=${enc(q)}&sources=${enc(sources)}")
}
