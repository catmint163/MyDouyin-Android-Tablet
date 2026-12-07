package dev.margbug.mydouyin.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ApiErrorResponse(
    val error: String = ""
)

@Serializable
data class StreamPlayResponse(
    val routeId: String = "",
    val proxyUrl: String = "",
    val durationMs: Long = 0,
    val quality: String = "",
    val qualities: List<String> = emptyList(),
    val encrypted: Boolean = false
)

@Serializable
data class DanmakuItem(
    val id: String = "",
    val atMs: Long = 0,
    val mode: Int = 1,
    val color: Long = 0xFFFFFF,
    val text: String = ""
)

@Serializable
data class DanmakuResponse(
    val items: List<DanmakuItem> = emptyList(),
    val cursor: String = "",
    val hasMore: Boolean = false,
    val total: Int = 0
)

@Serializable
data class UnifiedComment(
    val id: String = "",
    val rpid: Long = 0,
    val author: String = "",
    val authorId: String = "",
    val avatar: String = "",
    val text: String = "",
    val place: String = "",
    val replyTo: String = "",
    val score: String = "",
    val likes: Long = 0,
    val liked: Boolean = false,
    val replies: Long = 0,
    val createdAt: Long = 0,
    val level: Int = 0,
    val vip: Boolean = false,
    val pinned: Boolean = false,
    val pics: List<String> = emptyList()
)

@Serializable
data class CommentsResponse(
    val items: List<UnifiedComment> = emptyList(),
    val nextOffset: String = "",
    val cursor: String = "",
    val hasMore: Boolean = false,
    val total: Long = 0,
    val guestLimited: Boolean = false
)

// --- Douyin ---

@Serializable
data class DyPhoto(
    val url: String = "",
    val fallbackUrl: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val liveVideoUrl: String = ""
)

@Serializable
data class DyAlbum(
    val photos: List<DyPhoto> = emptyList(),
    val musicUrl: String = "",
    val musicTitle: String = ""
)

@Serializable
data class DyLiveInfo(
    val roomId: String = "",
    val webRid: String = "",
    val hls: String = "",
    val defaultQuality: String = "",
    val viewers: String = ""
)

@Serializable
data class DyQuality(
    val name: String = "",
    val playUrl: String = "",
    val size: Long = 0
)

@Serializable
data class DyVideo(
    val id: String = "",
    val desc: String = "",
    val author: String = "",
    val authorId: String = "",
    val authorUid: String = "",
    val mixId: String = "",
    val mixName: String = "",
    val commentPrompt: String = "",
    val playUrl: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    val likes: Int = 0,
    val comments: Int = 0,
    val collects: Int = 0,
    val shares: Int = 0,
    val recommended: Boolean = false,
    val cover: String = "",
    val poster: String = "",
    val wideCover: String = "",
    val avatar: String = "",
    val createdAt: Long = 0,
    val isAlbum: Boolean = false,
    val album: DyAlbum? = null,
    val isLive: Boolean = false,
    val live: DyLiveInfo? = null,
    val qualities: List<DyQuality> = emptyList()
)

