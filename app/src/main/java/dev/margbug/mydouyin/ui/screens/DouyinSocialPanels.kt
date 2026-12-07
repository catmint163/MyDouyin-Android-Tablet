package dev.margbug.mydouyin.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.DouyinWebBridge
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DyChat
import dev.margbug.mydouyin.data.model.DyContact
import dev.margbug.mydouyin.data.model.DyMessage
import dev.margbug.mydouyin.data.model.DyNotice
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.formatRelativeDate
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSurface
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalLiquidGlassEnabled
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.function.Consumer

internal val LocalDouyinSignedIn = compositionLocalOf { false }
internal val LocalOpenDouyinLogin = compositionLocalOf<(() -> Unit)?> { null }

internal enum class DouyinInbox(val title: String) { MESSAGES("消息"), NOTICES("通知") }

internal fun Context.copyDouyinLink(link: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("抖音链接", link))
    toast("已复制链接")
}

internal fun Context.openDouyinLink(link: Uri) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, link)) }.onFailure { toast("无法打开浏览器") }
}

internal fun Context.toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun DouyinShareDialog(
    repo: CoreRepository,
    video: DyVideo,
    link: Uri,
    download: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val signedIn = LocalDouyinSignedIn.current
    val login = LocalOpenDouyinLogin.current
    val colors = LocalCupertinoColors.current
    var contacts by remember { mutableStateOf<List<DyContact>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf<DyContact?>(null) }
    var sent by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sharePage by remember(link) { mutableStateOf<WebView?>(null) }
    var sendError by remember(link) { mutableStateOf<String?>(null) }
    LaunchedEffect(attempt, signedIn) {
        if (!signedIn || video.isLive) return@LaunchedEffect
        error = null
        try { contacts = repo.dyShareContacts() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "无法读取分享联系人" }
    }

    SocialDialog("分享给朋友", 400, onDismiss = { if (sending == null) onDismiss() }, background = {
        if (signedIn && !video.isLive) {
            AndroidView(
                factory = { DouyinWebBridge.prepareSharePage(it, link).also { page -> sharePage = page } },
                modifier = Modifier.matchParentSize().requiredSizeIn(minWidth = 1024.dp, minHeight = 560.dp).alpha(0.01f),
                onReset = null,
                onRelease = { page ->
                    sharePage = null
                    page.stopLoading()
                    page.destroy()
                }
            )
        }
    }) {
        when {
            video.isLive -> Text("分享直播间链接", color = colors.secondaryLabel, modifier = Modifier.padding(16.dp))
            !signedIn -> SocialLogin { onDismiss(); login?.invoke() }
            else -> {
                ShareContactSearch(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                when {
                    error != null -> SocialStatus(error.orEmpty(), onRetry = { attempt++ })
                    contacts == null -> SocialStatus("正在读取联系人…", loading = true)
                    else -> {
                        val filtered = contacts.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
                        if (filtered.isEmpty()) SocialStatus(if (query.isBlank()) "暂无可分享的会话" else "没有匹配的会话")
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            items(filtered, key = { "${it.group}:${it.id}" }) { contact ->
                                val key = "${contact.group}:${contact.id}"
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ContactAvatar(contact, Modifier.size(36.dp))
                                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                        Text(contact.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        if (contact.group) ConversationKind("群聊")
                                    }
                                    FilledTonalButton(
                                        enabled = sharePage != null && sending == null && key !in sent,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = colors.accent.copy(alpha = 0.15f), contentColor = colors.label
                                        ),
                                        onClick = {
                                            val page = sharePage ?: return@FilledTonalButton
                                            sending = contact
                                            sendError = null
                                            scope.launch {
                                                try {
                                                    DouyinWebBridge.shareTo(page, link, contact, contacts.orEmpty())
                                                    sent = sent + key
                                                    context.toast("已分享给${contact.name}")
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (failure: Exception) {
                                                    sendError = failure.message ?: "分享失败"
                                                } finally { sending = null }
                                            }
                                        }
                                    ) {
                                        Text(when { key in sent -> "已分享"; sending == contact -> "发送中"; else -> "分享" })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (sending != null) Text("正在通过抖音发送…", Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = colors.secondaryLabel, style = MaterialTheme.typography.bodySmall)
        sendError?.let {
            Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = colors.systemRed,
                style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider(color = colors.separator)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { context.copyDouyinLink(link.toString()) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Link, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("复制链接")
            }
            if (download != null) IconButton(onClick = download) { Icon(Icons.Default.Download, "下载作品") }
            IconButton(onClick = { context.openDouyinLink(link) }) { Icon(Icons.Default.Language, "在浏览器中打开") }
            IconButton(onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, link.toString())
                }
                context.startActivity(Intent.createChooser(intent, "分享抖音链接"))
            }) { Icon(Icons.Default.Share, "分享到其他应用") }
        }
    }
}

@Composable
internal fun DouyinInboxDialog(
    kind: DouyinInbox,
    repo: CoreRepository,
    onLogin: () -> Unit,
    onOpenVideo: suspend (String) -> Unit,
    onDismiss: () -> Unit
) {
    val signedIn = LocalDouyinSignedIn.current
    val context = LocalContext.current
    val colors = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    var chats by remember { mutableStateOf<List<DyChat>>(emptyList()) }
    var hasLoadedChats by remember { mutableStateOf(false) }
    var fetching by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var notices by remember { mutableStateOf<List<DyNotice>>(emptyList()) }
    var cursor by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(signedIn) }
    var error by remember { mutableStateOf<String?>(null) }
    var openInProgress by remember { mutableStateOf(false) }
    val noticeList = rememberLazyListState()
    val selected = chats.firstOrNull { it.id == selectedId }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    suspend fun load(append: Boolean, quiet: Boolean = false) {
        if (fetching || append && cursor == 0L) return
        fetching = true
        if (!quiet) {
            loading = true
            error = null
        }
        try {
            if (kind == DouyinInbox.MESSAGES) {
                chats = repo.dyMessages()
                hasLoadedChats = true
            }
            else {
                val page = repo.dyNotices(if (append) cursor else 0L)
                notices = if (append) (notices + page.items).distinct() else page.items
                cursor = page.cursor
            }
            error = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            if (!quiet) error = failure.message ?: "暂时无法读取${kind.title}"
        } finally {
            fetching = false
            loading = false
        }
    }

    fun open(id: String) {
        if (id.isBlank() || openInProgress) return
        openInProgress = true
        scope.launch {
            try { onOpenVideo(id) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { context.toast(failure.message ?: "暂时无法打开作品") }
            finally { openInProgress = false }
        }
    }

    LaunchedEffect(kind, signedIn, lifecycle) {
        if (!signedIn) return@LaunchedEffect
        if (kind == DouyinInbox.NOTICES) {
            load(false)
        } else lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                load(append = false, quiet = hasLoadedChats)
                delay(10_000)
            }
        }
    }
    if (kind == DouyinInbox.NOTICES) {
        LaunchedEffect(cursor, notices.size, error) {
            if (cursor == 0L || loading || error != null) return@LaunchedEffect
            snapshotFlow { noticeList.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
                .collect { last -> if (last != null && last >= notices.size - 2 && !loading) load(true) }
        }
    }

    SocialDialog(kind.title, if (kind == DouyinInbox.MESSAGES) 620 else 470, onDismiss,
        glass = kind == DouyinInbox.MESSAGES) {
        if (!signedIn) {
            SocialLogin(onLogin)
        } else if (kind == DouyinInbox.NOTICES) {
            if (notices.isEmpty() && cursor == 0L) {
                SocialStatus(error ?: if (loading) "正在读取通知…" else "暂无通知", loading,
                    onRetry = if (error == null) null else ({ scope.launch { load(false) } }))
            } else LazyColumn(Modifier.weight(1f), state = noticeList, contentPadding = PaddingValues(12.dp)) {
                items(notices) { notice ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = notice.videoId.isNotBlank() && !openInProgress) { open(notice.videoId) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContactAvatar(notice.user, Modifier.size(37.dp))
                        Column(Modifier.padding(start = 10.dp)) {
                            Text("${notice.user.name.ifBlank { "抖音用户" }} ${notice.action}")
                            if (notice.text.isNotBlank()) Text(notice.text, color = colors.secondaryLabel, maxLines = 2)
                            Text(formatRelativeDate(notice.createdAt), color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                item {
                    if (loading || error != null || notices.isEmpty()) SocialStatus(
                        error ?: if (loading) "正在读取…" else "继续查看通知", loading,
                        onRetry = if (error != null || !loading && notices.isEmpty()) ({ scope.launch { load(true) } }) else null
                    )
                }
            }
        } else if (chats.isEmpty()) {
            SocialStatus(error ?: if (loading) "正在读取会话…" else "暂无私信或群聊", loading,
                onRetry = if (error == null) null else ({ scope.launch { load(false) } }))
        } else {
            ConversationPane(chats, selected, openInProgress, { selectedId = it }, ::open)
        }
    }
}

@Composable
private fun ColumnScope.ConversationPane(
    chats: List<DyChat>,
    selected: DyChat?,
    openingVideo: Boolean,
    onSelect: (String?) -> Unit,
    onOpenVideo: (String) -> Unit
) {
    val colors = LocalCupertinoColors.current
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val wide = maxWidth >= 540.dp
        if (!wide && selected != null) BackHandler { onSelect(null) }
        Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
            if (wide || selected == null) {
                LazyColumn(
                    modifier = if (wide) Modifier.width(194.dp).fillMaxHeight() else Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(chats, key = DyChat::id) { chat ->
                        ConversationRow(chat, chat.id == selected?.id) { onSelect(chat.id) }
                    }
                }
            }
            if (wide) Spacer(Modifier.width(8.dp))
            if (wide || selected != null) {
                val shape = RoundedCornerShape(18.dp)
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(shape)
                        .background(colors.glassFill.copy(alpha = if (colors.isDark) 0.28f else 0.48f))
                        .border(0.5.dp, colors.glassBorder, shape)
                ) {
                    if (selected == null) {
                        Column(
                            Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Message, null, tint = colors.secondaryLabel, modifier = Modifier.size(30.dp))
                            Text("选择会话", color = colors.secondaryLabel, style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            ConversationHeader(selected.peer, if (wide) null else ({ onSelect(null) }))
                            HorizontalDivider(color = colors.separator)
                            key(selected.id) {
                                if (selected.messages.isEmpty()) {
                                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        Text("暂无消息", color = colors.secondaryLabel, style = MaterialTheme.typography.bodyMedium)
                                    }
                                } else {
                                    val messages = selected.messages.asReversed()
                                    val listState = rememberLazyListState()
                                    val newest = messages.first()
                                    var previousNewest by remember { mutableStateOf(newest) }
                                    val wasAtNewest = previousNewest != newest && !listState.canScrollBackward
                                    LaunchedEffect(newest) {
                                        if (wasAtNewest) listState.scrollToItem(0)
                                        previousNewest = newest
                                    }
                                    LazyColumn(
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        state = listState,
                                        reverseLayout = true,
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                                    ) {
                                        items(messages.size, key = { index ->
                                            val id = messages[index].id
                                            if (id == 0uL) "local:${messages.size - 1 - index}" else id.toString()
                                        }) { index ->
                                            val message = messages[index]
                                            val older = messages.getOrNull(index + 1)
                                            val timeGap = older == null || message.createdAt - older.createdAt >= 5 * 60_000L
                                            val newSender = older == null || older.mine != message.mine ||
                                                older.senderName != message.senderName || older.tip
                                            ConversationMessage(
                                                message, showTime = timeGap,
                                                showSender = selected.peer.group && (timeGap || newSender),
                                                openingVideo = openingVideo, onOpenVideo = onOpenVideo
                                            )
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
}

private val DyContact.conversationName: String
    get() = name.ifBlank { if (group) "群聊" else "抖音用户" }

@Composable
private fun ConversationRow(chat: DyChat, selected: Boolean, onSelect: () -> Unit) {
    val colors = LocalCupertinoColors.current
    val last = chat.messages.lastOrNull()
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) colors.accent.copy(alpha = 0.13f) else Color.Transparent)
            .border(0.5.dp, if (selected) colors.accent.copy(alpha = 0.30f) else Color.Transparent, shape)
            .clickable(onClick = onSelect).padding(horizontal = 9.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ContactAvatar(chat.peer, Modifier.size(35.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    chat.peer.conversationName, Modifier.weight(1f, fill = false),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                )
                if (chat.peer.group) ConversationKind("群聊")
            }
            Text(
                last?.text.orEmpty().ifBlank { "暂无消息" }, color = colors.secondaryLabel,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ConversationHeader(peer: DyContact, onBack: (() -> Unit)?) {
    val colors = LocalCupertinoColors.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(42.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回会话列表", Modifier.size(19.dp))
        }
        ContactAvatar(peer, Modifier.size(36.dp))
        Column(Modifier.weight(1f)) {
            Text(peer.conversationName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(if (peer.group) "群聊" else "私信", color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ConversationKind(label: String) {
    val colors = LocalCupertinoColors.current
    Text(label, color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.clip(CircleShape).background(colors.glassFill.copy(alpha = 0.35f))
            .padding(horizontal = 5.dp, vertical = 1.dp), maxLines = 1)
}

@Composable
private fun ConversationMessage(
    message: DyMessage,
    showTime: Boolean,
    showSender: Boolean,
    openingVideo: Boolean,
    onOpenVideo: (String) -> Unit
) {
    val colors = LocalCupertinoColors.current
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.tip) Alignment.CenterHorizontally
            else if (message.mine) Alignment.End else Alignment.Start
    ) {
        if (showTime && message.createdAt > 0) {
            val date = remember(message.createdAt) { formatRelativeDate(message.createdAt) }
            Text(date, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp),
                color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
        }
        if (message.tip) {
            Text(message.text, color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
        } else {
            if (showSender && !message.mine && message.senderName.isNotBlank()) {
                Text(message.senderName, Modifier.padding(start = 3.dp, bottom = 3.dp),
                    color = colors.secondaryLabel, style = MaterialTheme.typography.labelSmall)
            }
            val shape = if (message.mine) RoundedCornerShape(14.dp, 14.dp, 5.dp, 14.dp)
                else RoundedCornerShape(14.dp, 14.dp, 14.dp, 5.dp)
            val shared = message.videoId.isNotBlank()
            val fill = if (message.mine) colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.13f)
                else colors.secondaryBackground.copy(alpha = if (colors.isDark) 0.78f else 0.89f)
            Column(
                Modifier.widthIn(max = if (shared) 300.dp else 450.dp).fillMaxWidth(0.87f)
                    .wrapContentWidth(if (message.mine) Alignment.End else Alignment.Start)
                    .clip(shape).background(fill).border(0.5.dp, colors.glassBorder, shape)
                    .then(if (shared) Modifier.clickable(enabled = !openingVideo) { onOpenVideo(message.videoId) } else Modifier)
                    .padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (shared) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(9.dp))
                                .background(colors.accent.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (message.image.isNotBlank()) AsyncImage(CoreManager.imageUrl("dy", message.image),
                                null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                            Icon(Icons.Default.PlayCircle, null, tint = if (message.image.isNotBlank()) Color.White else colors.accent,
                                modifier = Modifier.size(24.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(message.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            Text("查看作品", style = MaterialTheme.typography.labelSmall, color = colors.secondaryLabel)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(17.dp), tint = colors.secondaryLabel)
                    }
                } else {
                    if (message.image.isNotBlank()) AsyncImage(
                        CoreManager.imageUrl("dy", message.image), "表情",
                        Modifier.sizeIn(maxWidth = 105.dp, maxHeight = 88.dp), contentScale = ContentScale.Fit
                    )
                    Text(message.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun SocialDialog(
    title: String,
    widthLimit: Int,
    onDismiss: () -> Unit,
    glass: Boolean = true,
    background: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalCupertinoColors.current
    val blurEnabled = glass && LocalLiquidGlassEnabled.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val blurred = if (blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) SocialWindowBlur() else false
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp), contentAlignment = Alignment.Center) {
            background?.invoke(this)
            BoxWithConstraints {
                val size = Modifier.width(widthLimit.dp.coerceAtMost(maxWidth))
                    .heightIn(max = (maxHeight * 0.76f).coerceAtMost(480.dp))
                val body: @Composable () -> Unit = {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            if (glass) {
                                FloatingGlass(onMedia = false) {
                                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Default.Close, "关闭$title", Modifier.size(18.dp))
                                    }
                                }
                            } else IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭$title") }
                        }
                        content()
                    }
                }
                CompositionLocalProvider(LocalContentColor provides colors.label) {
                    if (glass) {
                        // This dialog has its own window. The blur comes from WindowManager.
                        CompositionLocalProvider(LocalHazeState provides null) {
                            LiquidGlassSurface(
                                modifier = size,
                                shape = RoundedCornerShape(25.dp),
                                onDarkMedia = false,
                                fallbackTintOverride = if (blurred) {
                                    if (colors.isDark) Color(0xB21A1D25) else Color(0xC5F5F8FF)
                                } else null
                            ) { body() }
                        }
                    } else Surface(size, shape = RoundedCornerShape(22.dp), color = colors.cardBackground) { body() }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@Composable
private fun SocialWindowBlur(): Boolean {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val radius = with(LocalDensity.current) { 24.dp.roundToPx() }.coerceAtMost(90)
    var enabled by remember(window) { mutableStateOf(window?.windowManager?.isCrossWindowBlurEnabled == true) }
    DisposableEffect(window, radius) {
        if (window == null) return@DisposableEffect onDispose {}
        val listener = Consumer<Boolean> { enabled = it }
        window.windowManager.addCrossWindowBlurEnabledListener(listener)
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.apply { setBlurBehindRadius(radius) }
        onDispose {
            window.windowManager.removeCrossWindowBlurEnabledListener(listener)
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
    }
    SideEffect { window?.setDimAmount(if (enabled) 0.25f else 0.45f) }
    return enabled
}

@Composable
private fun ShareContactSearch(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalCupertinoColors.current
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value, onChange, modifier = modifier, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.label),
        cursorBrush = SolidColor(colors.accent)
    ) { field ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape)
                .background(colors.glassFill.copy(alpha = 0.43f)).border(0.65.dp, colors.glassBorder, shape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = colors.secondaryLabel)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text("搜索好友或群聊", color = colors.secondaryLabel, style = MaterialTheme.typography.bodyMedium)
                field()
            }
        }
    }
}

@Composable
private fun ContactAvatar(contact: DyContact, modifier: Modifier) {
    val colors = LocalCupertinoColors.current
    Box(modifier.clip(CircleShape).background(colors.glassBorder), contentAlignment = Alignment.Center) {
        Icon(if (contact.group) Icons.Default.Group else Icons.Default.Person, null, Modifier.size(19.dp),
            tint = colors.secondaryLabel)
        if (contact.avatar.isNotBlank()) {
            AsyncImage(CoreManager.imageUrl("dy", contact.avatar), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun SocialLogin(onLogin: () -> Unit) {
    SocialStatus("登录抖音后查看", actionLabel = "登录抖音", onRetry = onLogin)
}

@Composable
private fun SocialStatus(text: String, loading: Boolean = false, actionLabel: String = "重试", onRetry: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(9.dp))
        }
        Text(text, Modifier.weight(1f, fill = false), color = LocalCupertinoColors.current.secondaryLabel)
        if (onRetry != null) TextButton(onClick = onRetry) { Text(actionLabel) }
    }
}
