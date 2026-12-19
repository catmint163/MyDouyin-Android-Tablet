package dev.margbug.mydouyin.ui.state

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.margbug.mydouyin.data.model.BiliLiveRoom
import dev.margbug.mydouyin.data.model.BiliPartition
import dev.margbug.mydouyin.data.model.BiliVideo
import dev.margbug.mydouyin.data.model.DyTab
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.data.model.HgHotResponse
import dev.margbug.mydouyin.data.model.HgRankContent
import dev.margbug.mydouyin.data.model.HgRankItem
import dev.margbug.mydouyin.data.model.HgSeries
import dev.margbug.mydouyin.data.model.HgSeriesDetailResponse
import dev.margbug.mydouyin.data.model.HubHistoryItem

enum class DouyinSubTab(val label: String) {
    RECOMMEND("推荐"),
    PICKS("精选"),
    FOLLOWING("关注"),
    FRIENDS("朋友"),
    LIVE("直播"),
    DRAMA("短剧")
}

@Stable
class DouyinSectionState {
    var items by mutableStateOf<List<DyVideo>>(emptyList())
    var liveRooms by mutableStateOf<List<DyVideo>>(emptyList())
    var cursor by mutableStateOf("")
    var hasMore by mutableStateOf(false)
    var initialized by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var revision by mutableIntStateOf(0)
    val grid = LazyGridState()

    fun refresh() {
        initialized = false
        revision++
    }
}

enum class HgTab(val label: String) {
    DISCOVER("推荐"),
    RANK("排行榜"),
    SEARCH("搜短剧")
}

enum class BiliSubTab(val label: String) {
    RECOMMEND("推荐"),
    REGION("分区"),
    POPULAR("热门"),
    RANK("排行"),
    LIVE("直播")
}

@Stable
internal class DouyinFeedState {
    var videos by mutableStateOf<List<DyVideo>>(emptyList())
    var pageIndex by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)
    var excludedIds: Set<String> = emptySet()
    var liveFilterApplied = false
    val savedPositions = mutableMapOf<String, Long>()
}

// The recommendation and its playback positions survive Activity recreation within the process.
private val processDouyinFeed = DouyinFeedState()

@Stable
class DouyinSessionState {
    internal val feed = processDouyinFeed
    var autoNext by mutableStateOf(false)
    var lastRefreshSignal by mutableIntStateOf(0)
    var activeTab by mutableStateOf(DouyinSubTab.RECOMMEND)
    var feedLoading by mutableStateOf(false)

    var picksTabs by mutableStateOf<List<DyTab>>(emptyList())
    var selectedPicksTab by mutableIntStateOf(0)
    var loadedPicksTab by mutableIntStateOf(-1)
    var picksVideos by mutableStateOf<List<DyVideo>>(emptyList())
    var picksLoading by mutableStateOf(false)
    val picksGridState = LazyGridState()

    var liveRooms by mutableStateOf<List<DyVideo>>(emptyList())
    var liveLoaded by mutableStateOf(false)
    var liveLoading by mutableStateOf(false)
    var liveError by mutableStateOf<String?>(null)
    val liveGridState = LazyGridState()
    var sectionAccount by mutableStateOf<String?>(null)
    var following by mutableStateOf(DouyinSectionState())
    var friends by mutableStateOf(DouyinSectionState())
    val drama = DouyinSectionState()

    var selectedGridVideo by mutableStateOf<DyVideo?>(null)
    var activeLiveRoom by mutableStateOf<DyVideo?>(null)
}

@Stable
class HongguoSessionState {
    var lastRefreshSignal by mutableIntStateOf(0)
    var activeTab by mutableStateOf(HgTab.DISCOVER)
    var items by mutableStateOf<List<HgSeries>>(emptyList())
    var discoverPageIndex by mutableIntStateOf(0)
    var discoverLoaded by mutableStateOf(false)
    var cursor by mutableStateOf("")
    var hasMore by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    val discoverGridState = LazyGridState()
    val seriesDetailCache = mutableMapOf<String, HgSeriesDetailResponse>()
    val savedPositions = mutableMapOf<String, Long>()

    var rankContents by mutableStateOf<List<HgRankContent>>(emptyList())
    var rankContentId by mutableStateOf("")
    var rankBoardId by mutableStateOf("")
    var rankItems by mutableStateOf<List<HgRankItem>>(emptyList())
    var rankLoaded by mutableStateOf(false)
    var rankLoading by mutableStateOf(false)
    val rankListState = LazyListState()

    var searchQuery by mutableStateOf("")
    var searchResults by mutableStateOf<List<HgSeries>>(emptyList())
    var hotSearch by mutableStateOf<HgHotResponse?>(null)
    var searchLoading by mutableStateOf(false)
    val searchGridState = LazyGridState()
}

@Stable
class BiliSessionState {
    var lastRefreshSignal by mutableIntStateOf(0)
    var activeTab by mutableStateOf(BiliSubTab.RECOMMEND)
    var homePartitions by mutableStateOf<List<BiliPartition>>(emptyList())
    var rankPartitions by mutableStateOf<List<BiliPartition>>(emptyList())
    var selectedRegionTid by mutableIntStateOf(1005)
    var selectedRankRid by mutableIntStateOf(0)

    var videos by mutableStateOf<List<BiliVideo>>(emptyList())
    var liveRooms by mutableStateOf<List<BiliLiveRoom>>(emptyList())
    var activeLiveRoom by mutableStateOf<BiliLiveRoom?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var page by mutableIntStateOf(1)
    var loadedKey by mutableStateOf("")
    val gridState = LazyGridState()
    val liveGridState = LazyGridState()
}

@Stable
class SearchSessionState {
    var query by mutableStateOf("")
}

@Stable
class HistorySessionState {
    var items by mutableStateOf<List<HubHistoryItem>>(emptyList())
    var loaded by mutableStateOf(false)
    var loading by mutableStateOf(false)
    val listState = LazyListState()
}

@Stable
class AppSessionState {
    val douyin = DouyinSessionState()
    val hongguo = HongguoSessionState()
    val bili = BiliSessionState()
    val search = SearchSessionState()
    val history = HistorySessionState()
}
