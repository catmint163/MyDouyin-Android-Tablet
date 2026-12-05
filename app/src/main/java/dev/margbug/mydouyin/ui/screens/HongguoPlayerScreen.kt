package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import dev.margbug.mydouyin.ui.components.detectPlaybackTaps
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.*
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.CupertinoSheet
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

private val HG_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

@Composable
fun HongguoPlayerScreen(
    repo: CoreRepository,
    settings: AppSettings,
    seriesId: String,
    initialEpisodeIndex: Int = 1,
    onBack: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val activity = context as? Activity
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var detail by remember { mutableStateOf<HgSeriesDetailResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedQuality by remember { mutableStateOf("") }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var widescreenMode by remember { mutableStateOf(false) }
    var showEpisodesSheet by remember { mutableStateOf(false) }
    var activeCommentEpId by remember { mutableStateOf<String?>(null) }
    var activePageIndex by remember { mutableIntStateOf(0) }

    fun setWidescreen(enabled: Boolean) {
        widescreenMode = enabled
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

    DisposableEffect(seriesId) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(seriesId) {
        loading = true
        error = null
        runCatching { repo.hgSeries(seriesId) }
            .onSuccess { d ->
                detail = d
                val idx = d.episodes.indexOfFirst { it.index == initialEpisodeIndex }.coerceAtLeast(0)
                activePageIndex = idx
                if (d.episodes.isEmpty()) error = "暂无可播放剧集"
            }
            .onFailure { error = it.message }
        loading = false
    }

    val eps = detail?.episodes.orEmpty()
    val playerHaze = remember { HazeState() }

    CompositionLocalProvider(
        LocalHazeState provides playerHaze,
        LocalOnDarkMedia provides true
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            when {
                loading -> {
                    CircularProgressIndicator(color = c.accent, modifier = Modifier.align(Alignment.Center))
                }
                error != null && eps.isEmpty() -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp)
                    ) {
                        Text(error ?: "加载失败", color = Color(0xFFFF6961))
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onBack,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                        ) { Text("返回") }
                    }
                }
                else -> {
                    val initIdx = eps.indexOfFirst { it.index == initialEpisodeIndex }.coerceIn(0, (eps.size - 1).coerceAtLeast(0))
                    val pagerState = rememberPagerState(initialPage = initIdx, pageCount = { eps.size })

                    LaunchedEffect(pagerState.currentPage) {
                        activePageIndex = pagerState.currentPage
                    }

                    VerticalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val ep = eps[page]
                        HongguoEpisodePage(
                            repo = repo,
                            settings = settings,
                            series = detail?.series,
                            episode = ep,
                            totalEpisodes = eps.size,
                            isActive = pagerState.currentPage == page,
                            selectedQuality = selectedQuality,
                            onSelectQuality = { q -> selectedQuality = q },
                            speed = speed,
                            onSelectSpeed = { sp -> speed = sp },
                            showDanmaku = showDanmaku,
                            onToggleDanmaku = { showDanmaku = !showDanmaku },
                            widescreenMode = widescreenMode,
                            onToggleWidescreen = { setWidescreen(!widescreenMode) },
                            playerHaze = playerHaze,
                            onOpenEpisodes = { showEpisodesSheet = true },
                            onOpenComments = { activeCommentEpId = ep.id },
                            onSkipNext = if (page < eps.lastIndex) {
                                { scope.launch { pagerState.animateScrollToPage(page + 1) } }
                            } else null,
                            onSkipPrevious = if (page > 0) {
                                { scope.launch { pagerState.animateScrollToPage(page - 1) } }
                            } else null,
                            onBack = {
                                if (widescreenMode) setWidescreen(false) else onBack()
                            }
                        )
                    }

                    if (showEpisodesSheet) {
                        val currentEp = eps.getOrNull(activePageIndex)
                        val epGridState = rememberLazyGridState(
                            initialFirstVisibleItemIndex = (activePageIndex - 4).coerceAtLeast(0)
                        )
                        CupertinoSheet(onDismissRequest = { showEpisodesSheet = false }) {
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(
                                    text = "${detail?.series?.title.orEmpty()} · 共 ${eps.size} 集",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = c.label,
                                    modifier = Modifier.padding(bottom = 12.dp)
                                )
                                LazyVerticalGrid(
                                    state = epGridState,
                                    columns = GridCells.Fixed(if (widescreenMode) 6 else 4),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(bottom = 24.dp),
                                    modifier = Modifier.heightIn(max = if (widescreenMode) 220.dp else 380.dp)
                                ) {
                                    items(eps, key = { it.id }) { ep ->
                                        val selected = ep.id == currentEp?.id
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (selected) c.accent else c.secondaryBackground)
                                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    val idx = eps.indexOfFirst { it.id == ep.id }
                                                    showEpisodesSheet = false
                                                    if (idx >= 0) {
                                                        scope.launch { pagerState.scrollToPage(idx) }
                                                    }
                                                }
                                                .padding(vertical = 10.dp)
                                        ) {
                                            Text(
                                                "第${ep.index}集",
                                                color = if (selected) Color.White else c.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val commentEpId = activeCommentEpId
            if (commentEpId != null) {
                CommentsSheet(
                    title = "短剧评论",
                    imageSrc = "hg",
                    loadInitial = { repo.hgComments(seriesId, commentEpId, "") },
                    loadMore = { prev -> repo.hgComments(seriesId, commentEpId, prev.cursor) },
                    onDismiss = { activeCommentEpId = null },
                    overlayPanel = playbackCommentsPanel(sidePanel = LocalTabletLayout.current || widescreenMode)
                )
            }
        }
    }
}

@Composable
private fun HongguoEpisodePage(
    repo: CoreRepository,
    settings: AppSettings,
    series: HgSeries?,
    episode: HgEpisode,
    totalEpisodes: Int,
    isActive: Boolean,
    selectedQuality: String,
    onSelectQuality: (String) -> Unit,
    speed: Float,
    onSelectSpeed: (Float) -> Unit,
    showDanmaku: Boolean,
    onToggleDanmaku: () -> Unit,
    widescreenMode: Boolean,
    onToggleWidescreen: () -> Unit,
    playerHaze: HazeState,
    onOpenEpisodes: () -> Unit,
    onOpenComments: () -> Unit,
    onSkipNext: (() -> Unit)?,
    onSkipPrevious: (() -> Unit)?,
    onBack: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val clock = remember(episode.id) { PlaybackClock() }

    var proxyUrl by remember(episode.id) { mutableStateOf<String?>(null) }
    var routeId by remember(episode.id) { mutableStateOf("") }
    var qualities by remember(episode.id) { mutableStateOf<List<String>>(emptyList()) }
    var activeQuality by remember(episode.id) { mutableStateOf(selectedQuality) }
    var danmakuList by remember(episode.id) { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var isPlaying by remember(episode.id) { mutableStateOf(true) }
    var longPressBoosting by remember(episode.id) { mutableStateOf(false) }
    var menuExpanded by remember(episode.id) { mutableStateOf(false) }
    var posMs by remember(episode.id) { mutableLongStateOf(0L) }
    var durMs by remember(episode.id) { mutableLongStateOf(episode.durationMs) }
    var seekToMs by remember(episode.id) { mutableStateOf<Long?>(null) }
    var pendingResumeMs by remember(episode.id) { mutableLongStateOf(0L) }
    var videoWidth by remember(episode.id) { mutableIntStateOf(0) }
    var videoHeight by remember(episode.id) { mutableIntStateOf(0) }
    var loadingStream by remember(episode.id) { mutableStateOf(false) }
    var errMsg by remember(episode.id) { mutableStateOf<String?>(null) }
    var showQualityPicker by remember(episode.id) { mutableStateOf(false) }
    var showSpeedPicker by remember(episode.id) { mutableStateOf(false) }

    val controls = rememberPlaybackControls(episode.id, showQualityPicker || showSpeedPicker || menuExpanded)
    val boostSpeed = if (speed >= 2.0f) 3.0f else 2.0f
    val effectiveSpeed = if (longPressBoosting) boostSpeed else speed
    val isWidescreenVideo = videoWidth > 0 && videoHeight > 0 && (videoWidth.toFloat() / videoHeight.toFloat()) > 1.15f

    fun releaseStream() {
        val rid = routeId
        routeId = ""
        if (rid.isNotBlank()) {
            kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
        }
    }

    fun loadStream(quality: String, resumeMs: Long = 0L) {
        scope.launch {
            loadingStream = true
            errMsg = null
            releaseStream()
            proxyUrl = null
            pendingResumeMs = resumeMs
            posMs = resumeMs
            runCatching { repo.hgPlay(episode.id, quality) }
                .onSuccess { res ->
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
                    if (res.qualities.isNotEmpty()) qualities = res.qualities
                    if (res.quality.isNotBlank()) {
                        activeQuality = res.quality
                        onSelectQuality(res.quality)
                    }
                    if (res.durationMs > 0L) durMs = res.durationMs
                    series?.let { s ->
                        repo.saveHistory(
                            HubHistoryItem(
                                src = "hongguo",
                                id = s.id,
                                ep = episode.index,
                                epId = episode.id,
                                title = s.title,
                                author = s.actors.firstOrNull().orEmpty(),
                                cover = s.coverUrl,
                                durMs = res.durationMs
                            )
                        )
                    }
                }
                .onFailure { errMsg = it.message }
            loadingStream = false

            if (danmakuList.isEmpty() && series != null) {
                runCatching { repo.hgDanmaku(series.id, episode.id, 0L) }
                    .onSuccess { danmakuList = it.items }
            }
        }
    }

    DisposableEffect(episode.id) {
        onDispose { releaseStream() }
    }

    LaunchedEffect(isActive, episode.id) {
        if (isActive && proxyUrl == null && !loadingStream) {
            loadStream(selectedQuality)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .observePlaybackControls(controls)
            .pointerInput(episode.id, controls.autoHide) {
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
        Box(modifier = Modifier.fillMaxSize().hazeSource(playerHaze)) {
            if (proxyUrl != null) {
                val trackMeta = remember(episode.id, series?.title) {
                    MediaTrackMeta(
                        id = episode.id,
                        title = "${series?.title ?: "红果短剧"} · 第${episode.index}集",
                        artist = series?.actors?.firstOrNull().orEmpty().ifBlank { "红果短剧" },
                        sourceLabel = "红果短剧",
                        artworkUrl = CoreManager.imageUrl("hg", episode.coverUrl.ifBlank { series?.coverUrl }).orEmpty()
                    )
                }
                ExoVideoPlayer(
                    url = proxyUrl,
                    isActive = isActive,
                    isPlayingRequested = isPlaying,
                    speed = effectiveSpeed,
                    repeatMode = Player.REPEAT_MODE_OFF,
                    seekToMs = seekToMs,
                    initialPositionMs = pendingResumeMs,
                    playbackClock = clock,
                    mediaMeta = trackMeta,
                    onPositionUpdate = { p, d ->
                        posMs = p
                        if (d > 0L) durMs = d
                    },
                    onSeekConsumed = { seekToMs = null },
                    onVideoSizeChanged = { w, h ->
                        videoWidth = w
                        videoHeight = h
                    },
                    onIsPlayingChanged = { playing -> isPlaying = playing },
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onEnded = { onSkipNext?.invoke() },
                    onError = { errMsg = it },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = CoreManager.imageUrl("hg", episode.coverUrl.ifBlank { series?.coverUrl }),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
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
                modifier = if (widescreenMode) {
                    Modifier.padding(top = 24.dp, bottom = 72.dp)
                } else {
                    Modifier.padding(top = 74.dp, bottom = 148.dp)
                }
            )
        }

        AnimatedVisibility(
            visible = longPressBoosting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (widescreenMode) 18.dp else 66.dp)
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

        if (loadingStream && isActive) {
            CircularProgressIndicator(color = c.accent, modifier = Modifier.align(Alignment.Center))
        }

        if (!isPlaying && !loadingStream && errMsg == null) {
            SoftLightSurface(
                shape = CircleShape,
                onDarkMedia = true,
                blurRadius = 22.dp,
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.Center)
                    .clickable { isPlaying = true }
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(36.dp).align(Alignment.Center))
            }
        }

        if (errMsg != null) {
            CupertinoGlassSurface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Text(errMsg ?: "", color = Color(0xFFFF6961))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { loadStream(activeQuality) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                    ) { Text("重试播放") }
                }
            }
        }

        // Top HUD (toggles cleanly via showControls in both portrait AND landscape)
        AnimatedVisibility(
            visible = controls.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CupertinoGlassSurface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.42f),
                    modifier = Modifier.size(40.dp).clickable(onClick = onBack)
                ) {
                    Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp).align(Alignment.Center))
                }
                Spacer(Modifier.width(10.dp))
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.42f),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = series?.title ?: "红果短剧",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "第 ${episode.index} / $totalEpisodes 集 ${episode.title}".trim(),
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isWidescreenVideo || widescreenMode) {
                            IconButton(
                                onClick = onToggleWidescreen,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = if (widescreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = "横屏切换",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating compact 3-piece dock at bottom (hides completely when showControls == false)
        AnimatedVisibility(
            visible = controls.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = if (widescreenMode) 12.dp else 14.dp)
        ) {
            val actions = buildList {
                if (qualities.isNotEmpty()) {
                    add(DockMenuAction(activeQuality.ifBlank { "画质" }, Icons.Default.HighQuality, active = true) {
                        menuExpanded = false
                        showQualityPicker = true
                    })
                }
                add(DockMenuAction("${speed}x", Icons.Default.Speed) {
                    menuExpanded = false
                    showSpeedPicker = true
                })
                add(DockMenuAction(if (showDanmaku) "弹幕开" else "弹幕关", Icons.Default.Subtitles, active = showDanmaku) {
                    onToggleDanmaku()
                })
                add(DockMenuAction("评论", Icons.AutoMirrored.Filled.Comment) {
                    menuExpanded = false
                    onOpenComments()
                })
                add(DockMenuAction("选集(${totalEpisodes})", Icons.Default.List) {
                    menuExpanded = false
                    onOpenEpisodes()
                })
                add(DockMenuAction("-10s", Icons.Default.Replay10) {
                    seekToMs = (posMs - 10_000L).coerceAtLeast(0L)
                })
                add(DockMenuAction("+10s", Icons.Default.Forward10) {
                    seekToMs = (posMs + 10_000L).coerceAtMost(durMs.coerceAtLeast(0L))
                })
                if (isWidescreenVideo || widescreenMode) {
                    add(DockMenuAction(if (widescreenMode) "退出横屏" else "横屏全屏", if (widescreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen) {
                        menuExpanded = false
                        onToggleWidescreen()
                    })
                }
            }

            CompactPlayerDock(
                isPlaying = isPlaying,
                onTogglePlay = { isPlaying = !isPlaying },
                posMs = posMs,
                durMs = durMs,
                onSeek = { seekToMs = it },
                menuExpanded = menuExpanded,
                onToggleMenu = { menuExpanded = !menuExpanded },
                menuActions = actions,
                rightIcon = if (widescreenMode) Icons.Default.FullscreenExit else Icons.Default.List,
                rightContentDescription = if (widescreenMode) "退出横屏" else "选集",
                onRightClick = { if (widescreenMode) onToggleWidescreen() else onOpenEpisodes() }
            )
        }

        if (showQualityPicker && qualities.isNotEmpty()) {
            SoftLightOptionOverlay(
                title = "选择清晰度",
                options = qualities.map { q -> q to (q == activeQuality) },
                onSelect = { idx ->
                    val next = qualities[idx]
                    showQualityPicker = false
                    loadStream(next, resumeMs = posMs)
                },
                onDismiss = { showQualityPicker = false }
            )
        }

        if (showSpeedPicker) {
            SoftLightOptionOverlay(
                title = "选择播放倍速",
                options = HG_SPEED_OPTIONS.map { sp -> "${sp}x" to (sp == speed) },
                onSelect = { idx ->
                    onSelectSpeed(HG_SPEED_OPTIONS[idx])
                    showSpeedPicker = false
                },
                onDismiss = { showSpeedPicker = false }
            )
        }
    }
}