@Serializable
data class DyTab(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
data class DyVideoListResponse(
    val items: List<DyVideo> = emptyList(),
    val tabs: List<DyTab> = emptyList()
)

@Serializable
internal data class DyContact(
    val id: String = "",
    val name: String = "",
    val avatar: String = "",
    val group: Boolean = false
)

@Serializable
internal data class DyMessage(
    val id: ULong = 0uL,
    val senderName: String = "",
    val mine: Boolean = false,
    val tip: Boolean = false,
    val text: String = "",
    val videoId: String = "",
    val image: String = "",
    val createdAt: Long = 0L
)

@Serializable
internal data class DyChat(val id: String, val peer: DyContact, val messages: List<DyMessage>)

@Serializable
internal data class DyNotice(
    val user: DyContact,
    val action: String,
    val text: String = "",
    val videoId: String = "",
    val createdAt: Long = 0L
)

@Serializable
internal data class DyNoticePage(val items: List<DyNotice> = emptyList(), val cursor: Long = 0L)

@Serializable
internal data class DySearchResponse(
    val items: List<DyVideo> = emptyList(),
    val cursor: Int = 0,
    val searchId: String = "",
    val hasMore: Boolean = false
)

@Serializable
data class DyUserPosts(
    val items: List<DyVideo> = emptyList(),
    val cursor: String = "",
    val hasMore: Boolean = false
)

@Serializable
data class DyVideoDetailResponse(
    val video: DyVideo
)

@Serializable
data class DyHotItem(
    val word: String = "",
    val value: Int = 0
)

@Serializable
data class DyHotResponse(
    val items: List<DyHotItem> = emptyList()
)

@Serializable
data class DyUser(
    val id: String = "",
    val uid: String = "",
    val handle: String = "",
    val name: String = "",
    val signature: String = "",
    val avatar: String = "",
    val following: Int = 0,
    val followers: Int = 0,
    val liked: Int = 0,
    val works: Int = 0
)

@Serializable
data class DySelfResponse(
    val loggedIn: Boolean = false,
    val saved: Boolean = false,
    val error: String = "",
    val user: DyUser? = null
)

@Serializable
data class DyLivePlayResponse(
    val routeId: String = "",
    val proxyUrl: String = "",
    val video: DyVideo? = null
)

// --- Hongguo ---

@Serializable
data class HgSeries(
    val id: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val abstract: String = "",
    val score: String = "",
    val category: String = "",
    val statusText: String = "",
    val displayStatus: String = "",
    val episodeCount: Int = 0,
    val finished: Boolean = false,
    val actors: List<String> = emptyList(),
    val tags: List<String> = emptyList()
)

@Serializable
data class HgDiscoverResponse(
    val items: List<HgSeries> = emptyList(),
    val cursor: String = "",
    val hasMore: Boolean = false
)

@Serializable
data class HgRankItem(
    val position: Int = 0,
    val seriesId: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val score: String = "",
    val actor: String = "",
    val intro: String = "",
    val episodeCount: Int = 0
)

@Serializable
data class HgRankBoard(
    val id: String = "",
    val name: String = "",
    val selected: Boolean = false
)

@Serializable
data class HgRankContent(
    val id: String = "",
    val name: String = "",
    val selected: Boolean = false,
    val boards: List<HgRankBoard> = emptyList()
)

@Serializable
data class HgRankResponse(
    val contents: List<HgRankContent> = emptyList(),
    val content: String = "",
    val board: String = "",
    val cursor: String = "",
    val hasMore: Boolean = false,
    val items: List<HgRankItem> = emptyList()
)

@Serializable
data class HgEpisode(
    val id: String = "",
    val index: Int = 0,
    val title: String = "",
    val durationMs: Long = 0,
    val coverUrl: String = ""
)

@Serializable
data class HgSeriesDetailResponse(
    val series: HgSeries,
    val episodes: List<HgEpisode> = emptyList(),
    val recommends: List<HgSeries> = emptyList()
)

@Serializable
data class HgHotItem(
    val word: String = "",
    val seriesId: String = "",
    val score: String = ""
)

@Serializable
data class HgHotBoard(
    val name: String = "",
    val items: List<HgHotItem> = emptyList()
)

@Serializable
data class HgHotResponse(
    val guesses: List<String> = emptyList(),
    val boards: List<HgHotBoard> = emptyList()
)

// --- Bilibili ---

@Serializable
data class BiliPartition(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
data class BiliPartitionsResponse(
    val home: List<BiliPartition> = emptyList(),
    val rank: List<BiliPartition> = emptyList()
)

@Serializable
data class BiliVideo(
    val aid: Long = 0,
    val bvid: String = "",
    val cid: Long = 0,
    val title: String = "",
    val cover: String = "",
    val durationMs: Long = 0,
    val pubDate: Long = 0,
    val pubText: String = "",
    val author: String = "",
    val authorMid: Long = 0,
    val avatar: String = "",
    val view: Long = 0,
    val danmaku: Long = 0,
    val reply: Long = 0,
    val like: Long = 0,
    val coin: Long = 0,
    val favorite: Long = 0,
    val share: Long = 0,
    val desc: String = "",
    val tname: String = "",
    val rcmdReason: String = ""
)

@Serializable
data class BiliVideoListResponse(
    val items: List<BiliVideo> = emptyList(),
    val hasMore: Boolean = false
)

@Serializable
data class BiliHotWord(
    val keyword: String = "",
    val showName: String = ""
)

@Serializable
data class BiliHotResponse(
    val items: List<BiliHotWord> = emptyList()
)

@Serializable
data class BiliPage(
    val cid: Long = 0,
    val index: Int = 0,
    val part: String = "",
    val durationMs: Long = 0
)

@Serializable
data class BiliSeasonEpisode(
    val aid: Long = 0,
    val bvid: String = "",
    val cid: Long = 0,
    val title: String = "",
    val cover: String = "",
    val durationMs: Long = 0
)

@Serializable
data class BiliSeason(
    val id: Long = 0,
    val title: String = "",
    val episodes: List<BiliSeasonEpisode> = emptyList()
)

@Serializable
data class BiliRelation(
    val liked: Boolean = false,
    val coins: Int = 0,
    val favorited: Boolean = false,
    val watchLater: Boolean? = null
)

@Serializable
data class BiliDetailResponse(
    val video: BiliVideo,
    val pages: List<BiliPage> = emptyList(),
    val season: BiliSeason? = null,
    val related: List<BiliVideo> = emptyList(),
    val relation: BiliRelation = BiliRelation()
)

@Serializable
data class BiliQualityOption(
    val qn: Int = 0,
    val label: String = "",
    val needLogin: Boolean = false,
    val needVip: Boolean = false
)

@Serializable
data class BiliPlayResponse(
    val routeId: String = "",
    val proxyUrl: String = "",
    val quality: Int = 0,
    val qualityLabel: String = "",
    val acceptQualities: List<BiliQualityOption> = emptyList(),
    val durationMs: Long = 0
)

@Serializable
data class BiliAccount(
    val mid: Long = 0,
    val name: String = "",
    val avatar: String = "",
    val level: Int = 0,
    val vipType: Int = 0,
    val vipLabel: String = "",
    val coins: Double = 0.0
)

@Serializable
data class BiliAuthStatusResponse(
    val loggedIn: Boolean = false,
    val account: BiliAccount = BiliAccount()
)

@Serializable
data class BiliQrResponse(
    val url: String = "",
    val key: String = "",
    val qrPngBase64: String = ""
)

@Serializable
data class BiliQrPollResponse(
    val status: String = "",
    val message: String = "",
    val account: BiliAccount = BiliAccount()
)

@Serializable
data class BiliInteractResponse(
    val ok: Boolean = false,
    val relation: BiliRelation = BiliRelation()
)

@Serializable
data class BiliLiveRoom(
    val roomId: Long = 0,
    val uid: Long = 0,
    val title: String = "",
    val uname: String = "",
    val face: String = "",
    val cover: String = "",
    val areaName: String = "",
    val online: Long = 0
)

@Serializable
data class BiliLiveListResponse(
    val items: List<BiliLiveRoom> = emptyList(),
    val hasMore: Boolean = false
)

@Serializable
data class BiliLivePlayResponse(
    val routeId: String = "",
    val proxyUrl: String = "",
    val roomId: Long = 0,
    val title: String = "",
    val uname: String = "",
    val face: String = "",
    val online: Long = 0,
    val quality: Int = 0,
    val qualityLabel: String = ""
)

// --- Hub ---

@Serializable
data class HubHistoryItem(
    val src: String = "",
    val id: String = "",
    val ep: Int = 0,
    val epId: String = "",
    val cid: Long = 0,
    val title: String = "",
    val author: String = "",
    val cover: String = "",
    val durMs: Long = 0,
    val posMs: Long = 0,
    val at: Long = 0
)

@Serializable
data class HubHistoryResponse(
    val items: List<HubHistoryItem> = emptyList()
)

@Serializable
data class HubSearchResponse(
    val douyin: List<DyVideo> = emptyList(),
    val hongguo: List<HgSeries> = emptyList(),
    val bili: List<BiliVideo> = emptyList(),
    val errors: Map<String, String> = emptyMap()
)
