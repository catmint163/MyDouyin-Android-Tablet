package dev.margbug.mydouyin.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.DouyinLiveMessage
import dev.margbug.mydouyin.core.DouyinLiveTimeline
import dev.margbug.mydouyin.core.DouyinLiveWebSession
import dev.margbug.mydouyin.core.decodeDouyinLiveBatch
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun liveFailureMessage(cause: Throwable, fallback: String): String = when {
    "主播已下播" in cause.message.orEmpty() -> "主播已下播"
    "抖音要求先完成验证" in cause.message.orEmpty() -> "抖音要求先完成验证"
    else -> fallback
}

internal class DouyinLiveSession {
    var messages by mutableStateOf<List<DouyinLiveMessage>>(emptyList())
    var status by mutableStateOf("正在连接直播消息…")
    var page by mutableStateOf<DouyinLiveWebSession?>(null)
    var needsPage by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
    var sendAllowed by mutableStateOf(false)
    var emojis by mutableStateOf<Map<String, String>>(emptyMap())
    val timeline = DouyinLiveTimeline()

    fun append(next: List<DouyinLiveMessage>) {
        timeline.append(next)?.let { messages = it }
    }
}

@Composable
internal fun RefreshDouyinLiveRoom(repo: CoreRepository, webRid: String, active: Boolean, onRefresh: (DyVideo) -> Unit) {
    val update by rememberUpdatedState(onRefresh)
    LaunchedEffect(repo, webRid, active) {
        if (!active || webRid.isBlank()) return@LaunchedEffect
        while (true) {
            delay(20_000)
            try {
                update(repo.dyLiveRoom(webRid))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the last successful snapshot when the room endpoint is unavailable.
            }
        }
    }
}

