package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Rational
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import dev.margbug.mydouyin.data.*
import dev.margbug.mydouyin.ui.components.ExoVideoPlayer
import dev.margbug.mydouyin.ui.components.SlimProgressBar
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalPlatformPictureInPicture = compositionLocalOf { false }

private class WatchControls {
    var playing by mutableStateOf(true)
    var speed by mutableFloatStateOf(1f)
    var muted by mutableStateOf(false)
    var audioOnly by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)
    var theater by mutableStateOf(false)
    var clean by mutableStateOf(false)
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    var start by mutableLongStateOf(0)
    var seek by mutableStateOf<Long?>(null)
    var quality by mutableStateOf("")
    var subtitleId by mutableStateOf("")
}

@OptIn(UnstableApi::class)
@Composable
internal fun PlatformWatchScreen(
    card: PlatformCard,
    signedIn: Boolean,
    onLogin: () -> Unit,
    onBack: (() -> Unit)?,
    onOpenRelated: (PlatformCard) -> Unit,
    historyScope: CoroutineScope,
    navigation: @Composable (Modifier) -> Unit = {},
    offlineUrl: String? = null,
    offlineMime: String? = null,
    continuous: Boolean? = null,
    onContinuousChange: (Boolean) -> Unit = {},
    onEnded: () -> Unit = {},
    onFullscreenChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val inPip = LocalPlatformPictureInPicture.current
    val activity = view.context as? Activity
    val canUsePip = activity != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val tiktok = card.source == "tiktok"
    val controls = remember(card.id, offlineUrl) { WatchControls() }
    var client by remember(card.id) { mutableStateOf<PlatformCore?>(null) }
    var detail by remember(card.id) { mutableStateOf<PlatformDetail?>(null) }
    var session by remember(card.id) { mutableStateOf<PlatformPlayback?>(null) }
    var actions by remember(card.id) { mutableStateOf(PlatformActions()) }
    var error by remember(card.id) { mutableStateOf<String?>(null) }
    var detailError by remember(card.id) { mutableStateOf<String?>(null) }
    var retry by remember(card.id) { mutableIntStateOf(0) }
    var detailRetry by remember(card.id) { mutableIntStateOf(0) }
    var interactionBusy by remember(card.id) { mutableStateOf(false) }
    var downloadBusy by remember(card.id) { mutableStateOf(false) }
    var sideVisible by remember(card.id) { mutableStateOf(!tiktok) }
    var relatedSelected by remember(card.id) { mutableStateOf(false) }
    var expandedDescription by remember(card.id) { mutableStateOf(false) }
    var actionsOpen by remember(card.id) { mutableStateOf(false) }
    var triedAlternateQuality by remember(card.id) { mutableStateOf(false) }
    var useWebPlayer by remember(card.id) { mutableStateOf(false) }
    var verificationRequired by remember(card.id) { mutableStateOf(false) }
    var showVerification by remember(card.id) { mutableStateOf(false) }
    var pendingInteraction by remember(card.id) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val video = detail?.card ?: card
    val current = session
    val live = card.isLive || current?.isLive == true
    val offline = offlineUrl != null
    val dataSource = remember(context, offline, current?.headers) {
        if (offline) PlatformDownloads.get(context).offlineDataSource
        else DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(current?.headers.orEmpty()).setReadTimeoutMs(18_000))
    }

    LaunchedEffect(card, retry, controls.quality, offline) {
        if (offline) return@LaunchedEffect
        error = null
        verificationRequired = false
        try {
            val core = PlatformCore.get(context)
            client = core
            val playback = core.play(card, quality = controls.quality)
            if (session == null) controls.start = maxOf(playback.resumePositionSec.toLong(), card.progressSec) * 1_000
            if (playback.durationSec > 0) controls.duration = (playback.durationSec * 1_000).toLong()
            if (playback.qualities.none { it.id == controls.quality } && controls.quality.isNotEmpty()) {
                Toast.makeText(context, "已使用可用画质", Toast.LENGTH_SHORT).show()
            }
            session = playback
            actions = playback.actions
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val message = failure.message.orEmpty()
            verificationRequired = tiktok && failure.requiresTikTokVerification()
            error = when {
                verificationRequired -> "TikTok 要求完成网页验证"
                "http://" in message || "https://" in message || "context canceled" in message ->
                    "视频连接失败，请重试"
                else -> message.ifBlank { "播放失败" }
            }
        }
    }

    LaunchedEffect(card, client, detailRetry) {
        val core = client ?: return@LaunchedEffect
        if (tiktok) return@LaunchedEffect
        detailError = null
        try {
            detail = core.detail(card)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            detailError = failure.message ?: "视频详情加载失败"
        }
    }

    val latestVideo by rememberUpdatedState(video)
    val latestSession by rememberUpdatedState(current)
    val latestCore by rememberUpdatedState(client)
    val latestChromeCallback by rememberUpdatedState(onFullscreenChanged)
    fun saveProgress() {
        val core = latestCore ?: return
        val playback = latestSession ?: return
        val position = controls.position
        val duration = controls.duration
        val media = latestVideo
        if (position < 1_000 || playback.isLive) return
        historyScope.launch { runCatching { core.recordProgress(media, playback.sessionId, position, duration) } }
    }
    LaunchedEffect(current?.sessionId) {
        if (current == null || live) return@LaunchedEffect
        delay(4_000)
        while (true) {
            if (controls.playing) saveProgress()
            delay(10_000)
        }
    }
    DisposableEffect(card.id) {
        onDispose {
            saveProgress()
            latestChromeCallback(false)
        }
    }

    LaunchedEffect(controls.fullscreen, controls.clean) {
        latestChromeCallback(controls.fullscreen || (tiktok && controls.clean))
    }
    DisposableEffect(view, controls.fullscreen) {
        val window = activity?.window
        val controller = if (controls.fullscreen && window != null) WindowCompat.getInsetsController(window, view) else null
        val oldBehavior = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (oldBehavior != null) controller?.systemBarsBehavior = oldBehavior
        }
    }
    fun changeFullscreen(value: Boolean) {
        controls.fullscreen = value
    }
    BackHandler(enabled = useWebPlayer || controls.fullscreen || (sideVisible && tiktok) || onBack != null) {
        when {
            useWebPlayer -> useWebPlayer = false
            controls.fullscreen -> changeFullscreen(false)
            sideVisible && tiktok -> sideVisible = false
            else -> onBack?.invoke()
        }
    }

    fun openLink(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, "无法打开页面", Toast.LENGTH_SHORT).show()
        }
    }
    fun enterPip() {
        val ratio = if (tiktok && video.aspect != "16:9") Rational(9, 16) else Rational(16, 9)
        val entered = runCatching {
            activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build()) == true
        }.getOrDefault(false)
        if (!entered) Toast.makeText(context, "系统暂时无法进入画中画", Toast.LENGTH_SHORT).show()
    }
    fun interact(action: String, enabled: Boolean) {
        if (!signedIn) {
            onLogin()
            return
        }
        val core = client ?: return
        if (interactionBusy) return
        interactionBusy = true
        scope.launch {
            try {
                val result = core.interact(video, action, enabled)
                actions = when (action) {
                    "like" -> actions.copy(liked = result.liked,
                        likeCount = (actions.likeCount + if (result.liked) 1 else -1).coerceAtLeast(0))
                    "collect" -> actions.copy(collected = result.collected)
                    else -> actions.copy(followed = result.followed)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (tiktok && failure.requiresTikTokVerification()) {
                    pendingInteraction = action to enabled
                    showVerification = true
                } else Toast.makeText(context, failure.message ?: "操作失败", Toast.LENGTH_SHORT).show()
            } finally {
                interactionBusy = false
            }
        }
    }
    fun download() {
        val playback = current ?: return
        if (downloadBusy || live) return
        downloadBusy = true
        try {
            val enqueued = PlatformDownloads.get(context).enqueue(video, playback)
            Toast.makeText(context, if (enqueued) "已加入下载列表" else "下载列表已有此视频", Toast.LENGTH_SHORT).show()
        } catch (failure: Exception) {
            Toast.makeText(context, "无法添加下载", Toast.LENGTH_SHORT).show()
        } finally {
            downloadBusy = false
        }
    }

    val subtitle = remember(current?.subtitles, controls.subtitleId) {
        current?.subtitles?.firstOrNull { it.id == controls.subtitleId }?.let { track ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
                .setMimeType(if (track.format == "srt") MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT)
                .setLanguage(track.lang).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
        }
    }
    val stream = offlineUrl ?: current?.streamUrl

    val videoOnly = controls.fullscreen || inPip
    BoxWithConstraints(Modifier.fillMaxSize().background(if (tiktok || videoOnly) Color.Black else MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 720.dp && maxWidth > maxHeight
        val gutter = if (wide && !videoOnly && (onBack != null || tiktok)) TabletRailGutter else 0.dp
        val railAllowed = !videoOnly && (!tiktok || !controls.clean)
        val discussion = !offline && client != null && sideVisible && !videoOnly && !controls.theater
        val sideWidth = (maxWidth * 0.29f).coerceIn(268.dp, 440.dp)
        val playerMaxHeight = maxHeight * if (wide) 0.74f else 0.43f

        Row(Modifier.fillMaxSize().padding(start = if (tiktok && !discussion) 0.dp else gutter)
            .then(if (!tiktok && !videoOnly) Modifier.statusBarsPadding().navigationBarsPadding().padding(end = 12.dp) else Modifier)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!tiktok && !videoOnly) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onBack?.invoke() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                        Column(Modifier.weight(1f)) {
                            Text(video.title, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            val metadata = current?.subtitle?.ifBlank { video.subtitle } ?: video.subtitle
                            if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Box(
                    if (tiktok || videoOnly) Modifier.weight(1f).fillMaxWidth().background(Color.Black)
                    else Modifier.fillMaxWidth().heightIn(max = playerMaxHeight)
                        .aspectRatio(16f / 9f).background(Color.Black)
                ) {
                    if (useWebPlayer) {
                        TikTokEmbeddedPlayer(card.watchUrl(), Modifier.align(Alignment.Center)
                            .fillMaxHeight().aspectRatio(9f / 16f, matchHeightConstraintsFirst = true))
                        TextButton(onClick = {
                            useWebPlayer = false
                            retry++
                        }, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                            Text("返回原生播放")
                        }
                    } else if (stream != null) {
                        ExoVideoPlayer(
                            url = stream, isPlayingRequested = controls.playing, speed = controls.speed,
                            repeatMode = if (tiktok && continuous != true) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF,
                            seekToMs = controls.seek, initialPositionMs = controls.start, useBackgroundService = false,
                            volume = if (controls.muted) 0f else 1f, requestHeaders = current?.headers.orEmpty(),
                            streamMimeType = offlineMime ?: current?.mimeType, subtitle = subtitle,
                            localDataSource = dataSource, audioOnly = controls.audioOnly,
                            onPositionUpdate = { position, duration ->
                                controls.position = position
                                if (duration > 0) controls.duration = duration
                            },
                            onSeekConsumed = { controls.seek = null },
                            onEnded = {
                                controls.playing = false
                                saveProgress()
                                onEnded()
                            },
                            onError = { message ->
                                val alternate = if (tiktok && !triedAlternateQuality) current?.qualities?.lastOrNull {
                                    it.id.isNotBlank() && !it.active
                                } else null
                                if (alternate != null) {
                                    triedAlternateQuality = true
                                    controls.start = controls.position
                                    controls.quality = alternate.id
                                } else error = message
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(Modifier.fillMaxSize().clickable { controls.playing = !controls.playing },
                            contentAlignment = Alignment.Center) {
                            if (!controls.playing) Icon(Icons.Default.PlayArrow, "播放", Modifier.size(58.dp), tint = Color.White)
                            if (controls.audioOnly && controls.playing) Icon(Icons.Default.Headphones, "正在听音频",
                                Modifier.size(58.dp), tint = Color.White)
                        }
                    } else if (error == null) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                    if (error != null && !useWebPlayer) {
                        Column(Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.7f))
                            .padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error.orEmpty(), color = Color.White)
                            if (!offline) Row {
                                if (verificationRequired) {
                                    TextButton(onClick = { showVerification = true }) { Text("前往网页验证") }
                                } else {
                                    TextButton(onClick = { retry++ }) { Text("重试") }
                                    if (tiktok && !live) TextButton(onClick = { useWebPlayer = true }) { Text("网页播放") }
                                }
                            }
                            if (continuous != null) Text("也可以上滑换一条", color = Color.White)
                        }
                    }
                    if (tiktok && onBack != null && !inPip) {
                        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White)
                        }
                    }
                    if (tiktok && !controls.clean && !videoOnly && stream != null && !useWebPlayer) {
                        Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            TikTokAction(if (actions.followed) Icons.Default.PersonRemove else Icons.Default.PersonAdd,
                                if (actions.followed) "已关注" else "关注", actions.followed) { interact("follow", !actions.followed) }
                            if (!live) {
                                TikTokAction(Icons.Default.Favorite, actions.likeCount.takeIf { it > 0 }?.let(::formatCount)
                                    ?: "点赞", actions.liked, if (actions.liked) "取消点赞" else "点赞") {
                                    interact("like", !actions.liked)
                                }
                                TikTokAction(Icons.AutoMirrored.Filled.Comment, actions.commentCount.takeIf { it > 0 }?.let(::formatCount)
                                    ?: "评论", description = "打开评论") { sideVisible = !sideVisible }
                                TikTokAction(Icons.Default.Star, if (actions.collected) "已收藏" else "收藏",
                                    actions.collected) { interact("collect", !actions.collected) }
                            }
                            TikTokAction(Icons.Default.Share, "分享") {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, card.watchUrl())
                                context.startActivity(Intent.createChooser(send, "分享 TikTok"))
                            }
                            TikTokAction(Icons.Default.Headphones, if (controls.audioOnly) "看视频" else "听音频",
                                controls.audioOnly) { controls.audioOnly = !controls.audioOnly }
                            Box {
                                IconButton(onClick = { actionsOpen = true }) {
                                    Icon(Icons.Default.MoreHoriz, "更多", tint = Color.White)
                                }
                                DropdownMenu(expanded = actionsOpen, onDismissRequest = { actionsOpen = false }) {
                                    if (!offline && !live) DropdownMenuItem(text = { Text("下载") },
                                        onClick = { actionsOpen = false; download() })
                                    DropdownMenuItem(text = { Text("浏览器打开") },
                                        onClick = { actionsOpen = false; openLink(card.watchUrl()) })
                                }
                            }
                        }
                    }
                    if (!inPip && !useWebPlayer) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .then(if (tiktok || controls.fullscreen) Modifier.navigationBarsPadding() else Modifier)) {
                        if (tiktok && !controls.clean && !controls.fullscreen) {
                            Column(Modifier.fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                                .padding(start = if (wide) gutter else 14.dp, end = 88.dp, top = 14.dp, bottom = 8.dp)) {
                                Text(video.author, color = Color.White, style = MaterialTheme.typography.titleSmall)
                                Text(video.title, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (expandedDescription) 5 else 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { expandedDescription = !expandedDescription })
                                if (video.title.isNotBlank()) Text("查看翻译", color = Color.White,
                                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.clickable {
                                        openLink(Uri.Builder().scheme("https").authority("translate.google.com")
                                            .appendQueryParameter("sl", "auto").appendQueryParameter("tl", "zh-CN")
                                            .appendQueryParameter("text", video.title).appendQueryParameter("op", "translate")
                                            .build().toString())
                                    }.padding(vertical = 4.dp))
                            }
                        }
                        if (stream != null) WatchDock(controls, current, live, tiktok, offline, continuous,
                            onContinuousChange, ::changeFullscreen, if (canUsePip) ::enterPip else null)
                    }
                }
                if (!tiktok && !videoOnly) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!offline) {
                            TextButton(enabled = !interactionBusy, onClick = { interact("like", !actions.liked) }) {
                                Text(if (actions.liked) "已点赞" else "点赞" + (actions.likeCount.takeIf { it > 0 }
                                    ?.let { " ${formatCount(it)}" }.orEmpty()))
                            }
                            TextButton(enabled = !interactionBusy && !actions.collected,
                                onClick = { interact("collect", true) }) { Text(if (actions.collected) "已加入稍后观看" else "稍后观看") }
                            if (!live) TextButton(enabled = current != null && !downloadBusy, onClick = ::download) { Text("下载") }
                            TextButton(onClick = { sideVisible = !sideVisible; controls.theater = false }) {
                                Text(if (sideVisible) "收起讨论" else "评论与推荐")
                            }
                        }
                        TextButton(onClick = { openLink(card.watchUrl()) }) { Text("浏览器打开") }
                    }
                    val description = detail?.description.orEmpty()
                    if (description.isNotBlank()) {
                        Column(Modifier.fillMaxWidth().heightIn(max = if (wide) 120.dp else 108.dp)
                            .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Text(description, maxLines = if (expandedDescription) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                            if (description.length > 100 || description.count { it == '\n' } > 1) {
                                TextButton(onClick = { expandedDescription = !expandedDescription }) {
                                    Text(if (expandedDescription) "收起" else "展开")
                                }
                            }
                        }
                    }
                    if (!wide && discussion) {
                        PlatformDiscussion(client!!, video, detail, actions, relatedSelected, { relatedSelected = it },
                            { sideVisible = false }, { interact("follow", !actions.followed) },
                            onOpenRelated, detailError, { detailRetry++ }, Modifier.weight(1f))
                    }
                }
            }
            if (discussion && wide) {
                PlatformDiscussion(client!!, video, detail, actions, relatedSelected, { relatedSelected = it },
                    { sideVisible = false }, { interact("follow", !actions.followed) },
                    onOpenRelated, detailError, { detailRetry++ },
                    Modifier.width(sideWidth).fillMaxHeight()
                        .then(if (tiktok) Modifier.statusBarsPadding().navigationBarsPadding()
                            .padding(top = if (onBack == null) DesktopHeaderHeight else 0.dp, end = 12.dp) else Modifier)
                        .padding(start = 10.dp))
            }
        }
        if (discussion && tiktok && !wide) {
            PlatformDiscussion(client!!, video, detail, actions, false, {}, { sideVisible = false },
                { interact("follow", !actions.followed) }, onOpenRelated, detailError, {},
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.58f).navigationBarsPadding())
        }
        if (railAllowed && wide) navigation(Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
    }
    if (showVerification) TikTokVerificationDialog(
        onDismiss = { showVerification = false; pendingInteraction = null },
        onRetry = {
            val action = pendingInteraction
            pendingInteraction = null
            showVerification = false
            if (action != null) interact(action.first, action.second) else retry++
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TikTokEmbeddedPlayer(address: String, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.isForMainFrame && (request.url.scheme != "https" || request.url.host != "www.tiktok.com" ||
                            !request.url.path.orEmpty().startsWith("/player/v1/"))
                }
                loadUrl(Uri.parse(address).buildUpon().appendQueryParameter("autoplay", "1").build().toString())
            }
        },
        onRelease = { view -> view.stopLoading(); view.destroy() }
    )
}

