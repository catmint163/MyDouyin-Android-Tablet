package dev.margbug.mydouyin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import dev.margbug.mydouyin.ui.components.detectPlaybackTaps
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.data.*
import dev.margbug.mydouyin.ui.components.ExoVideoPlayer
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.components.observePlaybackControls
import dev.margbug.mydouyin.ui.components.rememberPlaybackControls
import dev.margbug.mydouyin.ui.cupertino.GlassIconButton
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun PlatformBrowse(
    mode: AppMode,
    onOpen: (PlatformCard) -> Unit,
    onSearch: () -> Unit,
    section: PlatformSection? = null,
    accountRevision: Int = 0,
    onLogin: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colors = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    var core by remember { mutableStateOf<PlatformCore?>(null) }
    var channels by remember(mode, section) { mutableStateOf<List<PlatformChannel>>(emptyList()) }
    var selected by remember(mode, section) { mutableStateOf(section?.channel.orEmpty()) }
    var feed by remember(mode, section) { mutableStateOf<PlatformFeed?>(null) }
    var error by remember(mode, section) { mutableStateOf<String?>(null) }
    var reload by remember(mode) { mutableIntStateOf(0) }
    var loadingMore by remember(mode) { mutableStateOf(false) }
    var verificationRequired by remember(mode, section) { mutableStateOf(false) }
    var verifying by remember(mode, section) { mutableStateOf(false) }

    LaunchedEffect(mode, section, reload) {
        error = null
        try {
            val client = PlatformCore.get(context)
            core = client
            channels = when (section) {
                PlatformSection.EXPLORE -> client.channels(mode.sourceId)
                    .filter { it.id in setOf("music", "news", "courses", "sports") }
                null -> client.channels(mode.sourceId).filter { it.kind !in setOf("mine", "sources", "disk") }
                else -> listOf(PlatformChannel(section.channel, section.tab.title))
            }
            if (channels.none { it.id == selected }) selected = channels.firstOrNull()?.id.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "来源加载失败"
        }
    }

    LaunchedEffect(core, mode, selected, reload, accountRevision) {
        val client = core ?: return@LaunchedEffect
        if (selected.isBlank()) return@LaunchedEffect
        feed = null
        error = null
        verificationRequired = false
        try {
            feed = client.feed(mode.sourceId, selected)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            verificationRequired = mode == AppMode.TIKTOK && failure.requiresTikTokVerification()
            error = if (verificationRequired) "TikTok 要求完成网页验证" else failure.message ?: "内容加载失败"
        }
    }

    Column(
        Modifier.fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(section?.tab?.title ?: mode.label, style = MaterialTheme.typography.titleLarge, color = colors.label)
            TextButton(onClick = onSearch) { Text("引力场") }
        }
        if (channels.size > 1) {
            FloatingTabs(
                channels.take(8), channels.take(8).indexOfFirst { it.id == selected }, { it.title },
                onSelect = { selected = channels[it].id },
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            )
        }
        val page = feed
        when {
            error != null && page == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty(), color = colors.secondaryLabel)
                    if (onLogin != null && error.orEmpty().contains("登录")) {
                        TextButton(onClick = onLogin) { Text("登录 ${mode.label}") }
                    }
                    TextButton(onClick = {
                        if (verificationRequired) verifying = true else reload++
                    }) { Text(if (verificationRequired) "前往网页验证" else "重试") }
                }
            }
            page == null && (core == null || selected.isNotBlank()) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
            page != null -> {
                val client = core ?: return@Column
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 18.dp)
                ) {
                    val cards = listOfNotNull(page.hero) + page.items
                    items(cards.distinctBy { it.id }) { card -> PlatformMediaCard(client, card, onOpen) }
                    page.shelves.forEachIndexed { index, shelf ->
                        if (shelf.items.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { Text(shelf.title, color = colors.label) }
                            items(shelf.items.distinctBy { it.id }) { card -> PlatformMediaCard(client, card, onOpen) }
                        }
                        if (shelf.hasMore && shelf.cursor.isNotBlank()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                TextButton(enabled = !loadingMore, onClick = {
                                    val channel = selected
                                    loadingMore = true
                                    scope.launch {
                                        try {
                                            val next = client.feed(mode.sourceId, channel, shelf.cursor)
                                            if (selected == channel && feed === page) {
                                                val shelves = page.shelves.toMutableList()
                                                shelves[index] = shelf.copy(
                                                    items = shelf.items + next.items,
                                                    cursor = next.nextCursor,
                                                    hasMore = next.hasMore
                                                )
                                                feed = page.copy(shelves = shelves)
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            error = failure.message ?: "加载更多失败"
                                        } finally {
                                            loadingMore = false
                                        }
                                    }
                                }) { Text("加载更多 ${shelf.title}") }
                            }
                        }
                    }
                    if (cards.isEmpty() && page.shelves.all { it.items.isEmpty() }) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(if (mode == AppMode.TVBOX) "请添加 TVBox 订阅，或在引力场搜索已启用的片源。" else "该频道暂无内容，可在引力场搜索。",
                                color = colors.secondaryLabel)
                        }
                    }
                    if (page.hasMore && page.nextCursor.isNotBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            TextButton(enabled = !loadingMore, onClick = {
                                val channel = selected
                                loadingMore = true
                                scope.launch {
                                    try {
                                        val next = client.feed(mode.sourceId, channel, page.nextCursor)
                                        if (selected == channel && feed === page) {
                                            feed = page.copy(
                                                items = page.items + next.items,
                                                shelves = page.shelves + next.shelves,
                                                nextCursor = next.nextCursor,
                                                hasMore = next.hasMore
                                            )
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "加载更多失败"
                                    } finally {
                                        loadingMore = false
                                    }
                                }
                            }) { Text(if (loadingMore) "加载中…" else "加载更多") }
                        }
                    }
                    error?.let { message ->
                        item(span = { GridItemSpan(maxLineSpan) }) { Text(message, color = colors.secondaryLabel) }
                    }
                }
            }
        }
    }
    if (verifying) TikTokVerificationDialog(onDismiss = { verifying = false }, onRetry = {
        verifying = false
        reload++
    })
}

