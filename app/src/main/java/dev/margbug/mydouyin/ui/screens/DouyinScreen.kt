package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import dev.margbug.mydouyin.ui.components.detectPlaybackTaps
import dev.margbug.mydouyin.ui.components.RegisterFeedPlaybackControls
import dev.margbug.mydouyin.ui.components.PlaybackControlsTimeout
import dev.margbug.mydouyin.ui.components.PlaybackControlsVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.DouyinWebBridge
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DanmakuItem
import dev.margbug.mydouyin.data.model.DyQuality
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.data.model.HubHistoryItem
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.player.DouyinPlaybackCache
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.ui.cupertino.GlassIconButton
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.DouyinSessionState
import dev.margbug.mydouyin.ui.state.DouyinSectionState
import dev.margbug.mydouyin.ui.state.DouyinSubTab
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
private const val DANMAKU_WINDOW_MS = 32_000L
internal val LocalDouyinSpeedChange = compositionLocalOf<(Float) -> Unit> { {} }

private fun enterDouyinPictureInPicture(activity: Activity, width: Int, height: Int) {
    val ratio = if (width <= 0 || height <= 0) Rational(16, 9) else {
        // Android accepts ratios from 1:2.39 to 2.39:1 for regular PiP.
        val aspect = width.toDouble() / height
        when {
            aspect < 100.0 / 239 -> Rational(100, 239)
            aspect > 239.0 / 100 -> Rational(239, 100)
            else -> Rational(width, height)
        }
    }
    val entered = runCatching {
        activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build())
    }.getOrDefault(false)
    if (!entered) activity.toast("系统暂时无法进入画中画")
}

private data class PendingDouyinReply(val request: DouyinReplyRequest, val result: CompletableDeferred<CommentsResponse?>)

