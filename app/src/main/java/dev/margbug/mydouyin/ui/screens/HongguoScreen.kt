package dev.margbug.mydouyin.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DanmakuItem
import dev.margbug.mydouyin.data.model.HgSeries
import dev.margbug.mydouyin.data.model.HubHistoryItem
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.HgTab
import dev.margbug.mydouyin.ui.state.HongguoSessionState
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

private val HG_FEED_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

@Composable
fun HongguoScreen(
    repo: CoreRepository,
    settings: AppSettings,
    state: HongguoSessionState,
    refreshSignal: Int = 0,
    isScreenActive: Boolean = true,
    showSubTabs: Boolean = true,
    onFullScreenOverlayChange: (Boolean) -> Unit = {},
    onOpenSeries: (seriesId: String, initialEpisodeIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val tabletLayout = LocalTabletLayout.current
    val scope = rememberCoroutineScope()

    fun loadDiscover(reset: Boolean) {
        if (state.loading) return
        scope.launch {
            state.loading = true
            state.error = null
            val cur = if (reset) "" else state.cursor
            runCatching { repo.hgDiscover(cursor = cur) }
                .onSuccess { res ->
                    if (reset) {
                        state.savedPositions.clear()
                        state.items = res.items
                        state.discoverPageIndex = 0
                    } else {
                        val seen = state.items.mapTo(HashSet()) { it.id }
                        state.items = state.items + res.items.filter { it.id !in seen }
                    }
                    state.cursor = res.cursor
                    state.hasMore = res.hasMore
                    state.discoverLoaded = true
                }
                .onFailure { state.error = it.message }
            state.loading = false
        }
    }

    fun loadRank(content: String = state.rankContentId, board: String = state.rankBoardId, scrollTop: Boolean = false) {
        scope.launch {
            state.rankLoading = true
            runCatching { repo.hgRank(content = content, board = board) }
                .onSuccess { res ->
                    if (res.contents.isNotEmpty()) state.rankContents = res.contents
                    state.rankContentId = res.content
                    state.rankBoardId = res.board
                    state.rankItems = res.items
                    state.rankLoaded = true
                    if (scrollTop) state.rankListState.scrollToItem(0)
                }
            state.rankLoading = false
        }
    }

    LaunchedEffect(Unit) {
        if (!state.discoverLoaded && state.items.isEmpty()) loadDiscover(reset = true)
    }

    LaunchedEffect(state.activeTab) {
        if (state.activeTab == HgTab.RANK && !state.rankLoaded && state.rankItems.isEmpty()) {
            loadRank()
        } else if (state.activeTab == HgTab.SEARCH && state.hotSearch == null) {
            runCatching { repo.hgHot() }.onSuccess { state.hotSearch = it }
        }
    }

    LaunchedEffect(refreshSignal) {
        if (refreshSignal > state.lastRefreshSignal) {
            state.lastRefreshSignal = refreshSignal
            when (state.activeTab) {
                HgTab.DISCOVER -> loadDiscover(reset = true)
                HgTab.RANK -> loadRank(state.rankContentId, state.rankBoardId, scrollTop = true)
                HgTab.SEARCH -> runCatching { repo.hgHot() }.onSuccess { state.hotSearch = it }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { onFullScreenOverlayChange(false) }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTopPad by animateDpAsState(
        targetValue = if (showSubTabs) statusTop + 106.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "hgContentTopPad"
    )
    val floatingBottomPad = navBottom + if (tabletLayout) 20.dp else 100.dp

    Box(modifier = modifier.fillMaxSize().background(c.background)) {
        when (state.activeTab) {
            HgTab.DISCOVER -> {
                val items = state.items
                if (items.isEmpty()) {
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        when {
                            state.loading -> CircularProgressIndicator(color = c.accent)
                            state.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(state.error ?: "加载失败", color = Color.White, modifier = Modifier.padding(16.dp))
                                Button(
                                    onClick = { loadDiscover(true) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                                ) { Text("重试") }
                            }
                            else -> Button(
                                onClick = { loadDiscover(true) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                            ) { Text("加载推荐短剧") }
                        }
                    }
                } else {
                    val safeInitPage = state.discoverPageIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                    val pagerState = rememberPagerState(initialPage = safeInitPage, pageCount = { items.size })
                    val controls = remember { PlaybackControlsVisibility() }
                    RegisterFeedPlaybackControls(controls, isScreenActive)

                    LaunchedEffect(pagerState.currentPage, items.size) {
                        state.discoverPageIndex = pagerState.currentPage
                        if (state.hasMore && pagerState.currentPage >= items.size - 2) {
                            loadDiscover(reset = false)
                        }
                    }

                    LaunchedEffect(state.discoverPageIndex) {
                        if (state.discoverPageIndex != pagerState.currentPage && state.discoverPageIndex in items.indices) {
                            pagerState.scrollToPage(state.discoverPageIndex)
                        }
                    }

                    VerticalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize().background(Color.Black)
                    ) { page ->
                        val series = items[page]
                        HongguoFeedVideoPage(
                            repo = repo,
                            settings = settings,
                            state = state,
                            series = series,
                            isActive = isScreenActive && pagerState.currentPage == page,
                            controls = controls,
                            onSkipNext = if (page < items.lastIndex) {
                                { scope.launch { pagerState.animateScrollToPage(page + 1) } }
                            } else null,
                            onSkipPrevious = if (page > 0) {
                                { scope.launch { pagerState.animateScrollToPage(page - 1) } }
                            } else null,
                            onOpenEpisodes = { onOpenSeries(series.id, 1) }
                        )
                    }
                }
            }
            HgTab.RANK -> {
                Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                    if (state.rankContents.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            items(state.rankContents, key = { it.id }) { rc ->
                                val sel = rc.id == state.rankContentId
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (sel) c.accent else c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                        .clickable {
                                            val firstBoard = rc.boards.firstOrNull()?.id ?: ""
                                            loadRank(rc.id, firstBoard, scrollTop = true)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(rc.name, color = if (sel) Color.White else c.label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    val currentBoards = state.rankContents.firstOrNull { it.id == state.rankContentId }?.boards.orEmpty()
                    if (currentBoards.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            items(currentBoards, key = { it.id }) { b ->
                                val sel = b.id == state.rankBoardId
                                Text(
                                    text = b.name,
                                    color = if (sel) c.accent else c.secondaryLabel,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { loadRank(state.rankContentId, b.id, scrollTop = true) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (state.rankLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else {
                        LazyColumn(
                            state = state.rankListState,
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.rankItems, key = { "${it.position}_${it.seriesId}" }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .cupertinoPressScale()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                        .clickable { onOpenSeries(item.seriesId, 1) }
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.position}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.position <= 3) c.accent else c.secondaryLabel,
                                        modifier = Modifier.width(26.dp)
                                    )
                                    AsyncImage(
                                        model = CoreManager.imageUrl("hg", item.coverUrl),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(width = 66.dp, height = 92.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (item.intro.isNotBlank()) {
                                            Text(item.intro, style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (item.score.isNotBlank()) Text("${item.score}分", color = c.accent, style = MaterialTheme.typography.labelSmall)
                                            if (item.episodeCount > 0) Text("${item.episodeCount}集", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HgTab.SEARCH -> {
                fun runSearch(q: String) {
                    val trimmed = q.trim()
                    if (trimmed.isEmpty()) return
                    state.searchQuery = trimmed
                    scope.launch {
                        state.searchLoading = true
                        runCatching { repo.hgSearch(trimmed) }
                            .onSuccess { state.searchResults = it.items }
                        state.searchLoading = false
                    }
                }

                Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { state.searchQuery = it },
                        placeholder = { Text("搜索短剧名或演员...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        trailingIcon = {
                            IconButton(onClick = { runSearch(state.searchQuery) }) {
                                Icon(Icons.Default.Search, contentDescription = "搜索", tint = c.accent)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                    )

                    if (state.searchLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else if (state.searchResults.isNotEmpty()) {
                        LazyVerticalGrid(
                            state = state.searchGridState,
                            columns = if (tabletLayout) GridCells.Adaptive(180.dp) else GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.searchResults, key = { it.id }) { s ->
                                HgSeriesCard(series = s, onClick = { onOpenSeries(s.id, 1) })
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            state.hotSearch?.boards?.forEach { board ->
                                item {
                                    Text(board.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.label)
                                }
                                items(board.items.take(10)) { hit ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (hit.seriesId.isNotBlank()) onOpenSeries(hit.seriesId, 1)
                                                else runSearch(hit.word)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(hit.word, style = MaterialTheme.typography.bodyMedium, color = c.label)
                                        if (hit.score.isNotBlank()) {
                                            Text(hit.score, style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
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
            visible = showSubTabs,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 58.dp)
        ) {
            FloatingTabs(
                items = HgTab.entries,
                selectedIndex = state.activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { state.activeTab = HgTab.entries[it] },
                modifier = Modifier.width(244.dp)
            )
        }
    }
}

@Composable
private fun HongguoFeedVideoPage(
    repo: CoreRepository,
    settings: AppSettings,
    state: HongguoSessionState,
    series: HgSeries,
    isActive: Boolean,
    controls: PlaybackControlsVisibility,
    onSkipNext: (() -> Unit)?,
    onSkipPrevious: (() -> Unit)?,
    onOpenEpisodes: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val tabletLayout = LocalTabletLayout.current
    val haptic = LocalHapticFeedback.current
    val clock = remember(series.id) { PlaybackClock() }

    var detail by remember(series.id) { mutableStateOf(state.seriesDetailCache[series.id]) }
    var firstEpId by remember(series.id) { mutableStateOf("") }
    var proxyUrl by remember(series.id) { mutableStateOf<String?>(null) }
    var routeId by remember(series.id) { mutableStateOf("") }
    var isPlaying by remember(series.id) { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var longPressBoosting by remember(series.id) { mutableStateOf(false) }
    var menuExpanded by remember(series.id) { mutableStateOf(false) }
    var showSpeedPicker by remember(series.id) { mutableStateOf(false) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var danmakuList by remember(series.id) { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var posMs by remember(series.id) { mutableLongStateOf(state.savedPositions[series.id] ?: 0L) }
    var durMs by remember(series.id) { mutableLongStateOf(0L) }
    var seekToMs by remember(series.id) { mutableStateOf<Long?>(null) }
    val initialResumeMs = remember(series.id) { state.savedPositions[series.id] ?: 0L }
    var showComments by remember(series.id) { mutableStateOf(false) }
    if (isActive) PlaybackControlsTimeout(controls, showComments || showSpeedPicker || menuExpanded)
    var errMsg by remember(series.id) { mutableStateOf<String?>(null) }

    val boostSpeed = if (speed >= 2.0f) 3.0f else 2.0f
    val effectiveSpeed = if (longPressBoosting) boostSpeed else speed

    DisposableEffect(series.id) {
        onDispose {
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(isActive, series.id) {
        if (!isActive) return@LaunchedEffect
        if (proxyUrl == null) {
            errMsg = null
            val resolvedDetail = detail ?: runCatching { repo.hgSeries(series.id) }
                .onSuccess { d ->
                    state.seriesDetailCache[series.id] = d
                    detail = d
                }
                .onFailure { errMsg = it.message }
                .getOrNull()

            val ep = resolvedDetail?.episodes?.firstOrNull()
            if (ep != null) {
                firstEpId = ep.id
                runCatching { repo.hgPlay(ep.id, "") }
                    .onSuccess { res ->
                        routeId = res.routeId
                        proxyUrl = res.proxyUrl
                        if (res.durationMs > 0L) durMs = res.durationMs
                        repo.saveHistory(
                            HubHistoryItem(
                                src = "hongguo",
                                id = series.id,
                                ep = ep.index,
                                epId = ep.id,
                                title = series.title,
                                author = series.actors.firstOrNull().orEmpty(),
                                cover = series.coverUrl,
                                durMs = res.durationMs
                            )
                        )
                    }
                    .onFailure { errMsg = it.message }

                runCatching { repo.hgDanmaku(series.id, ep.id, 0L) }
                    .onSuccess { danmakuList = it.items }
            }
        }
    }

    val mediaHaze = remember { HazeState() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier = Modifier.fillMaxSize()
                .observePlaybackControls(controls)
                .pointerInput(series.id, controls.autoHide) {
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
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressBoosting = true
                        }
                    )
                }
        ) {
            if (proxyUrl != null) {
                ExoVideoPlayer(
                    url = proxyUrl,
                    isActive = isActive,
                    isPlayingRequested = isPlaying,
                    speed = effectiveSpeed,
                    repeatMode = Player.REPEAT_MODE_ONE,
                    seekToMs = seekToMs,
                    initialPositionMs = initialResumeMs,
                    playbackClock = clock,
                    mediaMeta = MediaTrackMeta(
                        id = firstEpId.ifBlank { series.id },
                        title = "${series.title} · 第1集",
                        artist = series.actors.firstOrNull().orEmpty().ifBlank { "红果短剧" },
                        sourceLabel = "红果短剧",
                        artworkUrl = CoreManager.imageUrl("hg", series.coverUrl).orEmpty()
                    ),
                    onPositionUpdate = { p, d ->
                        posMs = p
                        if (p > 0L) state.savedPositions[series.id] = p
                        if (d > 0L) durMs = d
                    },
                    onSeekConsumed = { seekToMs = null },
                    onIsPlayingChanged = { playing -> isPlaying = playing },
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onError = { errMsg = it },
                    modifier = Modifier.fillMaxSize().hazeSource(mediaHaze)
                )
            } else {
                AsyncImage(
                    model = CoreManager.imageUrl("hg", series.coverUrl),
                    contentDescription = series.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().hazeSource(mediaHaze)
                )
            }

            DanmakuOverlay(
                items = danmakuList,
                clock = clock,
                enabled = showDanmaku && isActive,
                opacity = settings.danmakuOpacity,
                speedFactor = settings.danmakuSpeed,
                fontScale = settings.danmakuFontScale,
                areaRatio = settings.danmakuAreaRatio,
                modifier = Modifier.statusBarsPadding().padding(
                    top = if (tabletLayout) 118.dp else 104.dp,
                    bottom = if (tabletLayout) 136.dp else 180.dp
                )
            )

            AnimatedVisibility(
                visible = longPressBoosting,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 108.dp)
            ) {
                SoftLightSurface(shape = CircleShape, onDarkMedia = true, blurRadius = 24.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Default.FastForward, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                        Text("${boostSpeed}x 倍速播放中", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (!isPlaying && errMsg == null) {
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

            if (errMsg != null) {
                SoftLightSurface(
                    shape = RoundedCornerShape(14.dp),
                    onDarkMedia = true,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
                ) {
                    Text(errMsg ?: "", color = Color(0xFFFF6961), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }

            AnimatedVisibility(
                visible = controls.visible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))
                        )
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = if (tabletLayout) 22.dp else 84.dp, top = 40.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val epTotal = detail?.episodes?.size ?: series.episodeCount
                            SoftLightSurface(
                                shape = CircleShape,
                                onDarkMedia = true,
                                tintOverride = c.accent.copy(alpha = 0.86f),
                                blurRadius = 20.dp,
                                modifier = Modifier.clickable(onClick = onOpenEpisodes)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = if (epTotal > 0) "剧集 · 共${epTotal}集" else "进入剧集",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            val metaTag = listOf(series.category, if (series.score.isNotBlank()) "${series.score}分" else "")
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (metaTag.isNotBlank()) {
                                Text(metaTag, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Text(
                            text = series.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(onClick = onOpenEpisodes)
                        )
                        if (series.abstract.isNotBlank()) {
                            Text(
                                text = series.abstract,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        CompactPlayerDock(
                            isPlaying = isPlaying,
                            onTogglePlay = { isPlaying = !isPlaying },
                            posMs = posMs,
                            durMs = durMs,
                            onSeek = { seekToMs = it },
                            menuExpanded = menuExpanded,
                            onToggleMenu = { menuExpanded = !menuExpanded },
                            menuActions = listOf(
                                DockMenuAction("剧集", Icons.Default.List, active = true) {
                                    menuExpanded = false
                                    onOpenEpisodes()
                                },
                                DockMenuAction("评论", Icons.AutoMirrored.Filled.Comment) {
                                    menuExpanded = false
                                    showComments = true
                                },
                                DockMenuAction(if (showDanmaku) "弹幕开" else "弹幕关", Icons.Default.Subtitles, active = showDanmaku) {
                                    showDanmaku = !showDanmaku
                                },
                                DockMenuAction("${speed}x", Icons.Default.Speed) {
                                    menuExpanded = false
                                    showSpeedPicker = true
                                },
                                DockMenuAction("-10s", Icons.Default.Replay10) {
                                    seekToMs = (posMs - 10_000L).coerceAtLeast(0L)
                                },
                                DockMenuAction("+10s", Icons.Default.Forward10) {
                                    seekToMs = (posMs + 10_000L).coerceAtMost(durMs.coerceAtLeast(0L))
                                }
                            ),
                            rightIcon = Icons.Default.List,
                            rightContentDescription = "观看剧集",
                            rightTint = c.accent,
                            onRightClick = onOpenEpisodes
                        )
                    }
                }
            }

            if (showSpeedPicker) {
                SoftLightOptionOverlay(
                    title = "选择播放倍速",
                    options = HG_FEED_SPEED_OPTIONS.map { sp -> "${sp}x" to (sp == speed) },
                    onSelect = { idx ->
                        speed = HG_FEED_SPEED_OPTIONS[idx]
                        showSpeedPicker = false
                    },
                    onDismiss = { showSpeedPicker = false }
                )
            }
        }

        if (showComments) {
            CompositionLocalProvider(LocalHazeState provides mediaHaze) {
                CommentsSheet(
                    title = "短剧评论",
                    imageSrc = "hg",
                    loadInitial = { repo.hgComments(series.id, firstEpId, "") },
                    loadMore = { prev -> repo.hgComments(series.id, firstEpId, prev.cursor) },
                    onDismiss = { showComments = false },
                    overlayPanel = playbackCommentsPanel(sidePanel = tabletLayout, topClearance = DesktopHeaderHeight)
                )
            }
        }
    }
}

@Composable
fun HgSeriesCard(
    series: HgSeries,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 5.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.68f)) {
            AsyncImage(
                model = CoreManager.imageUrl("hg", series.coverUrl),
                contentDescription = series.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (series.score.isNotBlank()) {
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                ) {
                    Text(
                        text = "${series.score}分",
                        color = Color(0xFFFFB74D),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = series.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                color = c.label
            )
            val sub = listOf(series.category, series.displayStatus).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel
                )
            }
        }
    }
}