@Composable
internal fun rememberDouyinLiveSession(repo: CoreRepository, webRid: String, roomId: String): DouyinLiveSession {
    val session = remember(webRid) { DouyinLiveSession() }
    val context = LocalContext.current
    var usePage by remember(webRid, session.attempt) { mutableStateOf(false) }
    LaunchedEffect(repo, webRid, session.attempt) {
        if (webRid.isBlank()) return@LaunchedEffect
        repeat(3) { attempt ->
            val catalog = try {
                repo.dyEmojiCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyMap()
            }
            if (catalog.isNotEmpty()) {
                session.emojis = catalog
                return@LaunchedEffect
            }
            if (attempt < 2) delay(2_000L * (attempt + 1))
        }
    }
    LaunchedEffect(webRid, roomId, session.attempt) {
        if (webRid.isBlank()) return@LaunchedEffect
        session.status = "正在连接直播消息…"
        val authorized = try {
            repo.dySelf().loggedIn
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        session.sendAllowed = authorized
        if (!authorized || roomId.isBlank()) {
            usePage = true
            return@LaunchedEffect
        }
        val visitor = (System.currentTimeMillis() * 1_000_000L).toString()
        var cursor = ""
        var extra = ""
        var failures = 0
        while (true) {
            try {
                val bytes = repo.dyLiveMessages(webRid, roomId, visitor, cursor, extra)
                val batch = withContext(Dispatchers.Default) { decodeDouyinLiveBatch(bytes) }
                session.append(batch.messages)
                check(batch.cursor.isNotBlank())
                cursor = batch.cursor
                extra = batch.extra
                session.status = ""
                failures = 0
                delay(batch.interval)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (++failures >= 2) {
                    usePage = true
                    break
                }
                delay(1250)
            }
        }
    }
    if (usePage || session.needsPage) {
        LaunchedEffect(webRid, session.attempt, usePage) {
            if (webRid.isBlank()) return@LaunchedEffect
            val page = try { DouyinLiveWebSession(context, webRid) } catch (error: Exception) {
                session.status = error.message.orEmpty().ifBlank { "直播网页暂不可用" }
                return@LaunchedEffect
            }
            session.page = page
            try {
                if (usePage) {
                    val start = System.currentTimeMillis()
                    while (true) {
                        val batch = page.read()
                        session.append(batch.messages)
                        session.status = when {
                            batch.connected || batch.messages.isNotEmpty() -> ""
                            System.currentTimeMillis() - start < 22_000 -> "正在连接直播消息…"
                            else -> "直播弹幕未连接"
                        }
                        delay(if (batch.hasMoreFrames) 25 else 350)
                    }
                } else {
                    kotlinx.coroutines.awaitCancellation()
                }
            } finally {
                session.page = null
                page.close()
            }
        }
    }
    return session
}

@Composable
internal fun LiveInteractionPanel(
    session: DouyinLiveSession,
    roomId: String,
    webRid: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCupertinoColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember(webRid) { mutableStateOf("") }
    var sending by remember(webRid) { mutableStateOf(false) }
    var sendStatus by remember(webRid) { mutableStateOf("") }
    val list = rememberLazyListState()
    var followLatest by remember(webRid) { mutableStateOf(true) }
    val newest = session.messages.lastOrNull()?.id
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) followLatest = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 12
        }
    }
    LaunchedEffect(newest) {
        if (followLatest && !list.isScrollInProgress) list.requestScrollToItem(0)
    }
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(colors.cardBackground).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("直播互动", Modifier.weight(1f), color = colors.label, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, "关闭直播互动", Modifier.size(18.dp), tint = colors.secondaryLabel)
            }
        }
        if (session.status.isNotBlank()) {
            Text(session.status, color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
            if (session.status == "直播弹幕未连接") {
                Row {
                    TextButton(onClick = { session.attempt++ }) { Text("重试") }
                    TextButton(onClick = {
                        val uri = Uri.Builder().scheme("https").authority("live.douyin.com").appendPath(webRid).build()
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    }) { Text("官方直播间") }
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            items(session.messages.asReversed(), key = { it.id }) { message ->
                LiveMessageLine(message, session.emojis)
            }
        }
        if (!followLatest) TextButton(onClick = {
            followLatest = true
            list.requestScrollToItem(0)
        }, modifier = Modifier.align(Alignment.End)) { Text("回到最新") }
        HorizontalDivider(color = colors.secondaryLabel.copy(alpha = 0.16f))
        Spacer(Modifier.height(8.dp))
        if (sendStatus.isNotBlank()) Text(sendStatus, color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value = draft, onValueChange = { draft = it }, singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.label),
                cursorBrush = SolidColor(colors.accent),
                decorationBox = { input ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 38.dp)
                        .background(colors.secondaryLabel.copy(alpha = 0.12f), CircleShape)
                        .padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) Text("说点什么…", color = colors.secondaryLabel,
                            style = MaterialTheme.typography.bodySmall)
                        input()
                    }
                })
            val canSend = !sending && draft.isNotBlank() && roomId.isNotBlank()
            IconButton(modifier = Modifier.size(44.dp), enabled = canSend, onClick = {
                val message = draft.trim()
                if (message.codePointCount(0, message.length) > 50) {
                    sendStatus = "最多 50 个字"
                    return@IconButton
                }
                sending = true
                sendStatus = ""
                session.needsPage = true
                scope.launch {
                    try {
                        check(session.sendAllowed) { "请在抖音登录后发送" }
                        val page = kotlinx.coroutines.withTimeoutOrNull(5000) {
                            snapshotFlow { session.page }.first { it != null }
                        } ?: error("直播网页暂不可用")
                        page.send(roomId, message)
                        if (draft.trim() == message) draft = ""
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        sendStatus = failure.message ?: "未收到发送确认"
                    } finally {
                        sending = false
                    }
                }
            }) {
                Box(Modifier.size(34.dp).background(
                    if (canSend) colors.accent else colors.secondaryLabel.copy(alpha = 0.12f), CircleShape
                ), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.Send, if (sending) "发送中" else "发送",
                        Modifier.size(16.dp), tint = if (canSend) Color.White else colors.secondaryLabel)
                }
            }
        }
    }
}

