package dev.margbug.mydouyin.ui.screens

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.BiliLiveRoom
import dev.margbug.mydouyin.data.model.BiliVideo
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.ExoVideoPlayer
import dev.margbug.mydouyin.ui.components.observePlaybackControls
import dev.margbug.mydouyin.ui.components.rememberPlaybackControls
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.BiliSessionState
import dev.margbug.mydouyin.ui.state.BiliSubTab
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

@Composable
fun BiliScreen(
    repo: CoreRepository,
    state: BiliSessionState,
    refreshSignal: Int = 0,
    showSubTabs: Boolean = true,
    onFullScreenOverlayChange: (Boolean) -> Unit = {},
    onOpenVideo: (bvid: String, cid: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val tabletLayout = LocalTabletLayout.current
    val scope = rememberCoroutineScope()

    fun currentQueryKey() = "${state.activeTab}_${state.selectedRegionTid}_${state.selectedRankRid}"

    fun loadData(reset: Boolean) {
        if (state.loading && !reset) return
        scope.launch {
            state.loading = true
            state.error = null
            val nextPage = if (reset) 1 else state.page + 1
            runCatching {
                if (state.homePartitions.isEmpty()) {
                    val parts = repo.biliPartitions()
                    state.homePartitions = parts.home.filter { it.id != 0 }
                    state.rankPartitions = parts.rank
                    if (state.homePartitions.isNotEmpty() && state.selectedRegionTid == 1005) {
                        state.selectedRegionTid = state.homePartitions.first().id
                    }
                }
                when (state.activeTab) {
                    BiliSubTab.RECOMMEND -> {
                        val list = repo.biliRecommend(nextPage)
                        if (reset) {
                            state.videos = list
                        } else {
                            val seen = state.videos.mapTo(HashSet()) { "${it.bvid}_${it.aid}" }
                            state.videos = state.videos + list.filter { "${it.bvid}_${it.aid}" !in seen }
                        }
                    }
                    BiliSubTab.REGION -> {
                        val res = repo.biliRegion(state.selectedRegionTid, nextPage)
                        if (reset) {
                            state.videos = res.items
                        } else {
                            val seen = state.videos.mapTo(HashSet()) { "${it.bvid}_${it.aid}" }
                            state.videos = state.videos + res.items.filter { "${it.bvid}_${it.aid}" !in seen }
                        }
                    }
                    BiliSubTab.POPULAR -> {
                        val res = repo.biliPopular(nextPage)
                        if (reset) {
                            state.videos = res.items
                        } else {
                            val seen = state.videos.mapTo(HashSet()) { "${it.bvid}_${it.aid}" }
                            state.videos = state.videos + res.items.filter { "${it.bvid}_${it.aid}" !in seen }
                        }
                    }
                    BiliSubTab.RANK -> {
                        state.videos = repo.biliRanking(state.selectedRankRid)
                    }
                    BiliSubTab.LIVE -> {
                        val res = repo.biliLiveRecommend(nextPage)
                        if (reset) {
                            state.liveRooms = res.items
                        } else {
                            val seen = state.liveRooms.mapTo(HashSet()) { it.roomId }
                            state.liveRooms = state.liveRooms + res.items.filter { it.roomId !in seen }
                        }
                    }
                }
                state.page = nextPage
                state.loadedKey = currentQueryKey()
                if (reset) {
                    if (state.activeTab == BiliSubTab.LIVE) state.liveGridState.scrollToItem(0)
                    else state.gridState.scrollToItem(0)
                }
            }.onFailure { state.error = it.message }
            state.loading = false
        }
    }

    LaunchedEffect(state.gridState, state.videos.size, state.activeTab) {
        if (state.activeTab != BiliSubTab.RANK && state.activeTab != BiliSubTab.LIVE && state.videos.isNotEmpty()) {
            snapshotFlow { state.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastIdx ->
                    if (lastIdx >= state.videos.size - 4 && !state.loading) {
                        loadData(reset = false)
                    }
                }
        }
    }

    LaunchedEffect(state.liveGridState, state.liveRooms.size, state.activeTab) {
        if (state.activeTab == BiliSubTab.LIVE && state.liveRooms.isNotEmpty()) {
            snapshotFlow { state.liveGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastIdx ->
                    if (lastIdx >= state.liveRooms.size - 4 && !state.loading) {
                        loadData(reset = false)
                    }
                }
        }
    }

    LaunchedEffect(state.activeTab, state.selectedRegionTid, state.selectedRankRid) {
        if (state.loadedKey != currentQueryKey()) {
            state.videos = emptyList()
            state.liveRooms = emptyList()
            loadData(reset = true)
        }
    }

    LaunchedEffect(refreshSignal) {
        if (refreshSignal > state.lastRefreshSignal) {
            state.lastRefreshSignal = refreshSignal
            state.videos = emptyList()
            state.liveRooms = emptyList()
            loadData(reset = true)
        }
    }

    LaunchedEffect(state.activeLiveRoom) {
        onFullScreenOverlayChange(state.activeLiveRoom != null)
    }

    DisposableEffect(Unit) {
        onDispose { onFullScreenOverlayChange(false) }
    }

    state.activeLiveRoom?.let { room ->
        BiliLiveOverlay(
            repo = repo,
            room = room,
            onClose = { state.activeLiveRoom = null }
        )
        return
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTopPad by animateDpAsState(
        targetValue = if (showSubTabs) statusTop + 106.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "biliContentTopPad"
    )
    val floatingBottomPad = navBottom + if (tabletLayout) 20.dp else 100.dp

    Box(modifier = modifier.fillMaxSize().background(c.background)) {
        Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
            if (state.activeTab == BiliSubTab.REGION && state.homePartitions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    items(state.homePartitions, key = { it.id }) { p ->
                        val sel = p.id == state.selectedRegionTid
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (sel) c.accent else c.cardBackground)
                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                .clickable { state.selectedRegionTid = p.id }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(p.name, color = if (sel) Color.White else c.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else if (state.activeTab == BiliSubTab.RANK && state.rankPartitions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    items(state.rankPartitions, key = { it.id }) { p ->
                        val sel = p.id == state.selectedRankRid
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (sel) c.accent else c.cardBackground)
                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                .clickable { state.selectedRankRid = p.id }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(p.name, color = if (sel) Color.White else c.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (state.loading && state.videos.isEmpty() && state.liveRooms.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.accent)
                }
            } else if (state.error != null && state.videos.isEmpty() && state.liveRooms.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.error ?: "加载失败", color = c.secondaryLabel, modifier = Modifier.padding(16.dp))
                        Button(
                            onClick = { loadData(true) },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                        ) { Text("重试") }
                    }
                }
            } else if (state.activeTab == BiliSubTab.LIVE) {
                LazyVerticalGrid(
                    state = state.liveGridState,
                    columns = if (tabletLayout) GridCells.Adaptive(180.dp) else GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.liveRooms, key = { it.roomId }) { rm ->
                        BiliLiveCard(room = rm, onClick = { state.activeLiveRoom = rm })
                    }
                    if (state.liveRooms.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            ) {
                                if (state.loading) {
                                    CircularProgressIndicator(color = c.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                } else {
                                    TextButton(onClick = { loadData(false) }) {
                                        Text("加载更多直播", color = c.systemBlue)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = state.gridState,
                    columns = if (tabletLayout) GridCells.Adaptive(180.dp) else GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.videos, key = { "${it.bvid}_${it.aid}" }) { v ->
                        BiliVideoCard(video = v, onClick = { onOpenVideo(v.bvid, v.cid) })
                    }
                    if (state.activeTab != BiliSubTab.RANK && state.videos.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            ) {
                                if (state.loading) {
                                    CircularProgressIndicator(color = c.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                } else {
                                    TextButton(onClick = { loadData(false) }) {
                                        Text("加载更多", color = c.systemBlue)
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
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 58.dp, start = 14.dp, end = 14.dp)
        ) {
            FloatingTabs(
                items = BiliSubTab.entries,
                selectedIndex = state.activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { state.activeTab = BiliSubTab.entries[it] },
                modifier = if (tabletLayout) Modifier.width(360.dp) else Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun BiliVideoCard(
    video: BiliVideo,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            AsyncImage(
                model = CoreManager.imageUrl("bili", video.cover),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (video.durationMs > 0) {
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = video.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = c.label
            )
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = video.author,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatCount(video.view),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel
                )
            }
        }
    }
}

@Composable
private fun BiliLiveCard(
    room: BiliLiveRoom,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            AsyncImage(
                model = CoreManager.imageUrl("bili", room.cover),
                contentDescription = room.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            CupertinoGlassSurface(
                shape = RoundedCornerShape(6.dp),
                color = c.accent.copy(alpha = 0.88f),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    text = room.areaName.ifBlank { "直播" },
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(room.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = c.label)
            Text("${room.uname} · ${formatCount(room.online)}人气", maxLines = 1, style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
        }
    }
}

@Composable
private fun BiliLiveOverlay(
    repo: CoreRepository,
    room: BiliLiveRoom,
    onClose: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val activity = LocalActivity.current
    var fullscreen by remember { mutableStateOf(false) }
    var isPlaying by remember(room.roomId) { mutableStateOf(true) }
    var proxyUrl by remember(room.roomId) { mutableStateOf<String?>(null) }
    var routeId by remember(room.roomId) { mutableStateOf("") }
    var err by remember(room.roomId) { mutableStateOf<String?>(null) }
    var reloadTrigger by remember(room.roomId) { mutableIntStateOf(0) }
    val liveControls = rememberPlaybackControls(room.roomId)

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

    BackHandler {
        if (fullscreen) setFullscreen(false) else onClose()
    }

    DisposableEffect(room.roomId) {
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

    LaunchedEffect(room.roomId, reloadTrigger) {
        err = null
        runCatching { repo.biliLivePlay(room.roomId) }
            .onSuccess {
                routeId = it.routeId
                proxyUrl = it.proxyUrl
            }
            .onFailure { err = it.message }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .observePlaybackControls(liveControls)
            .pointerInput(room.roomId, liveControls.autoHide) {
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
                repeatMode = Player.REPEAT_MODE_OFF,
                mediaMeta = MediaTrackMeta(
                    id = room.roomId.toString(),
                    title = room.title,
                    artist = room.uname,
                    sourceLabel = "B站直播",
                    artworkUrl = CoreManager.imageUrl("bili", room.cover).orEmpty()
                ),
                onIsPlayingChanged = { isPlaying = it },
                onError = { err = it },
                modifier = Modifier.fillMaxSize()
            )
        } else if (err == null) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        if (!isPlaying && err == null) {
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

        AnimatedVisibility(
            visible = liveControls.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            SoftLightSurface(
                shape = RoundedCornerShape(22.dp),
                onDarkMedia = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(onClick = { if (fullscreen) setFullscreen(false) else onClose() }) {
                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(room.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(room.uname, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { setFullscreen(!fullscreen) }) {
                        Icon(
                            imageVector = if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "横屏切换",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        if (err != null) {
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
}