@Composable
private fun TikTokAction(
    icon: ImageVector, label: String, selected: Boolean = false, description: String = label, onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp)) {
        Icon(icon, description, Modifier.size(26.dp), tint = if (selected) MaterialTheme.colorScheme.primary else Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun WatchDock(
    state: WatchControls,
    session: PlatformPlayback?,
    live: Boolean,
    tiktok: Boolean,
    offline: Boolean,
    continuous: Boolean?,
    onContinuousChange: (Boolean) -> Unit,
    onFullscreen: (Boolean) -> Unit,
    onPip: (() -> Unit)?
) {
    Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.76f)).padding(horizontal = 10.dp)) {
        if (!live && state.duration > 0) SlimProgressBar(state.position, state.duration,
            if (tiktok) Color.White else Color(0xFFFF3155), onSeek = { state.seek = it }, barTouchHeight = 18.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (state.duration > 0 && state.position >= state.duration - 300) state.seek = 0
                state.playing = !state.playing
            }) { Icon(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (state.playing) "暂停" else "播放", tint = Color.White) }
            Text(if (live) "直播" else "${formatDuration(state.position)} / ${formatDuration(state.duration)}",
                color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (tiktok) {
                    if (continuous != null) WatchTextButton(if (continuous) "连播开" else "连播关") {
                        onContinuousChange(!continuous)
                    }
                    WatchTextButton(if (state.clean) "退出清屏" else "清屏") { state.clean = !state.clean }
                }
                if (session?.qualities.orEmpty().isNotEmpty()) {
                    WatchMenu(session!!.qualities.firstOrNull { it.active }?.label ?: "画质") {
                        session.qualities.forEach { quality ->
                            DropdownMenuItem(text = { Text(quality.label) }, onClick = {
                                state.start = state.position; state.quality = quality.id; it()
                            })
                        }
                    }
                }
                if (session?.subtitles.orEmpty().isNotEmpty()) WatchMenu("字幕") { close ->
                    DropdownMenuItem(text = { Text("关闭字幕") }, onClick = {
                        state.start = state.position; state.subtitleId = ""; close()
                    })
                    session!!.subtitles.forEach { track ->
                        DropdownMenuItem(text = { Text(track.label) }, onClick = {
                            state.start = state.position; state.subtitleId = track.id; close()
                        })
                    }
                }
                if (!live) WatchMenu(if (state.speed == 1f) "倍速" else "${state.speed}×") { close ->
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                        DropdownMenuItem(text = { Text("${speed}×") }, onClick = { state.speed = speed; close() })
                    }
                }
                if (!tiktok && !offline && !state.fullscreen) {
                    WatchTextButton(if (state.theater) "退出剧场" else "剧场") { state.theater = !state.theater }
                }
                if (onPip != null) IconButton(onClick = onPip) {
                    Icon(Icons.Default.PictureInPictureAlt, "画中画", tint = Color.White)
                }
                IconButton(onClick = { state.muted = !state.muted }) {
                    Icon(if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        if (state.muted) "取消静音" else "静音", tint = Color.White)
                }
            }
            IconButton(onClick = { onFullscreen(!state.fullscreen) }) {
                Icon(if (state.fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    if (state.fullscreen) "退出全屏" else "全屏", tint = Color.White)
            }
        }
    }
}

