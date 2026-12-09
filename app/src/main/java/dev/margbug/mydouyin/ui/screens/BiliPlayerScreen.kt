package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import dev.margbug.mydouyin.ui.components.detectPlaybackTaps
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val BILI_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

@Composable
fun BiliPlayerScreen(
    repo: CoreRepository,
    settings: AppSettings,
    initialBvid: String,
    initialCid: Long = 0L,
    onOpenVideo: (bvid: String, cid: Long) -> Unit,
    onPreferredQnChanged: (Int) -> Unit = {},
    onBack: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val bvid = initialBvid
    var detail by remember { mutableStateOf<BiliDetailResponse?>(null) }
    var currentCid by remember { mutableLongStateOf(initialCid) }
    val clock = remember(bvid, currentCid) { PlaybackClock() }
    var proxyUrl by remember { mutableStateOf<String?>(null) }
    var routeId by remember { mutableStateOf("") }
    var qualities by remember { mutableStateOf<List<BiliQualityOption>>(emptyList()) }
    var currentQn by remember { mutableIntStateOf(settings.biliPreferredQn) }
    var qualityLabel by remember { mutableStateOf("") }
    var danmakuList by remember { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var isPlaying by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var longPressBoosting by remember { mutableStateOf(false) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var seekToMs by remember { mutableStateOf<Long?>(null) }
    var pendingResumeMs by remember { mutableLongStateOf(0L) }
    var fullscreen by remember { mutableStateOf(false) }
    val landscapeWatch = LocalTabletLayout.current && !fullscreen
    var sidebarVisible by remember { mutableStateOf(true) }
    var sidebarTab by remember { mutableStateOf<BiliWatchTab?>(null) }
    var muted by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var showSpeedPicker by remember { mutableStateOf(false) }
    val controls = rememberPlaybackControls(currentCid, showComments || showQualityPicker || showSpeedPicker || menuExpanded)
    var relation by remember { mutableStateOf(BiliRelation()) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var interactionPending by remember { mutableStateOf(false) }
    var showLogin by remember { mutableStateOf(false) }
    var commentsRevision by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var playRequest by remember { mutableIntStateOf(0) }

    val boostSpeed = if (speed >= 2.0f) 3.0f else 2.0f
    val effectiveSpeed = if (longPressBoosting) boostSpeed else speed

    fun setFullscreenMode(fs: Boolean) {
        fullscreen = fs
        activity?.let { act ->
            act.requestedOrientation = if (fs) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (fs) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = fullscreen) {
        setFullscreenMode(false)
    }

    fun releaseStream() {
        val rid = routeId
        routeId = ""
        if (rid.isNotBlank()) {
            kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
        }
    }

    fun loadPart(targetBvid: String, cid: Long, qn: Int, resumePosMs: Long = 0L) {
        if (cid <= 0) return
        val request = ++playRequest
        scope.launch {
            if (request != playRequest) return@launch
            loading = true
            error = null
            releaseStream()
            proxyUrl = null
            currentCid = cid
            pendingResumeMs = resumePosMs
            posMs = resumePosMs
            danmakuList = emptyList()
            runCatching { repo.biliPlay(targetBvid, cid, qn) }
                .onSuccess { res ->
                    if (request != playRequest) {
                        if (res.routeId.isNotBlank()) repo.releaseStream(res.routeId)
                        return@launch
                    }
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
                    qualities = res.acceptQualities
                    currentQn = res.quality
                    qualityLabel = res.qualityLabel
                    durMs = res.durationMs
                    detail?.video?.let { v ->
                        repo.saveHistory(
                            HubHistoryItem(
                                src = "bili",
                                id = v.bvid,
                                cid = cid,
                                title = v.title,
                                author = v.author,
                                cover = v.cover,
                                durMs = res.durationMs
                            )
                        )
                    }
                }
                .onFailure { if (request == playRequest) error = it.message }
            if (request != playRequest) return@launch
            loading = false

            runCatching { repo.biliDanmaku(cid, durMs.coerceAtLeast(300_000L)) }
                .onSuccess { if (request == playRequest) danmakuList = it }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            playRequest++
            releaseStream()
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(bvid) {
        loading = true
        error = null
        runCatching { repo.biliDetail(bvid) }
            .onSuccess { d ->
                detail = d
                relation = d.relation
                val cid = if (initialCid > 0) initialCid else d.pages.firstOrNull()?.cid ?: d.video.cid
                loadPart(bvid, cid, currentQn)
            }
            .onFailure {
                error = it.message
                loading = false
            }
    }

    val containerMod = if (fullscreen) {
        Modifier.fillMaxSize().background(Color.Black)
    } else {
        Modifier.fillMaxSize().background(c.background).systemBarsPadding()
    }

    val playerHaze = remember { HazeState() }
    val pages = detail?.pages.orEmpty()
    val currentPageIdx = pages.indexOfFirst { it.cid == currentCid }
    val defaultTab = if (pages.size > 1 || !detail?.season?.episodes.isNullOrEmpty()) {
        BiliWatchTab.EPISODES
    } else BiliWatchTab.RELATED

    val showVideoComments = {
        if (landscapeWatch) {
            sidebarVisible = true
            sidebarTab = BiliWatchTab.COMMENTS
        } else showComments = true
    }

    fun interact(video: BiliVideo, action: String, enabled: Boolean = true) {
        if (interactionPending) return
        interactionPending = true
        toastMsg = null
        scope.launch {
            try {
                if (!repo.biliAuthStatus().loggedIn) {
                    showLogin = true
                    return@launch
                }
                val response = repo.biliInteract(action, video, enabled)
                if (!response.ok) {
                    toastMsg = "操作未完成，请重试"
                    return@launch
                }
                relation = response.relation.copy(watchLater = response.relation.watchLater ?: relation.watchLater)
                toastMsg = when (action) {
                    "coin" -> "投币成功"
                    "triple" -> "一键三连成功"
                    "favorite" -> if (enabled) "已收藏" else "已取消收藏"
                    "watch_later" -> if (enabled) "已加入稍后再看" else "已从稍后再看移除"
                    else -> null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                toastMsg = failure.message ?: "操作失败，请重试"
            } finally {
                interactionPending = false
            }
        }
    }

    val comments: @Composable (BiliVideo, Modifier, Boolean) -> Unit = { video, modifier, embedded ->
        CompositionLocalProvider(LocalHazeState provides playerHaze) {
            key(video.aid, commentsRevision) {
                CommentsSheet(
                    title = "评论 (${formatCount(video.reply)})",
                    imageSrc = "bili",
                    loadInitial = { repo.biliComments(video.aid) },
                    loadMore = { prev -> repo.biliComments(video.aid, prev.nextOffset) },
                    loadReplies = { cm, reset, page, _ -> repo.biliReplies(video.aid, cm.rpid, if (reset) 1 else page) },
                    onDismiss = { if (embedded) sidebarTab = null else showComments = false },
                    overlayPanel = modifier,
                    showHeader = !embedded,
                    paginationCursor = { it.nextOffset },
                    onLogin = { showLogin = true }
                )
            }
        }
    }

    val videoSurface: @Composable (Modifier) -> Unit = { outerModifier ->
        CompositionLocalProvider(
            LocalHazeState provides playerHaze,
            LocalOnDarkMedia provides true
        ) {
            BoxWithConstraints(outerModifier, contentAlignment = Alignment.Center) {
                val videoSize = if (landscapeWatch && !settings.stretchVideoToFill) {
                    Modifier.width(minOf(maxWidth, maxHeight * (16f / 9f))).aspectRatio(16f / 9f)
                } else Modifier.fillMaxSize()
                Box(
                    modifier = videoSize.clip(RoundedCornerShape(if (landscapeWatch) 12.dp else 0.dp))
                        .background(Color.Black)
                        .observePlaybackControls(controls)
                        .pointerInput(bvid, currentCid, controls.autoHide) {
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
                            val trackMeta = remember(bvid, currentCid, detail?.video?.title) {
                                val v = detail?.video
                                MediaTrackMeta(
                                    id = "${bvid}_${currentCid}",
                                    title = v?.title ?: bvid,
                                    artist = v?.author ?: "哔哩哔哩",
                                    sourceLabel = "B站",
                                    artworkUrl = CoreManager.imageUrl("bili", v?.cover).orEmpty()
                                )
                            }
                            ExoVideoPlayer(
                                url = proxyUrl,
                                isActive = true,
                                isPlayingRequested = isPlaying,
                                speed = effectiveSpeed,
                                volume = if (muted) 0f else 1f,
                                repeatMode = Player.REPEAT_MODE_OFF,
                                seekToMs = seekToMs,
                                initialPositionMs = pendingResumeMs,
                                playbackClock = clock,
                                mediaMeta = trackMeta,
                                onPositionUpdate = { p, d ->
                                    posMs = p
                                    if (d > 0) durMs = d
                                },
                                onSeekConsumed = { seekToMs = null },
                                onIsPlayingChanged = { playing -> isPlaying = playing },
                                onSkipNext = if (currentPageIdx in 0 until pages.lastIndex) {
                                    { loadPart(bvid, pages[currentPageIdx + 1].cid, currentQn) }
                                } else null,
                                onSkipPrevious = if (currentPageIdx > 0) {
                                    { loadPart(bvid, pages[currentPageIdx - 1].cid, currentQn) }
                                } else null,
                                onEnded = {
                                    if (currentPageIdx in 0 until pages.lastIndex) {
                                        loadPart(bvid, pages[currentPageIdx + 1].cid, currentQn)
                                    }
                                },
                                onError = { error = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        DanmakuOverlay(
                            items = danmakuList,
                            clock = clock,
                            enabled = showDanmaku,
                            opacity = settings.danmakuOpacity,
                            speedFactor = settings.danmakuSpeed,
                            fontScale = settings.danmakuFontScale,
                            areaRatio = settings.danmakuAreaRatio
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = longPressBoosting,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 46.dp)
                    ) {
                        SoftLightSurface(shape = CircleShape, onDarkMedia = true, blurRadius = 24.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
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

                    if (loading) {
                        CircularProgressIndicator(color = c.accent, modifier = Modifier.align(Alignment.Center))
                    }
                    if (error != null) {
                        Text(
                            error ?: "",
                            color = Color(0xFFFF6961),
                            modifier = Modifier.align(Alignment.Center).padding(16.dp)
                        )
                    }

                    if (!isPlaying && !loading && error == null) {
                        SoftLightSurface(
                            shape = CircleShape,
                            onDarkMedia = true,
                            blurRadius = 22.dp,
                            modifier = Modifier
                                .size(64.dp)
                                .align(Alignment.Center)
                                .clickable { isPlaying = true }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "播放",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp).align(Alignment.Center)
                            )
                        }
                    }

                    if (controls.visible && !landscapeWatch) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.42f))
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            IconButton(onClick = {
                                if (fullscreen) setFullscreenMode(false) else onBack()
                            }) {
                                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = detail?.video?.title.orEmpty(),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val dockMenuActions = buildList {
                            add(
                                DockMenuAction(
                                    label = "-10s",
                                    icon = Icons.Default.Replay10,
                                    onClick = { seekToMs = (posMs - 10_000L).coerceAtLeast(0L) }
                                )
                            )
                            add(
                                DockMenuAction(
                                    label = "+10s",
                                    icon = Icons.Default.Forward10,
                                    onClick = { seekToMs = (posMs + 10_000L).coerceAtMost(durMs.coerceAtLeast(0L)) }
                                )
                            )
                            if (qualities.isNotEmpty()) {
                                add(
                                    DockMenuAction(
                                        label = qualityLabel.ifBlank { "清晰度" },
                                        icon = Icons.Default.HighQuality,
                                        onClick = {
                                            showQualityPicker = true
                                            menuExpanded = false
                                        }
                                    )
                                )
                            }
                            add(
                                DockMenuAction(
                                    label = "${speed}x",
                                    icon = Icons.Default.Speed,
                                    active = speed != 1.0f,
                                    onClick = {
                                        showSpeedPicker = true
                                        menuExpanded = false
                                    }
                                )
                            )
                            add(
                                DockMenuAction(
                                    label = if (showDanmaku) "弹幕开" else "弹幕关",
                                    icon = Icons.Default.Subtitles,
                                    active = showDanmaku,
                                    onClick = { showDanmaku = !showDanmaku }
                                )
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
                            menuActions = dockMenuActions,
                            rightIcon = if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            rightContentDescription = if (fullscreen) "退出全屏" else "全屏",
                            onRightClick = { setFullscreenMode(!fullscreen) },
                            compact = !fullscreen,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = if (fullscreen) 18.dp else 10.dp, vertical = if (fullscreen) 14.dp else 8.dp)
                        )
                    }
                }
            }
        }
    }

    val videoActions: @Composable (BiliDetailResponse) -> Unit = { d ->
        BiliVideoActions(
            detail = d,
            relation = relation,
            enabled = !interactionPending,
            onLike = { interact(d.video, "like", !relation.liked) },
            onCoin = { interact(d.video, "coin") },
            onFavorite = { interact(d.video, "favorite", !relation.favorited) },
            onTriple = { interact(d.video, "triple") },
            onWatchLater = { interact(d.video, "watch_later", relation.watchLater != true) },
            onComments = showVideoComments.takeUnless { landscapeWatch && sidebarVisible }
        )
    }

    BoxWithConstraints(modifier = containerMod) {
        val sidebarWidth = minOf(350.dp, maxWidth * 0.34f)
        val currentDetail = detail
        Row(
            Modifier.fillMaxSize().then(
                if (landscapeWatch) Modifier.padding(horizontal = 16.dp, vertical = 10.dp) else Modifier
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (landscapeWatch) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FloatingGlass(Modifier.size(36.dp), onMedia = false) {
                            IconButton(onClick = onBack, modifier = Modifier.matchParentSize()) {
                                Icon(Icons.Default.ArrowBackIosNew, "返回", Modifier.size(17.dp), tint = c.label)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(currentDetail?.video?.title ?: "B 站视频", color = c.label,
                                style = MaterialTheme.typography.titleMedium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            currentDetail?.video?.let { video ->
                                val stats = listOf(
                                    "${formatCount(video.view)} 播放",
                                    "${formatCount(video.danmaku)} 弹幕",
                                    video.pubText
                                ).filter(String::isNotBlank).joinToString("  ·  ")
                                Text(stats, color = c.secondaryLabel, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (currentDetail != null) {
                            OutlinedButton(onClick = { sidebarVisible = !sidebarVisible }) {
                                Text(if (sidebarVisible) "收起侧栏" else "展开侧栏")
                            }
                        }
                    }
                }

                videoSurface(when {
                    fullscreen -> Modifier.fillMaxSize()
                    landscapeWatch -> Modifier.fillMaxWidth().weight(1f)
                    else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                })

                if (landscapeWatch) {
                    CompositionLocalProvider(LocalContentColor provides c.label) {
                        BiliWatchControls(
                            playing = isPlaying,
                            position = posMs,
                            duration = durMs,
                            danmakuEnabled = showDanmaku,
                            muted = muted,
                            quality = qualityLabel.takeIf { qualities.isNotEmpty() },
                            speed = speed,
                            onPlay = { isPlaying = !isPlaying },
                            onSeek = { seekToMs = it },
                            onDanmaku = { showDanmaku = !showDanmaku },
                            onMute = { muted = !muted },
                            onQuality = { showQualityPicker = true },
                            onSpeed = { showSpeedPicker = true },
                            onFullscreen = { setFullscreenMode(true) }
                        )
                    }
                    if (currentDetail != null) {
                        Spacer(Modifier.height(6.dp))
                        if (currentDetail.video.desc.isNotBlank() && currentDetail.video.desc.trim() != "-") {
                            Text(currentDetail.video.desc, color = c.secondaryLabel,
                                style = MaterialTheme.typography.bodySmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        videoActions(currentDetail)
                        toastMsg?.let {
                            Text(it, color = c.accent, style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (!fullscreen && !landscapeWatch) {
                    val d = detail
                    if (d != null) {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            item {
                                Text(d.video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.label)
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AsyncImage(
                                        model = CoreManager.imageUrl("bili", d.video.avatar),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(36.dp).clip(CircleShape)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(d.video.author, fontWeight = FontWeight.SemiBold, color = c.label)
                                        Text(
                                            "${formatCount(d.video.view)}播放 · ${formatCount(d.video.danmaku)}弹幕",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.secondaryLabel
                                        )
                                    }
                                }
                                if (d.video.desc.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = d.video.desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.secondaryLabel,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                toastMsg?.let { msg ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(msg, color = c.accent, style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            item { videoActions(d) }

                            if (d.pages.size > 1) {
                                item {
                                    Text("分P选集 (${d.pages.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.label)
                                    Spacer(Modifier.height(6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(d.pages, key = { it.cid }) { p ->
                                            val sel = p.cid == currentCid
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (sel) c.accent else c.cardBackground)
                                                    .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                                    .clickable { loadPart(bvid, p.cid, currentQn) }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text("P${p.index} ${p.part}", color = if (sel) Color.White else c.label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }

                            d.season?.let { season ->
                                if (season.episodes.isNotEmpty()) {
                                    item {
                                        Text("合集 · ${season.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.label)
                                        Spacer(Modifier.height(6.dp))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(season.episodes, key = { it.cid }) { ep ->
                                                val sel = ep.bvid == bvid
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (sel) c.accent else c.cardBackground)
                                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                                        .clickable {
                                                            onOpenVideo(ep.bvid, ep.cid)
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                                ) {
                                                    Text(ep.title, color = if (sel) Color.White else c.label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (d.related.isNotEmpty()) {
                                item {
                                    Text("相关推荐", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.label)
                                }
                                items(d.related, key = { "${it.bvid}_${it.aid}" }) { rel ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .cupertinoPressScale()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(c.cardBackground)
                                            .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                            .clickable {
                                                onOpenVideo(rel.bvid, rel.cid)
                                            }
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AsyncImage(
                                            model = CoreManager.imageUrl("bili", rel.cover),
                                            contentDescription = rel.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(width = 126.dp, height = 76.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(rel.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = c.label)
                                            Text("${rel.author} · ${formatCount(rel.view)}播放", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (landscapeWatch && sidebarVisible && currentDetail != null) {
                BiliWatchSidebar(
                    detail = currentDetail,
                    tab = sidebarTab ?: defaultTab,
                    onSelect = { sidebarTab = it },
                    currentCid = currentCid,
                    danmaku = danmakuList,
                    onOpenVideo = onOpenVideo,
                    onSelectPart = { cid -> if (cid != currentCid) loadPart(bvid, cid, currentQn) },
                    onSeek = { seekToMs = it },
                    onClose = { sidebarVisible = false },
                    modifier = Modifier.width(sidebarWidth).fillMaxHeight(),
                    comments = { comments(currentDetail.video, Modifier.fillMaxSize(), true) }
                )
            }
        }
        if (showQualityPicker && qualities.isNotEmpty()) {
            SoftLightOptionOverlay(
                title = "选择视频清晰度",
                options = qualities.map { opt ->
                    val tag = when {
                        opt.needVip -> " (大会员)"
                        opt.needLogin -> " (需登录)"
                        else -> ""
                    }
                    "${opt.label}$tag" to (opt.qn == currentQn)
                },
                onSelect = { idx ->
                    val next = qualities[idx]
                    showQualityPicker = false
                    onPreferredQnChanged(next.qn)
                    loadPart(bvid, currentCid, next.qn, resumePosMs = posMs)
                },
                onDismiss = { showQualityPicker = false }
            )
        }

        if (showSpeedPicker) {
            SoftLightOptionOverlay(
                title = "选择播放倍速",
                options = BILI_SPEED_OPTIONS.map { sp -> "${sp}x" to (sp == speed) },
                onSelect = { idx ->
                    speed = BILI_SPEED_OPTIONS[idx]
                    showSpeedPicker = false
                },
                onDismiss = { showSpeedPicker = false }
            )
        }
        val commentVideo = detail?.video
        if (!landscapeWatch && showComments && commentVideo != null) {
            comments(commentVideo, playbackCommentsPanel(sidePanel = fullscreen), false)
        }
    }
    if (showLogin) {
        BiliQrLoginDialog(
            repo = repo,
            onSuccess = {
                showLogin = false
                commentsRevision++
                scope.launch {
                    runCatching { repo.biliDetail(bvid) }.onSuccess {
                        detail = it
                        relation = it.relation
                    }
                }
            },
            onDismiss = { showLogin = false }
        )
    }
}

@Composable
private fun BiliWatchControls(
    playing: Boolean,
    position: Long,
    duration: Long,
    danmakuEnabled: Boolean,
    muted: Boolean,
    quality: String?,
    speed: Float,
    onPlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onDanmaku: () -> Unit,
    onMute: () -> Unit,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onFullscreen: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(Modifier.fillMaxWidth()) {
        if (duration > 0) {
            SlimProgressBar(position, duration, c.accent, onSeek = onSeek, idleBarHeight = 2.dp,
                barTouchHeight = 20.dp, trackColor = c.secondaryLabel.copy(alpha = 0.38f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPlay, modifier = Modifier.size(38.dp)) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (playing) "暂停" else "播放")
            }
            Text("${formatDuration(position)} / ${formatDuration(duration)}",
                style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onDanmaku, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Default.Subtitles, if (danmakuEnabled) "关闭弹幕" else "打开弹幕",
                    tint = if (danmakuEnabled) c.accent else c.secondaryLabel, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.weight(1f))
            if (quality != null) TextButton(onClick = onQuality) {
                Text(quality.ifBlank { "画质" }, color = c.label, maxLines = 1)
            }
            TextButton(onClick = onSpeed) {
                Text(if (speed == 1f) "倍速" else "${speed}×", color = c.label, maxLines = 1)
            }
            IconButton(onClick = onMute, modifier = Modifier.size(38.dp)) {
                Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    if (muted) "取消静音" else "静音",
                    modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onFullscreen, modifier = Modifier.size(42.dp)) {
                Icon(Icons.Default.Fullscreen, "全屏", modifier = Modifier.size(21.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BiliVideoActions(
    detail: BiliDetailResponse,
    relation: BiliRelation,
    enabled: Boolean,
    onLike: () -> Unit,
    onCoin: () -> Unit,
    onFavorite: () -> Unit,
    onTriple: () -> Unit,
    onWatchLater: () -> Unit,
    onComments: (() -> Unit)?
) {
    val c = LocalCupertinoColors.current
    val video = detail.video
    val initial = detail.relation
    val later = relation.watchLater == true
    val triple = relation.liked && relation.coins > 0 && relation.favorited
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BiliIconAction(
            Icons.Default.ThumbUp, if (relation.liked) "取消点赞" else "点赞",
            formatCount((video.like + relation.liked.compareTo(initial.liked)).coerceAtLeast(0)),
            relation.liked, enabled, onLike
        )
        BiliIconAction(
            Icons.Default.Toll, "投币",
            formatCount((video.coin + relation.coins - initial.coins).coerceAtLeast(0)),
            relation.coins > 0, enabled, onCoin
        )
        BiliIconAction(
            Icons.Default.Star, if (relation.favorited) "取消收藏" else "收藏",
            formatCount((video.favorite + relation.favorited.compareTo(initial.favorited)).coerceAtLeast(0)),
            relation.favorited, enabled, onFavorite
        )
        Button(
            onClick = onTriple,
            enabled = enabled && !triple,
            colors = ButtonDefaults.buttonColors(
                containerColor = c.accent,
                contentColor = Color(0xFF2E101D),
                disabledContainerColor = c.accent.copy(alpha = 0.27f),
                disabledContentColor = c.label
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Icon(Icons.Default.AutoAwesome, null, Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (triple) "已三连" else "一键三连", maxLines = 1)
        }
        BiliIconAction(
            if (later) Icons.Default.CheckCircle else Icons.Default.WatchLater,
            if (later) "从稍后再看移除" else "加入稍后再看",
            if (later) "已加稍后再看" else "稍后再看", later, enabled, onWatchLater
        )
        if (onComments != null) {
            BiliIconAction(Icons.Default.ChatBubbleOutline, "评论", formatCount(video.reply), false, true, onComments)
        }
    }
}

@Composable
private fun BiliIconAction(
    icon: ImageVector,
    label: String,
    value: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val iconTint = if (active) c.accent else c.secondaryLabel
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, label, Modifier.size(21.dp), tint = if (enabled) iconTint else c.tertiaryLabel)
        Text(value, color = if (active) c.accent else c.label, style = MaterialTheme.typography.labelLarge,
            maxLines = 1)
    }
}