@Composable
fun DouyinScreen(
    repo: CoreRepository,
    settings: AppSettings,
    state: DouyinSessionState,
    accountKey: String? = null,
    onLogin: () -> Unit = {},
    refreshSignal: Int = 0,
    isScreenActive: Boolean = true,
    showSubTabs: Boolean = true,
    onFullScreenOverlayChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val tabletLayout = LocalTabletLayout.current
    val inPip = LocalPlatformPictureInPicture.current
    val scope = rememberCoroutineScope()
    val feed = state.feed
    var widescreenActive by remember { mutableStateOf(false) }
    var feedRequest by remember { mutableStateOf<Job?>(null) }
    var feedRequestId by remember { mutableIntStateOf(0) }
    val filterRecommendedLive by rememberUpdatedState(settings.douyinFilterRecommendedLive)

    fun loadMoreFeed(reset: Boolean = false) {
        if (!reset && state.feedLoading) return
        val requestId = ++feedRequestId
        feedRequest?.cancel()
        if (reset) {
            feed.savedPositions.clear()
            feed.videos = emptyList()
            feed.pageIndex = 0
        }
        state.feedLoading = true
        feed.error = null
        feedRequest = scope.launch {
            try {
                if (reset || feed.videos.isEmpty()) {
                    feed.excludedIds = try {
                        repo.hubHistory().asSequence().filter { it.src == "douyin" }
                            .take(100).map { it.id }.toSet()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        feed.excludedIds
                    }
                }
                repeat(3) {
                    val existingIds = feed.videos.mapTo(HashSet()) { it.id }
                    val fresh = repo.dyFeed().filter {
                        (!filterRecommendedLive || !it.isLive) &&
                            it.id !in feed.excludedIds && existingIds.add(it.id)
                    }
                    if (fresh.isNotEmpty()) {
                        feed.videos = feed.videos + fresh
                        return@launch
                    }
                }
                if (feed.videos.isEmpty()) feed.error = "暂时没有新推荐，请重试"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                feed.error = failure.message ?: "推荐视频加载失败"
            } finally {
                if (requestId == feedRequestId) state.feedLoading = false
            }
        }
    }

    fun loadPicks(tab: Int, reset: Boolean) {
        scope.launch {
            state.picksLoading = true
            runCatching { repo.dyPicks(tab, reset = reset) }
                .onSuccess { res ->
                    if (res.tabs.isNotEmpty()) state.picksTabs = res.tabs
                    if (reset) {
                        state.picksVideos = res.items
                        state.loadedPicksTab = tab
                        state.picksGridState.scrollToItem(0)
                    } else {
                        val seen = state.picksVideos.mapTo(HashSet()) { it.id }
                        state.picksVideos = state.picksVideos + res.items.filter { it.id !in seen }
                    }
                }
            state.picksLoading = false
        }
    }

    fun loadLive(reset: Boolean) {
        if (state.liveLoading && !reset) return
        scope.launch {
            state.liveLoading = true
            state.liveError = null
            runCatching { repo.dyLiveList(reset = reset) }
                .onSuccess { list ->
                    if (reset) {
                        state.liveRooms = list
                        state.liveGridState.scrollToItem(0)
                    } else {
                        val seen = state.liveRooms.mapTo(HashSet()) { it.id }
                        state.liveRooms = state.liveRooms + list.filter { it.id !in seen }
                    }
                    state.liveLoaded = true
                }
                .onFailure { state.liveError = liveFailureMessage(it, "直播列表暂时加载失败，请重试") }
            state.liveLoading = false
        }
    }

    LaunchedEffect(state.liveGridState, state.liveRooms.size, state.activeTab) {
        if (state.activeTab == DouyinSubTab.LIVE && state.liveRooms.isNotEmpty()) {
            snapshotFlow { state.liveGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastIdx ->
                    if (lastIdx >= state.liveRooms.size - 4 && !state.liveLoading) {
                        loadLive(reset = false)
                    }
                }
        }
    }

    LaunchedEffect(state.activeTab, isScreenActive, settings.douyinFilterRecommendedLive) {
        if (!isScreenActive || state.activeTab != DouyinSubTab.RECOMMEND) return@LaunchedEffect
        if (feed.liveFilterApplied != filterRecommendedLive) {
            feed.liveFilterApplied = filterRecommendedLive
            feed.error = null
        }
        if (filterRecommendedLive && feed.videos.any { it.isLive }) {
            val keptBeforeCurrent = feed.videos.take(feed.pageIndex).count { !it.isLive }
            val filtered = feed.videos.filterNot { it.isLive }
            feed.pageIndex = keptBeforeCurrent.coerceAtMost(filtered.lastIndex.coerceAtLeast(0))
            feed.videos = filtered
            feed.error = null
        }
        if (feed.videos.isEmpty() && feed.error == null) loadMoreFeed()
    }

    LaunchedEffect(accountKey) {
        if (state.sectionAccount != accountKey) {
            state.sectionAccount = accountKey
            state.following = DouyinSectionState()
            state.friends = DouyinSectionState()
        }
    }

    LaunchedEffect(state.activeTab, state.selectedPicksTab) {
        if (state.activeTab == DouyinSubTab.PICKS &&
            (state.picksVideos.isEmpty() || state.loadedPicksTab != state.selectedPicksTab)
        ) {
            loadPicks(state.selectedPicksTab, reset = true)
        } else if (state.activeTab == DouyinSubTab.LIVE && !state.liveLoaded) {
            loadLive(reset = true)
        }
    }

    LaunchedEffect(refreshSignal) {
        if (refreshSignal > state.lastRefreshSignal) {
            state.lastRefreshSignal = refreshSignal
            when (state.activeTab) {
                DouyinSubTab.RECOMMEND -> loadMoreFeed(reset = true)
                DouyinSubTab.PICKS -> {
                    state.picksVideos = emptyList()
                    loadPicks(state.selectedPicksTab, reset = true)
                }
                DouyinSubTab.LIVE -> {
                    state.liveRooms = emptyList()
                    loadLive(reset = true)
                }
                DouyinSubTab.FOLLOWING -> state.following.refresh()
                DouyinSubTab.FRIENDS -> state.friends.refresh()
                DouyinSubTab.DRAMA -> state.drama.refresh()
            }
        }
    }

    LaunchedEffect(state.selectedGridVideo, state.activeLiveRoom, widescreenActive) {
        onFullScreenOverlayChange(state.selectedGridVideo != null || state.activeLiveRoom != null || widescreenActive)
    }

    DisposableEffect(Unit) {
        onDispose { onFullScreenOverlayChange(false) }
    }

    state.selectedGridVideo?.let { video ->
        DouyinFullScreenSinglePlayer(
            repo = repo,
            settings = settings,
            video = video,
            onClose = { state.selectedGridVideo = null }
        )
        return
    }

    state.activeLiveRoom?.let { room ->
        DouyinLivePlayerOverlay(
            repo = repo,
            room = room,
            onClose = { state.activeLiveRoom = null }
        )
        return
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val gridTopPad by animateDpAsState(
        targetValue = if (showSubTabs) statusTop + 106.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "dyGridTopPad"
    )
    val floatingBottomPad = navBottom + if (tabletLayout) 20.dp else 100.dp

    Box(modifier = modifier.fillMaxSize()) {
        when (state.activeTab) {
            DouyinSubTab.FOLLOWING, DouyinSubTab.FRIENDS, DouyinSubTab.DRAMA -> {
                val tab = state.activeTab
                val section = when (tab) {
                    DouyinSubTab.FOLLOWING -> state.following
                    DouyinSubTab.FRIENDS -> state.friends
                    else -> state.drama
                }
                DouyinSectionPage(
                    repo, tab, section,
                    accountKey = accountKey?.takeIf { state.sectionAccount == it },
                    onLogin = onLogin,
                    onOpen = { item ->
                        if (item.isLive) state.activeLiveRoom = item else state.selectedGridVideo = item
                    },
                    modifier = Modifier.padding(top = gridTopPad),
                    bottomPadding = floatingBottomPad
                )
            }
            DouyinSubTab.RECOMMEND -> {
                DouyinFeedPager(
                    repo = repo,
                    settings = settings,
                    state = state,
                    isScreenActive = isScreenActive,
                    onNeedMore = { loadMoreFeed(reset = false) },
                    onRefresh = { loadMoreFeed(reset = true) },
                    onWidescreenChange = { ws -> widescreenActive = ws }
                )
            }
            DouyinSubTab.PICKS -> {
                Column(modifier = Modifier.fillMaxSize().background(c.background).padding(top = gridTopPad)) {
                    if (state.picksTabs.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            items(state.picksTabs, key = { it.id }) { tab ->
                                val sel = state.selectedPicksTab == tab.id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (sel) c.accent else c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
                                        .clickable {
                                            state.selectedPicksTab = tab.id
                                            state.picksVideos = emptyList()
                                            state.loadedPicksTab = -1
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = tab.name,
                                        color = if (sel) Color.White else c.label,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                    if (state.picksLoading && state.picksVideos.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else {
                        LazyVerticalGrid(
                            state = state.picksGridState,
                            columns = if (tabletLayout) GridCells.Adaptive(180.dp) else GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.picksVideos, key = { it.id }) { item ->
                                if (tabletLayout) {
                                    DesktopMediaCard(
                                        "dy", item.wideCover.ifBlank { item.cover.ifBlank { item.poster } },
                                        item.desc.ifBlank { item.author }, "@${item.author}",
                                        { state.selectedGridVideo = item }
                                    )
                                } else {
                                    DouyinVideoCard(item = item, onClick = { state.selectedGridVideo = item })
                                }
                            }
                            if (state.picksVideos.isNotEmpty()) {
                                item {
                                    Button(
                                        onClick = { loadPicks(state.selectedPicksTab, reset = false) },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = c.cardBackground, contentColor = c.systemBlue),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("加载更多") }
                                }
                            }
                        }
                    }
                }
            }
            DouyinSubTab.LIVE -> {
                Box(modifier = Modifier.fillMaxSize().background(c.background)) {
                    when {
                        state.liveLoading && state.liveRooms.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = c.accent)
                            }
                        }
                        state.liveError != null && state.liveRooms.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.align(Alignment.Center).padding(24.dp)
                            ) {
                                Text(
                                    text = state.liveError ?: "直播列表加载失败",
                                    color = c.secondaryLabel,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(
                                    onClick = { loadLive(reset = true) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                                ) { Text("重试") }
                            }
                        }
                        state.liveRooms.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.align(Alignment.Center).padding(24.dp)
                            ) {
                                Text(
                                    text = "暂无推荐直播间",
                                    color = c.secondaryLabel,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(
                                    onClick = { loadLive(reset = true) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                                ) { Text("刷新直播") }
                            }
                        }
                        else -> {
                            LazyVerticalGrid(
                                state = state.liveGridState,
                                columns = if (tabletLayout) GridCells.Adaptive(180.dp) else GridCells.Fixed(2),
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = gridTopPad, bottom = floatingBottomPad),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(state.liveRooms, key = { it.id }) { room ->
                                    DouyinVideoCard(
                                        item = room,
                                        badge = "LIVE ${room.live?.viewers.orEmpty()}".trim(),
                                        onClick = { state.activeLiveRoom = room }
                                    )
                                }
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                    ) {
                                        if (state.liveLoading) {
                                            CircularProgressIndicator(color = c.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                        } else {
                                            TextButton(onClick = { loadLive(reset = false) }) {
                                                Text("加载更多直播", color = c.systemBlue)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSubTabs && !widescreenActive && !inPip,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 58.dp)
        ) {
            FloatingTabs(
                items = DouyinSubTab.entries,
                selectedIndex = state.activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { state.activeTab = DouyinSubTab.entries[it] },
                modifier = Modifier.width(190.dp)
            )
        }
    }
}

@Composable
private fun DouyinFeedPager(
    repo: CoreRepository,
    settings: AppSettings,
    state: DouyinSessionState,
    isScreenActive: Boolean,
    onNeedMore: () -> Unit,
    onRefresh: () -> Unit,
    onWidescreenChange: (Boolean) -> Unit
) {
    val c = LocalCupertinoColors.current
    val feed = state.feed
    val videos = feed.videos
    if (videos.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            when {
                state.feedLoading -> CircularProgressIndicator(color = c.accent)
                feed.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(feed.error ?: "", color = Color.White, modifier = Modifier.padding(16.dp))
                    Button(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                    ) { Text("重试") }
                }
                else -> Button(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                ) { Text("加载推荐视频") }
            }
        }
        return
    }

    val safeInitPage = feed.pageIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeInitPage, pageCount = { videos.size })
    val controls = remember { PlaybackControlsVisibility() }
    val inPip = LocalPlatformPictureInPicture.current
    RegisterFeedPlaybackControls(controls, isScreenActive)
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    var widescreenMode by remember { mutableStateOf(false) }

    fun setWidescreen(enabled: Boolean) {
        widescreenMode = enabled
        onWidescreenChange(enabled)
        activity?.let { act ->
            act.requestedOrientation = if (enabled) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enabled) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = widescreenMode) {
        setWidescreen(false)
    }

    DisposableEffect(Unit) {
        onDispose {
            if (widescreenMode) {
                onWidescreenChange(false)
                activity?.let { act ->
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(act.window, act.window.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, videos.size, inPip) {
        feed.pageIndex = pagerState.currentPage
        if (!inPip && pagerState.currentPage >= videos.size - 2) {
            onNeedMore()
        }
    }

    LaunchedEffect(feed.pageIndex) {
        if (feed.pageIndex != pagerState.currentPage && feed.pageIndex in videos.indices) {
            pagerState.scrollToPage(feed.pageIndex)
        }
    }

    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = if (inPip) 0 else 1,
        userScrollEnabled = !inPip,
        key = { videos[it].id },
        modifier = Modifier.fillMaxSize()
    ) { page ->
        val vid = videos[page]
        DouyinVideoPage(
            repo = repo,
            settings = settings,
            video = vid,
            isActive = isScreenActive && pagerState.currentPage == page,
            prepareNext = isScreenActive && !inPip && page == pagerState.currentPage + 1,
            feedControls = controls,
            onRefreshFeed = onRefresh,
            autoNext = state.autoNext,
            onAutoNextChanged = { state.autoNext = it },
            savedPositionMs = feed.savedPositions[vid.id] ?: 0L,
            onSavePosition = { ms -> feed.savedPositions[vid.id] = ms },
            onSkipNext = if (page < videos.lastIndex) {
                { scope.launch { pagerState.animateScrollToPage(page + 1) } }
            } else null,
            onSkipPrevious = if (page > 0) {
                { scope.launch { pagerState.animateScrollToPage(page - 1) } }
            } else null,
            externalWidescreenMode = widescreenMode,
            onExternalSetWidescreen = { setWidescreen(it) },
            onOpenLiveRoom = if (vid.isLive) ({
                if (widescreenMode) setWidescreen(false)
                state.activeLiveRoom = it
            }) else null
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DouyinVideoPage(
    repo: CoreRepository,
    settings: AppSettings,
    video: DyVideo,
    isActive: Boolean,
    prepareNext: Boolean = false,
    feedControls: PlaybackControlsVisibility? = null,
    onRefreshFeed: (() -> Unit)? = null,
    autoNext: Boolean = false,
    onAutoNextChanged: (Boolean) -> Unit = {},
    savedPositionMs: Long = 0L,
    onSavePosition: (Long) -> Unit = {},
    onSkipNext: (() -> Unit)? = null,
    onSkipPrevious: (() -> Unit)? = null,
    onWidescreenChange: (Boolean) -> Unit = {},
    externalWidescreenMode: Boolean? = null,
    onExternalSetWidescreen: ((Boolean) -> Unit)? = null,
    onOpenLiveRoom: ((DyVideo) -> Unit)? = null
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val inPip = LocalPlatformPictureInPicture.current
    val portraitPlayer = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val haptic = LocalHapticFeedback.current
    val clock = remember(video.id) { PlaybackClock() }
    val socialScope = rememberCoroutineScope()
    val signedIn = LocalDouyinSignedIn.current
    val login = LocalOpenDouyinLogin.current
    val enqueueDownloads = rememberMediaDownloads()
    var proxyUrl by remember(video.id) { mutableStateOf<String?>(null) }
    var routeId by remember(video.id) { mutableStateOf("") }
    var isPlaying by remember(video.id) { mutableStateOf(true) }
    val speed = settings.douyinPlaybackSpeed.takeIf { it in SPEED_OPTIONS } ?: 1f
    val onSpeedChanged = LocalDouyinSpeedChange.current
    var longPressBoosting by remember(video.id) { mutableStateOf(false) }
    var showSpeedPicker by remember(video.id) { mutableStateOf(false) }
    var showPlaybackOptions by remember(video.id, portraitPlayer) { mutableStateOf(false) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var showLiveChat by remember(video.id) { mutableStateOf(settings.danmakuEnabled) }
    var liveRoomDetails by remember(video.id) { mutableStateOf(video.live) }
    var liveQualities by remember(video.id) { mutableStateOf(video.qualities) }
    var selectedLiveQuality by remember(video.id) { mutableStateOf<DyQuality?>(null) }
    val liveWebRid = liveRoomDetails?.webRid.orEmpty().ifBlank { video.live?.webRid.orEmpty() }
    if (video.isLive) {
        RefreshDouyinLiveRoom(repo, liveWebRid, isActive) { refreshed ->
            refreshed.live?.let { fresh ->
                liveRoomDetails = fresh.copy(viewers = fresh.viewers.ifBlank { liveRoomDetails?.viewers.orEmpty() })
            }
            if (refreshed.qualities.isNotEmpty()) liveQualities = refreshed.qualities
        }
    }
    val danmakuWindows = remember(video.id) { mutableStateMapOf<Long, List<DanmakuItem>>() }
    val danmakuList by remember(danmakuWindows) { derivedStateOf { danmakuWindows.toSortedMap().values.flatten() } }
    var posMs by remember(video.id) { mutableLongStateOf(savedPositionMs) }
    var initialResumeMs by remember(video.id) { mutableLongStateOf(savedPositionMs) }
    var durMs by remember(video.id) { mutableLongStateOf(video.durationMs) }
    var seekToMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var videoWidth by remember(video.id) { mutableIntStateOf(video.width) }
    var videoHeight by remember(video.id) { mutableIntStateOf(video.height) }
    val isManagedWidescreen = externalWidescreenMode != null && onExternalSetWidescreen != null
    var localWidescreenMode by remember(video.id) { mutableStateOf(false) }
    val widescreenMode = externalWidescreenMode ?: localWidescreenMode
    var panelTab by remember(video.id) { mutableStateOf<PanelTab?>(null) }
    val showComments = panelTab != null
    var collectionId by remember(video.id, video.mixId) { mutableStateOf(video.mixId) }
    var collectionName by remember(video.id, video.mixName) { mutableStateOf(video.mixName) }
    var replyVerification by remember(video.id) { mutableStateOf<PendingDouyinReply?>(null) }
    var preferWebReplies by remember(video.id) { mutableStateOf(false) }
    var playError by remember(video.id) { mutableStateOf<String?>(null) }
    var localLiked by remember(video.id) { mutableStateOf(false) }
    val collections = remember(context) { context.getSharedPreferences("local_collections", android.content.Context.MODE_PRIVATE) }
    var localCollected by remember(video.id) { mutableStateOf(collections.getBoolean(video.id, false)) }
    var listenOnly by remember(video.id) { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var showMore by remember(video.id) { mutableStateOf(false) }
    var showShare by remember(video.id) { mutableStateOf(false) }
    var recommended by remember(video.id, video.recommended) { mutableStateOf(video.recommended) }
    var writingFeedback by remember(video.id) { mutableStateOf(false) }
    var showQualities by remember { mutableStateOf(false) }
    val controls = feedControls ?: remember(video.id) { PlaybackControlsVisibility() }
    if (isActive) PlaybackControlsTimeout(
        controls, showSpeedPicker || showPlaybackOptions || showQualities || showMore || showShare || showComments
    )
    val openAuthor = LocalOpenDouyinAuthor.current
    val qualities = remember(video.qualities) {
        video.qualities.filter { it.name.isNotBlank() && it.playUrl.isNotBlank() }.distinctBy { it.name }
    }
    val onQualityChanged = LocalDouyinQualityChange.current
    val selectedQuality = selectDouyinQuality(
        qualities, settings.douyinHighestQuality, settings.douyinPreferredResolution
    )
    val requestedUrl = if (video.isLive) selectedLiveQuality?.playUrl ?: video.playUrl
        else qualities.getOrNull(selectedQuality - 1)?.playUrl ?: video.playUrl
    var loadedUrl by remember(video.id) { mutableStateOf<String?>(null) }
    var historyRecorded by remember(video.id) { mutableStateOf(false) }
    var preloadFailed by remember(video.id, requestedUrl) { mutableStateOf(false) }
    var preloadedUrl by remember(video.id) { mutableStateOf<String?>(null) }
    val latestIsActive by rememberUpdatedState(isActive)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val canPreload = prepareNext && lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        !video.isLive && !video.isAlbum
    val tabletPlayer = LocalTabletLayout.current && !widescreenMode
    val enterPip: (() -> Unit)? = activity
        ?.takeIf { isActive && !inPip && !video.isAlbum && !listenOnly && proxyUrl != null &&
            playError == null && it.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
        ?.let { host -> { enterDouyinPictureInPicture(host, videoWidth, videoHeight) } }
    val mediaHaze = remember { HazeState() }
    val shareLink = remember(video.id, video.isLive, liveWebRid, video.isAlbum) {
        val id = if (video.isLive) liveWebRid else video.id
        if (id.isBlank()) null else Uri.Builder()
            .scheme("https")
            .authority(if (video.isLive) "live.douyin.com" else "www.douyin.com")
            .apply { if (!video.isLive) appendPath(if (video.isAlbum) "note" else "video") }
            .appendPath(id)
            .build()
    }
    val downloadFiles = remember(video.id, video.album, requestedUrl, video.isLive) {
        when {
            video.isLive -> emptyList()
            video.isAlbum -> video.album?.photos.orEmpty().mapIndexedNotNull { index, photo ->
                photo.url.ifBlank { photo.fallbackUrl }.takeIf { it.isNotBlank() }?.let { url ->
                    MediaDownload(url, "抖音_${video.id}_${index + 1}", "dy")
                }
            }
            requestedUrl.isBlank() -> emptyList()
            else -> listOf(MediaDownload(requestedUrl, "抖音_${video.id}", "dy", video = true))
        }
    }
    val download: (() -> Unit)? = if (downloadFiles.isEmpty()) null else ({ enqueueDownloads(downloadFiles) })

    fun submitFeedback(action: suspend () -> Unit) {
        if (writingFeedback) return
        if (!signedIn) {
            login?.invoke()
            return
        }
        writingFeedback = true
        socialScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                context.toast(failure.message ?: "暂时无法完成操作")
            } finally {
                writingFeedback = false
            }
        }
    }

    LaunchedEffect(isActive) {
        if (!isActive) {
            panelTab = null
            showMore = false
            showShare = false
        }
    }

    val boostSpeed = if (speed >= 2.0f) 3.0f else 2.0f
    val effectiveSpeed = if (video.isLive) 1f else if (longPressBoosting) boostSpeed else speed

    fun setWidescreen(enabled: Boolean) {
        if (isManagedWidescreen) {
            onExternalSetWidescreen?.invoke(enabled)
            return
        }
        localWidescreenMode = enabled
        onWidescreenChange(enabled)
        activity?.let { act ->
            act.requestedOrientation = if (enabled) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enabled) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = !isManagedWidescreen && localWidescreenMode) {
        setWidescreen(false)
    }

    suspend fun loadReplies(commentId: String, reset: Boolean, cursor: String): CommentsResponse {
        val pageCursor = if (reset) 0 else cursor.toIntOrNull() ?: 0
        if (preferWebReplies) {
            try {
                return DouyinWebBridge.fetchRepliesInBackground(context, video.id, commentId, pageCursor)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The page may need to present verification again.
            }
        } else {
            val native = try {
                repo.dyReplies(video.id, commentId, pageCursor)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = failure.message.orEmpty()
                if (listOf("验证", "2483", "403", "401").none { it in message }) throw failure
                null
            }
            if (native != null && !native.guestLimited && (native.items.isNotEmpty() || pageCursor > 0)) return native
        }

        check(replyVerification == null) { "请先完成当前评论的账号验证" }
        val result = CompletableDeferred<CommentsResponse?>()
        val pending = PendingDouyinReply(
            DouyinReplyRequest(video.id, commentId, pageCursor) { result.complete(it) }, result
        )
        replyVerification = pending
        return try {
            val page = result.await() ?: error("可重新展开回复以继续验证")
            preferWebReplies = true
            page
        } finally {
            if (replyVerification === pending) replyVerification = null
        }
    }

    DisposableEffect(video.id) {
        onDispose {
            if (!isManagedWidescreen && localWidescreenMode) {
                onWidescreenChange(false)
                activity?.let { act ->
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(act.window, act.window.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    val shouldResolve = isActive || canPreload
    LaunchedEffect(shouldResolve, video.id, requestedUrl, isActive && preloadFailed) {
        if (shouldResolve && (proxyUrl == null || loadedUrl != requestedUrl) && !video.isAlbum &&
            (video.isLive || requestedUrl.isNotBlank())
        ) {
            playError = null
            val playTask = if (video.isLive) {
                val webRid = liveWebRid
                val hlsFallback = video.live?.hls.orEmpty().ifBlank { video.playUrl }
                runCatching {
                    val override = selectedLiveQuality
                    val res = repo.dyLivePlay(webRid, override?.playUrl ?: hlsFallback, forceDirect = override != null)
                    res.video?.live?.let { fresh ->
                        liveRoomDetails = fresh.copy(viewers = fresh.viewers.ifBlank { liveRoomDetails?.viewers.orEmpty() })
                    }
                    res.video?.qualities?.takeIf { it.isNotEmpty() }?.let { liveQualities = it }
                    res.routeId to res.proxyUrl
                }
            } else {
                runCatching {
                    // Retain the registered route ID even if the pager cancels during the request.
                    var pendingRoute: String? = null
                    try {
                        val res = withContext(NonCancellable) {
                            repo.dyPlay(requestedUrl, vod = true).also { pendingRoute = it.routeId }
                        }
                        ensureActive()
                        res.routeId to res.proxyUrl
                    } catch (cancelled: CancellationException) {
                        withContext(NonCancellable) { pendingRoute?.let { repo.releaseStream(it) } }
                        throw cancelled
                    }
                }
            }
            playTask
                .onSuccess { (rid, url) ->
                    val previousRoute = routeId
                    initialResumeMs = if (video.isLive) 0L else posMs
                    loadedUrl = requestedUrl
                    routeId = rid
                    proxyUrl = url
                    if (previousRoute.isNotBlank() && previousRoute != rid) {
                        withContext(NonCancellable) { repo.releaseStream(previousRoute) }
                    }
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    if (latestIsActive) {
                        playError = if (video.isLive) liveFailureMessage(it, "直播暂时无法播放") else it.message
                    } else {
                        preloadFailed = true
                    }
                }
        }
    }

    // Playback keeps the existing route and consumes the cache without waiting for the preloader.
    LaunchedEffect(canPreload, proxyUrl, loadedUrl, requestedUrl) {
        val url = proxyUrl ?: return@LaunchedEffect
        if (canPreload && loadedUrl == requestedUrl && preloadedUrl != url) {
            preloadedUrl = url
            try {
                DouyinPlaybackCache.preload(context, url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The service can still stream this URL when playback begins.
            }
        }
    }

    LaunchedEffect(isActive, proxyUrl, requestedUrl) {
        if (isActive && proxyUrl != null && loadedUrl == requestedUrl && !historyRecorded) {
            repo.saveHistory(
                HubHistoryItem(
                    src = "douyin",
                    id = video.id,
                    title = video.desc.ifBlank { video.author },
                    author = video.author,
                    cover = video.cover.ifBlank { video.poster },
                    durMs = video.durationMs
                )
            )
            historyRecorded = true
        }
    }

    val danmakuWindow = posMs.coerceAtLeast(0L) / DANMAKU_WINDOW_MS
    val danmakuDuration = durMs
    LaunchedEffect(isActive, inPip, showDanmaku, video.id, danmakuWindow, danmakuDuration) {
        if (isActive && !inPip && showDanmaku && !video.isAlbum && !video.isLive && danmakuDuration > 0L) {
            for (window in listOf(danmakuWindow, danmakuWindow + 1, danmakuWindow - 1)) {
                val start = window * DANMAKU_WINDOW_MS
                if (window < 0 || start >= danmakuDuration || start in danmakuWindows) continue
                launch {
                    repeat(3) { attempt ->
                        try {
                            danmakuWindows[start] = repo.dyDanmaku(video.id, danmakuDuration, start)
                            return@launch
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            if (attempt < 2) delay(750L * (attempt + 1))
                        }
                    }
                }
            }
        }
    }

    CompositionLocalProvider(LocalHazeState provides mediaHaze) {
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .observePlaybackControls(controls)
                    .pointerInput(video.id, widescreenMode, tabletPlayer, controls.autoHide) {
                        detectPlaybackTaps(
                            controls,
                            onTogglePlayback = { isPlaying = !isPlaying },
                            onPress = {
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    longPressBoosting = false
                                }
                            },
                            onLongPress = {
                                if (!video.isAlbum && !video.isLive) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    longPressBoosting = true
                                }
                            }
                        )
                    }
            ) {
                Box(Modifier.fillMaxSize().hazeSource(mediaHaze)) {
                    if (!inPip && !video.isAlbum && !settings.stretchVideoToFill && !zoom) {
                        AsyncImage(
                            model = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize().blur(30.dp).alpha(0.58f)
                        )
                    }
                    if (video.isAlbum && video.album != null) {
                        val photos = video.album.photos
                        val hState = rememberPagerState(pageCount = { photos.size.coerceAtLeast(1) })
                        HorizontalPager(state = hState, modifier = Modifier.fillMaxSize()) { idx ->
                            val p = photos[idx]
                            AsyncImage(
                                model = CoreManager.imageUrl("dy", p.url.ifBlank { p.fallbackUrl }),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (isActive && video.album.musicUrl.isNotBlank()) {
                            LaunchedEffect(video.album.musicUrl) {
                                if (proxyUrl == null) {
                                    runCatching { repo.dyPlay(video.album.musicUrl, vod = true) }
                                        .onSuccess {
                                            routeId = it.routeId
                                            proxyUrl = it.proxyUrl
                                        }
                                }
                            }
                            val trackMeta = remember(video.id) {
                                MediaTrackMeta(
                                    id = video.id,
                                    title = video.desc.ifBlank { "@${video.author}" },
                                    artist = "@${video.author}",
                                    sourceLabel = "抖音 · 图文配乐",
                                    artworkUrl = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }).orEmpty()
                                )
                            }
                            if (proxyUrl != null) {
                                ExoVideoPlayer(
                                    url = proxyUrl,
                                    isActive = isActive,
                                    isPlayingRequested = isPlaying,
                                    speed = effectiveSpeed,
                                    playbackClock = clock,
                                    mediaMeta = trackMeta,
                                    onIsPlayingChanged = { playing -> isPlaying = playing },
                                    onSkipNext = onSkipNext,
                                    onSkipPrevious = onSkipPrevious,
                                    modifier = Modifier.size(1.dp)
                                )
                            }
                        }
                    } else {
                        val trackMeta = remember(video.id) {
                            MediaTrackMeta(
                                id = video.id,
                                title = video.desc.ifBlank { "@${video.author}" },
                                artist = "@${video.author}",
                                sourceLabel = "抖音",
                                artworkUrl = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }).orEmpty()
                            )
                        }
                        if (proxyUrl != null) {
                            ExoVideoPlayer(
                                url = proxyUrl,
                                isActive = isActive,
                                isPlayingRequested = isPlaying,
                                speed = effectiveSpeed,
                                repeatMode = if (video.isLive || (!inPip && autoNext && onSkipNext != null)) {
                                    Player.REPEAT_MODE_OFF
                                } else Player.REPEAT_MODE_ONE,
                                resizeMode = when {
                                    inPip -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    zoom && !settings.stretchVideoToFill -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    else -> null
                                },
                                backgroundColor = Color.Transparent,
                                volume = if (muted) 0f else 1f,
                                seekToMs = seekToMs,
                                initialPositionMs = if (video.isLive) 0L else initialResumeMs,
                                playbackClock = clock,
                                mediaMeta = trackMeta,
                                onPositionUpdate = { p, d ->
                                    posMs = p
                                    if (!video.isLive && p > 0L) onSavePosition(p)
                                    if (d > 0) durMs = d
                                },
                                onSeekConsumed = { seekToMs = null },
                                onVideoSizeChanged = { w, h ->
                                    videoWidth = w
                                    videoHeight = h
                                },
                                onIsPlayingChanged = { playing -> isPlaying = playing },
                                onSkipNext = onSkipNext.takeUnless { inPip },
                                onSkipPrevious = onSkipPrevious.takeUnless { inPip },
                                onEnded = { if (!inPip && autoNext && !video.isLive) onSkipNext?.invoke() },
                                onError = { playError = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(
                                model = CoreManager.imageUrl("dy", video.poster.ifBlank { video.cover }),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (listenOnly && !video.isAlbum) {
                            AsyncImage(
                                model = CoreManager.imageUrl("dy", video.poster.ifBlank { video.cover }),
                                contentDescription = "听抖音",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().background(Color.Black)
                            )
                        }
                        DanmakuOverlay(
                            items = danmakuList,
                            clock = clock,
                            enabled = showDanmaku && isActive && !listenOnly && !inPip,
                            opacity = settings.danmakuOpacity,
                            speedFactor = settings.danmakuSpeed,
                            fontScale = settings.danmakuFontScale,
                            areaRatio = settings.danmakuAreaRatio,
                            constantScrollSpeed = true,
                            modifier = when {
                                tabletPlayer -> Modifier.statusBarsPadding()
                                    .padding(top = DesktopHeaderHeight + 8.dp, bottom = 94.dp)
                                widescreenMode -> Modifier.padding(top = 24.dp, bottom = 72.dp)
                                else -> Modifier.statusBarsPadding().padding(top = 104.dp, bottom = 180.dp)
                            }
                        )
                    }
                }

                if (isActive && !inPip && video.isLive && showLiveChat && !listenOnly) {
                    BoxWithConstraints(Modifier.matchParentSize().statusBarsPadding()) {
                        val fitVideo = !settings.stretchVideoToFill && !zoom && videoWidth > 0 && videoHeight > 0
                        val aspect = if (fitVideo) videoWidth.toFloat() / videoHeight else 0f
                        val pictureWidth = if (fitVideo) minOf(maxWidth, maxHeight * aspect) else maxWidth
                        val letterboxTop = if (fitVideo) ((maxHeight - maxWidth / aspect) / 2).coerceAtLeast(0.dp) else 0.dp
                        val header = when {
                            widescreenMode -> 18.dp
                            tabletPlayer -> DesktopHeaderHeight + 8.dp
                            else -> 102.dp
                        }
                        DouyinLiveChat(
                            repo, liveWebRid, liveRoomDetails?.roomId.orEmpty(),
                            Modifier.align(Alignment.TopCenter).width(pictureWidth)
                                .padding(top = maxOf(header, letterboxTop + 8.dp))
                        )
                    }
                }

                AnimatedVisibility(
                    visible = longPressBoosting && !inPip,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding().padding(top = if (widescreenMode) 18.dp else 108.dp)
                ) {
                    SoftLightSurface(
                        shape = CircleShape,
                        onDarkMedia = true,
                        blurRadius = 24.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Default.FastForward, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "${boostSpeed}x 倍速播放中",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (!inPip && !isPlaying) {
                    SoftLightSurface(
                        shape = CircleShape,
                        onDarkMedia = true,
                        blurRadius = 22.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(64.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "已暂停",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp).align(Alignment.Center)
                        )
                    }
                }

                if (!inPip && playError != null) {
                    CupertinoGlassSurface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
                    ) {
                        Text(
                            text = playError ?: "",
                            color = Color(0xFFFF6961),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = controls.visible && !inPip,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (!showComments) {
                            val actionPosition = if (tabletPlayer) {
                                Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(bottom = 64.dp)
                            } else if (widescreenMode) {
                                Modifier.align(Alignment.CenterEnd).statusBarsPadding().navigationBarsPadding()
                            } else {
                                Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                                    .padding(bottom = 92.dp)
                            }
                            FeedActionsRail(
                                video = video,
                                onOpenAuthor = if (video.authorId.isNotBlank() && openAuthor != null) {
                                    { followRequested -> openAuthor(video, followRequested) }
                                } else null,
                                localLiked = localLiked,
                                onLike = { localLiked = !localLiked },
                                onComments = {
                                    if (video.isLive) showLiveChat = !showLiveChat else panelTab = PanelTab.COMMENTS
                                },
                                onShare = if (shareLink != null) ({ showShare = true }) else null,
                                onCollect = if (tabletPlayer && !video.isLive && video.id.isNotBlank()) {
                                    {
                                        localCollected = !localCollected
                                        collections.edit().putBoolean(video.id, localCollected).apply()
                                    }
                                } else null,
                                collected = localCollected,
                                onListen = if (tabletPlayer && !video.isAlbum) ({ listenOnly = !listenOnly }) else null,
                                listening = listenOnly,
                                onMore = if (shareLink != null) ({ showMore = true }) else null,
                                liveDanmaku = showLiveChat,
                                modifier = actionPosition.padding(end = 14.dp)
                            )
                        }
                        if (widescreenMode) {
                            GlassIconButton(
                                Icons.Default.ArrowBackIosNew, "退出全屏", { setWidescreen(false) },
                                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp),
                                tint = Color.White,
                                onMedia = true
                            )
                        }

                        if (!showComments || tabletPlayer) {
                            val bottomClearance = when {
                                tabletPlayer -> 0.dp
                                else -> 12.dp
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.63f))))
                                    .navigationBarsPadding()
                                    .padding(
                                        start = if (tabletPlayer) 10.dp else 14.dp,
                                        end = if (tabletPlayer) 10.dp else 14.dp,
                                        bottom = bottomClearance,
                                        top = 28.dp
                                    )
                            ) {
                                if (!widescreenMode) {
                                    FeedVideoDetails(video, Modifier.padding(end = 56.dp), avatar = false)
                                }
                                if (!video.isLive && collectionId.isNotBlank()) {
                                    DouyinCollectionPill(
                                        name = collectionName,
                                        onClick = { panelTab = PanelTab.MIX },
                                        modifier = Modifier.align(Alignment.Start).padding(end = 56.dp)
                                    )
                                }
                                if (video.isLive) {
                                    LivePlaybackBar(
                                        playing = isPlaying,
                                        viewers = liveRoomDetails?.viewers.orEmpty(),
                                        danmaku = showLiveChat,
                                        muted = muted,
                                        fullscreen = widescreenMode,
                                        onPlay = { isPlaying = !isPlaying },
                                        onDanmaku = { showLiveChat = !showLiveChat },
                                        onMute = { muted = !muted },
                                        onFullscreen = { setWidescreen(!widescreenMode) },
                                        quality = if (liveQualities.size > 1) {
                                            selectedLiveQuality?.name ?: liveRoomDetails?.defaultQuality.orEmpty().ifBlank { "画质" }
                                        } else null,
                                        onQuality = { showQualities = true },
                                        onPictureInPicture = enterPip,
                                        onEnterRoom = onOpenLiveRoom?.takeIf { liveWebRid.isNotBlank() && !widescreenMode }?.let { open ->
                                            { open(video.copy(live = liveRoomDetails, qualities = liveQualities)) }
                                        }
                                    )
                                } else if (!tabletPlayer && (!portraitPlayer || video.isAlbum)) {
                                    val canEnterFullscreen = videoWidth > 0 && videoHeight > 0 &&
                                        videoWidth.toFloat() / videoHeight > 1.15f
                                    FeedPlaybackDock(
                                        isPlaying = isPlaying,
                                        position = posMs,
                                        duration = if (video.isAlbum) 0L else durMs,
                                        showDanmaku = showDanmaku,
                                        speed = speed,
                                        fullscreen = widescreenMode,
                                        onTogglePlay = { isPlaying = !isPlaying },
                                        onSeek = { seekToMs = it },
                                        onToggleDanmaku = if (video.isAlbum) null else ({ showDanmaku = !showDanmaku }),
                                        onSpeed = { showSpeedPicker = true },
                                        onFullscreen = if (!video.isAlbum && (canEnterFullscreen || widescreenMode)) {
                                            { setWidescreen(!widescreenMode) }
                                        } else null,
                                        onPictureInPicture = enterPip
                                    )
                                } else {
                                    DesktopPlaybackBar(
                                        isPlaying = isPlaying,
                                        position = posMs,
                                        duration = if (video.isAlbum || video.isLive) 0 else durMs,
                                        danmaku = showDanmaku.takeUnless { video.isAlbum || video.isLive },
                                        speed = speed,
                                        quality = if (qualities.isEmpty()) null else qualities.getOrNull(selectedQuality - 1)?.name ?: "画质",
                                        autoNext = autoNext.takeIf { !video.isAlbum && !video.isLive && onSkipNext != null },
                                        muted = muted,
                                        zoom = zoom,
                                        fullscreen = widescreenMode,
                                        onTogglePlay = { isPlaying = !isPlaying },
                                        onSeek = { seekToMs = it },
                                        onToggleDanmaku = { showDanmaku = !showDanmaku },
                                        onToggleAutoNext = { onAutoNextChanged(!autoNext) },
                                        onQuality = { showQualities = true },
                                        onSpeed = { showSpeedPicker = true },
                                        onMute = { muted = !muted },
                                        onZoom = if (settings.stretchVideoToFill) null else ({ zoom = !zoom }),
                                        onFullscreen = if (video.isAlbum) null else ({ setWidescreen(!widescreenMode) }),
                                        compact = !tabletPlayer,
                                        moreOptions = showPlaybackOptions,
                                        onMoreOptionsChange = { showPlaybackOptions = it },
                                        onPictureInPicture = enterPip
                                    )
                                }
                            }
                        }
                    }
                }

                if (!inPip && showSpeedPicker) {
                    SoftLightOptionOverlay(
                        title = "选择播放倍速",
                        options = SPEED_OPTIONS.map { sp -> "${sp}x" to (sp == speed) },
                        onSelect = { idx ->
                            onSpeedChanged(SPEED_OPTIONS[idx])
                            showSpeedPicker = false
                        },
                        onDismiss = { showSpeedPicker = false }
                    )
                }
                if (!inPip && showQualities) {
                    val liveSelected = selectedLiveQuality?.name ?: liveRoomDetails?.defaultQuality.orEmpty()
                    SoftLightOptionOverlay(
                        title = "画质",
                        options = if (video.isLive) liveQualities.map { it.name to (it.name == liveSelected) }
                            else (listOf("默认") + qualities.map { it.name }).mapIndexed { index, name ->
                            name to (selectedQuality == index)
                        },
                        onSelect = {
                            if (video.isLive) selectedLiveQuality = liveQualities.getOrNull(it)
                            else onQualityChanged(qualities.getOrNull(it - 1)?.resolution() ?: 0)
                            showQualities = false
                        },
                        onDismiss = { showQualities = false }
                    )
                }
                if (!inPip && showMore && shareLink != null) {
                    val actions = buildList<Pair<String, () -> Unit>> {
                        onRefreshFeed?.let { refresh -> add("刷新推荐" to refresh) }
                        if (!video.isLive) {
                            val recommendationLabel = if (recommended) "取消推荐" else "推荐给朋友"
                            add(recommendationLabel to {
                                submitFeedback {
                                    val next = !recommended
                                    DouyinWebBridge.setRecommended(context, video.id, next)
                                    recommended = next
                                    context.toast(if (next) "已推荐给朋友" else "已取消推荐")
                                }
                            })
                            add("不感兴趣" to {
                                submitFeedback {
                                    DouyinWebBridge.markNotInterested(context, video.id)
                                    context.toast("已标记不感兴趣")
                                    onSkipNext?.invoke()
                                }
                            })
                        }
                        if (download != null) add("下载到「下载」文件夹" to download)
                        add("复制链接" to { context.copyDouyinLink(shareLink.toString()) })
                        add("在浏览器中打开" to { context.openDouyinLink(shareLink) })
                    }
                    SoftLightOptionOverlay(
                        title = "更多",
                        options = actions.map { it.first to false },
                        onSelect = {
                            showMore = false
                            actions[it].second()
                        },
                        onDismiss = { showMore = false }
                    )
                }
            }

            if (!inPip && showShare && shareLink != null) {
                DouyinShareDialog(repo, video, shareLink, download, onDismiss = { showShare = false })
            }

            if (!inPip && showComments) {
                DouyinCommentPanel(
                    repo = repo,
                    video = video.copy(mixId = collectionId, mixName = collectionName),
                    loadReplies = ::loadReplies,
                    onCollectionResolved = { id, name -> collectionId = id; collectionName = name },
                    onDismiss = { panelTab = null },
                    initialTab = panelTab ?: PanelTab.COMMENTS,
                    overlayPanel = playbackCommentsPanel(
                        sidePanel = tabletPlayer || widescreenMode,
                        topClearance = if (tabletPlayer) DesktopHeaderHeight else 0.dp
                    )
                )
            }
        }
    }
    replyVerification?.let { pending ->
        Dialog(
            onDismissRequest = { pending.result.complete(null) },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DouyinLoginScreen(
                repo = repo,
                replyRequest = pending.request,
                onLoginSuccess = {},
                onBack = { pending.result.complete(null) }
            )
        }
    }
}


@Composable
internal fun DouyinVideoCard(
    item: DyVideo,
    badge: String? = null,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 4.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.75f)) {
            AsyncImage(
                model = CoreManager.imageUrl("dy", item.cover.ifBlank { item.poster }),
                contentDescription = item.desc,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (!badge.isNullOrBlank()) {
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(8.dp),
                    color = c.accent.copy(alpha = 0.9f),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                ) {
                    Text(
                        badge,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = item.desc.ifBlank { item.author },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = c.label
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "@${item.author}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = c.secondaryLabel
            )
        }
    }
}

@Composable
internal fun DouyinFullScreenSinglePlayer(
    repo: CoreRepository,
    settings: AppSettings,
    video: DyVideo,
    onClose: () -> Unit
) {
    var widescreenActive by remember { mutableStateOf(false) }
    BackHandler { onClose() }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        DouyinVideoPage(
            repo = repo,
            settings = settings,
            video = video,
            isActive = true,
            onWidescreenChange = { widescreenActive = it }
        )
        if (!widescreenActive && !LocalPlatformPictureInPicture.current) {
            CupertinoGlassSurface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .size(40.dp)
                    .clickable(onClick = onClose)
            ) {
                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp).align(Alignment.Center))
            }
        }
    }
}

@Composable
internal fun DouyinLivePlayerOverlay(
    repo: CoreRepository,
    room: DyVideo,
    onClose: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val activity = LocalActivity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val inPip = LocalPlatformPictureInPicture.current
    var fullscreen by remember { mutableStateOf(false) }
    var isPlaying by remember(room.id) { mutableStateOf(true) }
    var proxyUrl by remember(room.id) { mutableStateOf<String?>(null) }
    var routeId by remember(room.id) { mutableStateOf("") }
    var liveQualities by remember(room.id) { mutableStateOf<List<DyQuality>>(room.qualities) }
    var roomMetadata by remember(room.id) { mutableStateOf(room) }
    var chatEnabled by remember(room.id) { mutableStateOf(true) }
    val webRid = roomMetadata.live?.webRid.orEmpty().ifBlank { room.live?.webRid.orEmpty() }
    val roomId = roomMetadata.live?.roomId.orEmpty().ifBlank { room.live?.roomId.orEmpty() }
    val messages = rememberDouyinLiveSession(repo, webRid, roomId)
    val openAuthor = LocalOpenDouyinAuthor.current
    var interactionOpen by remember(room.id) { mutableStateOf(true) }
    var muted by remember(room.id) { mutableStateOf(false) }
    var activeQuality by remember(room.id) {
        mutableStateOf(room.live?.defaultQuality.orEmpty().ifBlank { room.qualities.firstOrNull()?.name.orEmpty() })
    }
    var showQualityPicker by remember(room.id) { mutableStateOf(false) }
    var err by remember(room.id) { mutableStateOf<String?>(null) }
    var reloadTrigger by remember(room.id) { mutableIntStateOf(0) }
    val liveControls = rememberPlaybackControls(room.id, showQualityPicker)
    var videoWidth by remember(room.id) { mutableIntStateOf(room.width) }
    var videoHeight by remember(room.id) { mutableIntStateOf(room.height) }
    val enterPip: (() -> Unit)? = activity
        ?.takeIf { !inPip && proxyUrl != null && err == null &&
            it.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
        ?.let { host -> { enterDouyinPictureInPicture(host, videoWidth, videoHeight) } }

    fun setFullscreen(enabled: Boolean) {
        fullscreen = enabled
        activity?.let { act ->
            act.requestedOrientation = if (enabled) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enabled) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun switchLiveQuality(q: DyQuality) {
        scope.launch {
            err = null
            val oldRid = routeId
            routeId = ""
            proxyUrl = null
            activeQuality = q.name
            if (oldRid.isNotBlank()) repo.releaseStream(oldRid)
            runCatching { repo.dyLivePlay(room.live?.webRid.orEmpty(), q.playUrl, forceDirect = true) }
                .onSuccess { res ->
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
                    isPlaying = true
                }
                .onFailure { err = liveFailureMessage(it, "该档画质暂时无法播放") }
        }
    }

    BackHandler {
        if (fullscreen) setFullscreen(false) else onClose()
    }

    DisposableEffect(room.id) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(room.id, reloadTrigger) {
        err = null
        val oldRid = routeId
        if (oldRid.isNotBlank()) {
            routeId = ""
            repo.releaseStream(oldRid)
        }
        proxyUrl = null
        val webRid = room.live?.webRid.orEmpty()
        val hlsFallback = room.live?.hls.orEmpty().ifBlank { room.playUrl }
        if (webRid.isBlank() && hlsFallback.isBlank()) {
            err = "缺少直播间拉流地址"
            return@LaunchedEffect
        }
        runCatching { repo.dyLivePlay(webRid, hlsFallback) }
            .onSuccess { res ->
                routeId = res.routeId
                proxyUrl = res.proxyUrl
                val qs = res.video?.qualities.orEmpty()
                res.video?.let { roomMetadata = it }
                if (qs.isNotEmpty()) {
                    liveQualities = qs
                }
                val defQ = res.video?.live?.defaultQuality.orEmpty()
                if (defQ.isNotBlank()) {
                    activeQuality = defQ
                }
            }
            .onFailure { err = liveFailureMessage(it, "直播暂时无法播放，请重试") }
    }

    RefreshDouyinLiveRoom(repo, webRid, active = true) { refreshed ->
        val fresh = refreshed.live
        roomMetadata = refreshed.copy(live = fresh?.copy(
            viewers = fresh.viewers.ifBlank { roomMetadata.live?.viewers.orEmpty() }
        ) ?: roomMetadata.live)
        if (refreshed.qualities.isNotEmpty()) liveQualities = refreshed.qualities
    }

    Column(Modifier.fillMaxSize().background(c.background)
        .then(if (fullscreen || inPip) Modifier else Modifier.safeDrawingPadding().imePadding())) {
        if (!fullscreen && !inPip) {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBackIosNew, "返回") }
                Text("直播", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(roomMetadata.desc.ifBlank { room.desc }, Modifier.padding(start = 14.dp),
                    color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()
            .padding(horizontal = if (fullscreen || inPip) 0.dp else 8.dp)) {
            val showInteraction = interactionOpen && !fullscreen && !inPip
            val sidePanel = maxWidth >= 620.dp && maxWidth > maxHeight
            val panelWidth = (maxWidth * 0.27f).coerceIn(236.dp, 365.dp)
            val panelHeight = maxHeight * 0.42f
            val playerWidth = if (showInteraction && sidePanel) maxWidth - panelWidth - 10.dp else maxWidth
            val playerHeight = if (showInteraction && !sidePanel) maxHeight - panelHeight - 8.dp else maxHeight
            Box(
                modifier = Modifier
                    .width(playerWidth).height(playerHeight)
                    .background(Color.Black)
                    .observePlaybackControls(liveControls)
                    .pointerInput(room.id, liveControls.autoHide) {
                        detectPlaybackTaps(
                            liveControls,
                            onTogglePlayback = { isPlaying = !isPlaying }
                        )
                    }
            ) {
                if (proxyUrl != null) {
                    ExoVideoPlayer(
                        url = proxyUrl,
                        isActive = true,
                        isPlayingRequested = isPlaying,
                        volume = if (muted) 0f else 1f,
                        repeatMode = Player.REPEAT_MODE_OFF,
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT.takeIf { inPip },
                        onVideoSizeChanged = { w, h -> videoWidth = w; videoHeight = h },
                        mediaMeta = MediaTrackMeta(
                            id = room.id,
                            title = room.desc.ifBlank { "${room.author} 直播中" },
                            artist = room.author,
                            sourceLabel = "抖音直播",
                            artworkUrl = CoreManager.imageUrl("dy", room.cover.ifBlank { room.poster }).orEmpty()
                        ),
                        onIsPlayingChanged = { isPlaying = it },
                        onError = { err = it },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AsyncImage(
                        model = CoreManager.imageUrl("dy", room.cover.ifBlank { room.poster }),
                        contentDescription = room.desc,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (err == null) {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
                    }
                }

                if (!inPip && !isPlaying && err == null && proxyUrl != null) {
                    SoftLightSurface(
                        shape = CircleShape,
                        onDarkMedia = true,
                        blurRadius = 22.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(64.dp)
                            .clickable { isPlaying = true }
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(36.dp).align(Alignment.Center))
                    }
                }

                if (!inPip && chatEnabled) LiveDanmakuOverlay(messages,
                    Modifier.align(Alignment.TopStart).fillMaxWidth().height(118.dp))

                if (!inPip && (liveControls.visible || !fullscreen)) {
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                            .padding(start = 6.dp, end = 6.dp, top = 14.dp)
                    ) {
                        if (!fullscreen) {
                            val canOpenAuthor = roomMetadata.authorId.isNotBlank() && openAuthor != null
                            Row(
                                Modifier.padding(start = 8.dp).clip(CircleShape)
                                    .then(if (canOpenAuthor) Modifier.clickable { openAuthor?.invoke(roomMetadata, false) } else Modifier)
                                    .padding(end = 8.dp, top = 3.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (roomMetadata.avatar.isNotBlank()) {
                                    AsyncImage(CoreManager.imageUrl("dy", roomMetadata.avatar), "主播主页",
                                        Modifier.size(29.dp).clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                                        contentScale = ContentScale.Crop)
                                }
                                Text("@${roomMetadata.author.ifBlank { room.author }}", color = Color.White,
                                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        LivePlaybackBar(
                            playing = isPlaying,
                            viewers = roomMetadata.live?.viewers.orEmpty().ifBlank { room.live?.viewers.orEmpty() },
                            danmaku = chatEnabled,
                            muted = muted,
                            fullscreen = fullscreen,
                            onPlay = { isPlaying = !isPlaying; liveControls.reveal() },
                            onDanmaku = { chatEnabled = !chatEnabled },
                            onMute = { muted = !muted },
                            onFullscreen = { setFullscreen(!fullscreen) },
                            onPictureInPicture = enterPip,
                            quality = activeQuality.ifBlank { "画质" }.takeIf { liveQualities.size > 1 },
                            onQuality = { showQualityPicker = true },
                            interaction = interactionOpen,
                            onInteraction = if (fullscreen) null else ({ interactionOpen = !interactionOpen }),
                            onShare = if (webRid.isBlank()) null else ({
                                val link = Uri.Builder().scheme("https").authority("live.douyin.com").appendPath(webRid).build()
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, link.toString())
                                }
                                context.startActivity(Intent.createChooser(intent, "分享抖音直播间"))
                            })
                        )
                    }
                }

                if (!inPip && showQualityPicker && liveQualities.isNotEmpty()) {
                    SoftLightOptionOverlay(
                        title = "选择直播清晰度",
                        options = liveQualities.map { q -> q.name to (q.name == activeQuality) },
                        onSelect = { idx ->
                            val next = liveQualities[idx]
                            showQualityPicker = false
                            if (next.name != activeQuality) {
                                switchLiveQuality(next)
                            }
                        },
                        onDismiss = { showQualityPicker = false }
                    )
                }

                if (!inPip && err != null) {
                    SoftLightSurface(
                        shape = RoundedCornerShape(16.dp),
                        onDarkMedia = true,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Text(err ?: "", color = Color(0xFFFF6961), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { reloadTrigger++ },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                            ) { Text("重试") }
                        }
                    }
                }
            }
            if (showInteraction) {
                LiveInteractionPanel(messages, roomId, webRid, onClose = { interactionOpen = false },
                    modifier = if (sidePanel) Modifier.align(Alignment.TopEnd).width(panelWidth).fillMaxHeight()
                        else Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(panelHeight))
            }
        }
    }
}