@Composable
private fun WatchTextButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 9.dp)) {
        Text(label, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun WatchMenu(label: String, options: @Composable (() -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        WatchTextButton(label) { expanded = true }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) { options { expanded = false } }
    }
}

@Composable
private fun PlatformDiscussion(
    core: PlatformCore,
    card: PlatformCard,
    detail: PlatformDetail?,
    actions: PlatformActions,
    related: Boolean,
    onChangeTab: (Boolean) -> Unit,
    onClose: () -> Unit,
    onFollow: () -> Unit,
    onOpenRelated: (PlatformCard) -> Unit,
    detailError: String?,
    onRetryDetail: () -> Unit,
    modifier: Modifier
) {
    val youtube = card.source == "youtube"
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(card.author.ifBlank { if (youtube) "YouTube" else "TikTok" }, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = onFollow) { Text(if (actions.followed) "已关注" else if (youtube) "订阅" else "关注") }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, "关闭讨论") }
            }
            if (youtube) {
                TabRow(selectedTabIndex = if (related) 1 else 0, containerColor = Color.Transparent) {
                    val count = actions.commentCount
                    Tab(!related, onClick = { onChangeTab(false) },
                        text = { Text(if (count > 0) "评论 ${formatCount(count)}" else "评论") })
                    Tab(related, onClick = { onChangeTab(true) }, text = { Text("相关推荐") })
                }
            } else HorizontalDivider()
            if (!related) PlatformCommentList(core, card, Modifier.weight(1f))
            else LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val suggestions = detail?.related.orEmpty().filter { it.id != card.id }.distinctBy { it.id }
                items(suggestions, key = { it.id }) { item -> PlatformMediaCard(core, item, onOpenRelated) }
                if (suggestions.isEmpty()) item {
                    when {
                        detailError != null -> {
                            Text(detailError)
                            TextButton(onClick = onRetryDetail) { Text("重试") }
                        }
                        detail == null -> CircularProgressIndicator()
                        else -> Text("暂无相关推荐")
                    }
                }
            }
        }
    }
}