@Composable
internal fun PlatformMediaCard(core: PlatformCore, card: PlatformCard, onOpen: (PlatformCard) -> Unit) {
    val youtube = card.source == "youtube"
    DesktopMediaCard("", core.imageUrl(card).orEmpty(), card.title,
        if (youtube) card.author else card.author.ifBlank { card.subtitle }, { onOpen(card) }, card.coverRatio,
        duration = card.youtubeDuration, secondaryMetadata = card.subtitle.takeIf { youtube })
}

internal val PlatformCard.youtubeDuration: String?
    get() = if (source != "youtube") null else badge.ifBlank {
        if (isLive) "直播" else if (durationSec > 0) formatDuration(durationSec * 1_000) else ""
    }.ifBlank { null }

@Composable
internal fun PlatformConfiguration(mode: AppMode, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subscription = mode == AppMode.TVBOX
    var address by remember { mutableStateOf(if (subscription) "" else PlatformCore.proxy(context)) }
    var name by remember { mutableStateOf("") }
    var list by remember { mutableStateOf(emptyList<PlatformSubscription>()) }
    var active by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun refreshSubscriptions() {
        val (subscriptions, activeId) = PlatformCore.get(context).subscriptions()
        list = subscriptions
        active = activeId
    }

    fun perform(task: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                task()
                onSaved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "保存失败"
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(subscription) {
        if (subscription) {
            try {
                refreshSubscriptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (mode) {
            AppMode.TVBOX -> "TVBox 订阅"
            else -> "海外网络代理"
        }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (subscription) {
                    list.take(4).forEach { item ->
                        TextButton(enabled = !busy && item.id != active, onClick = {
                            perform {
                                PlatformCore.get(context).activateSubscription(item.id)
                                refreshSubscriptions()
                            }
                        }) { Text(item.name.ifBlank { item.id } + if (item.id == active) " · 已启用" else "") }
                    }
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("订阅名称（可选）") })
                }
                OutlinedTextField(address, { address = it }, singleLine = true,
                    label = { Text(if (subscription) "订阅 URL" else "HTTP 或 SOCKS5，留空使用默认网络") })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (!subscription || address.isNotBlank()),
                onClick = {
                    perform {
                        if (subscription) {
                            PlatformCore.get(context).addSubscription(name, address.trim())
                            address = ""
                            name = ""
                            refreshSubscriptions()
                        } else {
                            PlatformCore.saveProxy(context, address)
                            onDismiss()
                        }
                    }
                }
            ) { Text(if (subscription) "添加订阅" else "保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
internal fun PlatformVideoPlayer(card: PlatformCard, historyScope: CoroutineScope, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalCupertinoColors.current
    val haze = remember { HazeState() }
    var core by remember(card) { mutableStateOf<PlatformCore?>(null) }
    var detail by remember(card) { mutableStateOf<PlatformDetail?>(null) }
    var routeIndex by remember(card) { mutableIntStateOf(0) }
    var episodeIndex by remember(card) { mutableIntStateOf(0) }
    var playback by remember(card) { mutableStateOf<PlatformPlayback?>(null) }
    var error by remember(card) { mutableStateOf<String?>(null) }
    var isPlaying by remember(card) { mutableStateOf(true) }
    var position by remember(card) { mutableLongStateOf(0L) }
    var duration by remember(card) { mutableLongStateOf(0L) }
    var seek by remember(card) { mutableStateOf<Long?>(null) }
    var speed by remember(card) { mutableFloatStateOf(1f) }
    var quality by remember(card) { mutableStateOf("") }
    var resumeAfterQuality by remember(card) { mutableStateOf<Long?>(null) }
    var picker by remember(card) { mutableStateOf("") }
    var retry by remember(card) { mutableIntStateOf(0) }
    val controls = rememberPlaybackControls(card.id, picker.isNotEmpty())
    val route = detail?.routes?.getOrNull(routeIndex)
    val dongpian = card.source == AppMode.DONGPIAN.sourceId
    val saveProgress by rememberUpdatedState(newValue = {
        val client = core
        val session = playback
        val at = position
        val length = duration
        if (dongpian && client != null && session != null && !session.isLive && at >= 1_000L) {
            historyScope.launch { runCatching { client.recordProgress(card, session.sessionId, at, length) } }
        }
    })
    DisposableEffect(card) { onDispose { saveProgress() } }
    LaunchedEffect(playback?.sessionId) {
        if (!dongpian || playback == null) return@LaunchedEffect
        while (true) {
            delay(10_000L)
            if (isPlaying) saveProgress()
        }
    }

    BackHandler(enabled = picker.isEmpty(), onBack = onBack)
    LaunchedEffect(card, retry) {
        error = null
        try {
            val client = PlatformCore.get(context)
            // These sources resolve their own video details in /play and have no episode picker.
            detail = if (card.source == "youtube" || card.source == "tiktok") null else client.detail(card)
            if (dongpian) {
                val episodes = detail?.routes?.getOrNull(routeIndex)?.episodes.orEmpty()
                if (episodeIndex !in episodes.indices || retry == 0) {
                    episodeIndex = detail?.resumeEpisodeIndex?.takeIf { it in episodes.indices } ?: 0
                }
            }
            core = client
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Some streams can play directly even when detail is not exposed (for example live cards).
            if (!card.isLive) error = failure.message ?: "无法打开视频"
            else core = PlatformCore.get(context)
        }
    }
    LaunchedEffect(card, core, detail, routeIndex, episodeIndex, quality) {
        val client = core ?: return@LaunchedEffect
        playback = null
        error = null
        try {
            val session = client.play(card, route, route?.episodes?.getOrNull(episodeIndex), quality)
            position = resumeAfterQuality ?: (session.resumePositionSec * 1_000).toLong()
            resumeAfterQuality = null
            duration = (session.durationSec * 1_000).toLong()
            playback = session
            isPlaying = true
            controls.reveal()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "播放失败"
        }
    }

    CompositionLocalProvider(LocalHazeState provides haze) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).observePlaybackControls(controls)
                .pointerInput(card.id, controls.autoHide) {
                    detectPlaybackTaps(
                        controls,
                        onTogglePlayback = { isPlaying = !isPlaying }
                    )
                }
        ) {
            val session = playback
            Box(Modifier.fillMaxSize().hazeSource(haze), contentAlignment = Alignment.Center) {
                if (session != null) {
                    ExoVideoPlayer(
                        url = session.streamUrl,
                        isPlayingRequested = isPlaying,
                        speed = speed,
                        repeatMode = Player.REPEAT_MODE_OFF,
                        seekToMs = seek,
                        initialPositionMs = position,
                        useBackgroundService = false,
                        requestHeaders = session.headers,
                        streamMimeType = when (session.streamType.lowercase()) {
                            "hls" -> MimeTypes.APPLICATION_M3U8
                            "dash" -> MimeTypes.APPLICATION_MPD
                            else -> null
                        },
                        onPositionUpdate = { at, length -> position = at; if (length > 0L) duration = length },
                        onSeekConsumed = { seek = null },
                        onError = { error = it },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (error == null) {
                    CircularProgressIndicator(color = colors.accent)
                }
            }
            GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", onBack,
                Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp), tint = Color.White, onMedia = true)
            if (error != null) {
                Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty(), color = Color.White)
                    TextButton(onClick = { core = null; playback = null; retry++ }) { Text("重试") }
                }
            }
            if (controls.visible && session != null) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                        .navigationBarsPadding().padding(12.dp)
                ) {
                    Text(card.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Row {
                        if ((detail?.routes?.size ?: 0) > 1) TextButton(onClick = { picker = "线路" }) { Text("线路", color = Color.White) }
                        if ((route?.episodes?.size ?: 0) > 1) TextButton(onClick = { picker = "选集" }) { Text("选集", color = Color.White) }
                        if (dongpian && session.qualities.size > 1) TextButton(onClick = { picker = "画质" }) {
                            Text(session.qualities.firstOrNull { it.active }?.label ?: "画质", color = Color.White)
                        }
                    }
                    FeedPlaybackDock(
                        isPlaying, position, if (card.isLive) 0L else duration, false, speed, false,
                        onTogglePlay = { isPlaying = !isPlaying },
                        onSeek = { seek = it },
                        onToggleDanmaku = null,
                        onSpeed = { picker = "倍速" },
                        onFullscreen = null
                    )
                }
            }
            if (picker.isNotEmpty()) {
                val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
                val options = when (picker) {
                    "线路" -> detail?.routes.orEmpty().mapIndexed { index, item -> item.name.ifBlank { "线路 ${index + 1}" } to (index == routeIndex) }
                    "选集" -> route?.episodes.orEmpty().mapIndexed { index, item -> item.title.ifBlank { "第 ${index + 1} 集" } to (index == episodeIndex) }
                    "画质" -> playback?.qualities.orEmpty().map { it.label to it.active }
                    else -> speeds.map { "${it}×" to (it == speed) }
                }
                SoftLightOptionOverlay(picker, options, onSelect = { index ->
                    when (picker) {
                        "线路" -> if (routeIndex != index) {
                            saveProgress()
                            routeIndex = index
                            episodeIndex = 0
                            quality = ""
                        }
                        "选集" -> if (episodeIndex != index) {
                            saveProgress()
                            episodeIndex = index
                            quality = ""
                        }
                        "画质" -> playback?.qualities?.getOrNull(index)?.takeUnless { it.active }?.let {
                            resumeAfterQuality = position
                            quality = it.id
                        }
                        else -> speed = speeds[index]
                    }
                    picker = ""
                    controls.reveal()
                }, onDismiss = { picker = ""; controls.reveal() })
            }
        }
    }
}