@Composable
private fun LiveMessageLine(message: DouyinLiveMessage, emojis: Map<String, String>) {
    val colors = LocalCupertinoColors.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val badgeStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
    val inline = message.badges.mapIndexed { index, badge ->
        val width = measurer.measure(badge.label, badgeStyle).size.width
        "badge$index" to InlineTextContent(
            Placeholder(
                with(density) { (width.toDp() + 8.dp).toSp() },
                with(density) { 16.dp.toSp() },
                PlaceholderVerticalAlign.TextCenter
            )
        ) {
            val (background, foreground) = when (badge.kind) {
                1L -> Color(0xFF293D60) to Color(0xFFBCD5FF)
                7L -> Color(0xFF582F47) to Color(0xFFFFCFDF)
                else -> Color(0xFF45485D) to Color(0xFFF4F4FF)
            }
            Box(Modifier.fillMaxSize().background(background, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                Text(badge.label, color = foreground, style = badgeStyle, maxLines = 1)
            }
        }
    }.toMap()
    val line = buildAnnotatedString {
        message.badges.forEachIndexed { index, badge ->
            appendInlineContent("badge$index", badge.label)
            append(" ")
        }
        append(message.author.ifBlank { "观众" })
        append("：")
    }
    LiveInlineText(message.text, emojis, MaterialTheme.typography.bodySmall.copy(color = colors.label),
        prefix = line, prefixContent = inline)
}

private val liveEmojiToken = Regex("""\[([^\[\]\r\n]{1,24})]|【([^【】\r\n]{1,24})】""")

@Composable
private fun LiveInlineText(
    text: String,
    emojis: Map<String, String>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    prefix: AnnotatedString = AnnotatedString(""),
    prefixContent: Map<String, InlineTextContent> = emptyMap()
) {
    val inline = prefixContent.toMutableMap()
    val annotated = buildAnnotatedString {
        append(prefix)
        var start = 0
        if (emojis.isNotEmpty()) for (match in liveEmojiToken.findAll(text)) {
            val name = match.groupValues[1].ifBlank { match.groupValues[2] }
            val url = emojis[name] ?: continue
            append(text.substring(start, match.range.first))
            val key = "emoji:$name"
            if (key !in inline) {
                inline[key] = InlineTextContent(Placeholder(1.2.em, 1.2.em, PlaceholderVerticalAlign.TextCenter)) {
                    var failed by remember(url) { mutableStateOf(false) }
                    if (failed) {
                        Text(name, maxLines = 1, overflow = TextOverflow.Clip, style = style)
                    } else {
                        AsyncImage(CoreManager.imageUrl("dy", url), null, modifier = Modifier.fillMaxSize(),
                            onError = { failed = true })
                    }
                }
            }
            appendInlineContent(key, match.value)
            start = match.range.last + 1
        }
        append(text.substring(start))
    }
    Text(annotated, modifier = modifier, style = style, inlineContent = inline,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun LiveDanmakuOverlay(session: DouyinLiveSession, modifier: Modifier = Modifier) {
    val visible = remember(session) { mutableStateListOf<Pair<DouyinLiveMessage, Int>>() }
    DisposableEffect(session) {
        session.timeline.setOverlayEnabled(true)
        onDispose { session.timeline.setOverlayEnabled(false) }
    }
    LaunchedEffect(session) {
        var nextLane = 0
        while (true) {
            val message = session.timeline.nextOverlayMessage()
            if (message == null) {
                delay(120)
            } else {
                visible.add(message to nextLane)
                nextLane = (nextLane + 1) % 5
                delay(520)
            }
        }
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val laneWidth = maxWidth
        for (entry in visible) key(entry.first.id) {
            val (message, lane) = entry
            val progress = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                progress.animateTo(1f, tween(6500, easing = LinearEasing))
                visible.remove(entry)
            }
            LiveInlineText(message.text, session.emojis,
                MaterialTheme.typography.labelLarge.copy(color = Color.White, shadow = Shadow(Color.Black, blurRadius = 5f)),
                Modifier.absoluteOffset {
                IntOffset((laneWidth * (1f - 1.75f * progress.value)).roundToPx(), (lane * 23).dp.roundToPx())
            }.widthIn(max = laneWidth * 0.65f),
                maxLines = 1)
        }
    }
}

@Composable
internal fun DouyinLiveChat(repo: CoreRepository, webRid: String, roomId: String, modifier: Modifier = Modifier) {
    val session = rememberDouyinLiveSession(repo, webRid, roomId)
    LiveDanmakuOverlay(session, modifier.height(118.dp))
}
