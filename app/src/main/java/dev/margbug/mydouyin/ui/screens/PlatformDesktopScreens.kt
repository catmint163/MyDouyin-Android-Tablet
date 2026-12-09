package dev.margbug.mydouyin.ui.screens

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.data.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoTabItem
import dev.margbug.mydouyin.ui.theme.AppMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class PlatformSection(val channel: String, val tab: CupertinoTabItem) {
    HISTORY("", CupertinoTabItem("历史", Icons.Default.History)),
    DOWNLOADS("", CupertinoTabItem("下载列表", Icons.Default.Download)),
    HOME("home", CupertinoTabItem("首页", Icons.Default.Home)),
    EXPLORE("", CupertinoTabItem("探索", Icons.Default.Explore)),
    SUBSCRIPTIONS("subs", CupertinoTabItem("订阅", Icons.Default.PersonAdd)),
    LIVE("live", CupertinoTabItem("直播", Icons.Default.LiveTv)),
    LIBRARY("library", CupertinoTabItem("我的", Icons.Default.Person)),
    FOR_YOU("foryou", CupertinoTabItem("For You", Icons.Default.AutoAwesome)),
    FOLLOWING("following", CupertinoTabItem("关注", Icons.Default.PersonAdd));

    companion object {
        val youtube = listOf(HISTORY, DOWNLOADS, HOME, EXPLORE, SUBSCRIPTIONS, LIVE, LIBRARY)
        val tiktok = listOf(HISTORY, DOWNLOADS, FOR_YOU, FOLLOWING, LIVE)
    }
}

internal fun PlatformCard.watchUrl(commentId: String? = null): String {
    val builder = Uri.Builder().scheme("https")
    if (source == AppMode.YOUTUBE.sourceId) {
        builder.authority("www.youtube.com").appendPath("watch").appendQueryParameter("v", id)
        if (!commentId.isNullOrBlank()) builder.appendQueryParameter("lc", commentId)
    } else {
        builder.authority("www.tiktok.com")
        if (isLive) builder.appendPath("@${author.removePrefix("@")}").appendPath("live")
        else builder.appendPath("player").appendPath("v1").appendPath(id)
    }
    return builder.build().toString()
}

@Composable
internal fun PlatformHistoryScreen(source: String, onOpen: (PlatformCard) -> Unit) {
    val context = LocalContext.current
    var core by remember(source) { mutableStateOf<PlatformCore?>(null) }
    var cards by remember(source) { mutableStateOf<List<PlatformCard>?>(null) }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(source, refresh) {
        error = null
        try {
            val client = PlatformCore.get(context)
            core = client
            cards = client.history(source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "历史加载失败"
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("观看历史", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { refresh++ }) { Text("刷新") }
        }
        val client = core
        val history = cards
        when {
            error != null -> Text(error.orEmpty())
            history == null || client == null -> CircularProgressIndicator()
            history.isEmpty() -> Text("暂无观看记录", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyVerticalGrid(columns = GridCells.Adaptive(170.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history, key = { it.id }) { card -> PlatformMediaCard(client, card, onOpen) }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun PlatformDownloadsScreen(source: String, onOpen: (PlatformCard, String, String?) -> Unit) {
    val context = LocalContext.current
    val downloads = remember { PlatformDownloads.get(context) }
    var entries by remember(source) { mutableStateOf<List<Download>?>(null) }
    var pendingRemoval by remember { mutableStateOf<Download?>(null) }
    LaunchedEffect(downloads, source) {
        while (true) {
            entries = downloads.list(source)
            delay(1_000)
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("下载列表", style = MaterialTheme.typography.titleLarge)
        val existing = entries
        when {
            existing == null -> CircularProgressIndicator()
            existing.isEmpty() -> Text("暂无下载，可从视频播放页添加", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn {
                items(existing, key = { it.request.id }) { item ->
                    val card = PlatformDownloads.card(item)
                    val status = when (item.state) {
                        Download.STATE_COMPLETED -> "已下载 · 可离线播放"
                        Download.STATE_FAILED -> "下载失败 · 删除后可重新添加"
                        Download.STATE_DOWNLOADING -> if (item.percentDownloaded >= 0) {
                            "下载中 ${item.percentDownloaded.toInt()}%"
                        } else "下载中"
                        Download.STATE_REMOVING -> "正在删除"
                        else -> "等待下载"
                    }
                    ListItem(
                        headlineContent = { Text(card?.title ?: item.request.id) },
                        supportingContent = { Text(status) },
                        trailingContent = {
                            Row {
                                if (card != null && item.state == Download.STATE_COMPLETED) {
                                    TextButton(onClick = {
                                        onOpen(card, item.request.uri.toString(), item.request.mimeType)
                                    }) { Text("播放") }
                                }
                                if (item.state != Download.STATE_REMOVING) {
                                    TextButton(onClick = { pendingRemoval = item }) { Text("删除") }
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
    pendingRemoval?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("删除下载") },
            text = { Text(PlatformDownloads.card(item)?.title.orEmpty()) },
            confirmButton = { TextButton(onClick = {
                downloads.remove(item.request.id)
                pendingRemoval = null
            }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("取消") } }
        )
    }
}

@Composable
internal fun PlatformCommentList(core: PlatformCore, card: PlatformCard, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var page by remember(card.id) { mutableStateOf<PlatformComments?>(null) }
    var loading by remember(card.id) { mutableStateOf(true) }
    var error by remember(card.id) { mutableStateOf<String?>(null) }
    var verificationRequired by remember(card.id) { mutableStateOf(false) }
    var verifying by remember(card.id) { mutableStateOf(false) }
    val replyTokens = remember(card.id) { YouTubeReplyTokens(context) }
    var openedReply by remember(card.id) { mutableStateOf<String?>(null) }
    var replies by remember(card.id) { mutableStateOf<PlatformComments?>(null) }
    var replyLoading by remember(card.id) { mutableStateOf(false) }
    var replyError by remember(card.id) { mutableStateOf<String?>(null) }
    var replyJob by remember(card.id) { mutableStateOf<Job?>(null) }

    fun loadReplies(comment: PlatformComment, previous: PlatformComments?) {
        replyJob?.cancel()
        replyLoading = true
        replyError = null
        replyJob = scope.launch {
            try {
                val cursor = previous?.nextCursor ?: replyTokens.find(card.id, comment, comment.pageCursor)
                val next = core.comments(card, cursor)
                replies = next.copy(items = (previous?.items.orEmpty() + next.items).distinctBy { it.id })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                replyError = failure.message ?: "回复加载失败"
            } finally {
                if (openedReply == comment.id) replyLoading = false
            }
        }
    }

    suspend fun load(previous: PlatformComments?) {
        loading = true
        error = null
        verificationRequired = false
        try {
            val next = core.comments(card, previous?.nextCursor.orEmpty())
            val incoming = next.items.map { it.copy(pageCursor = previous?.nextCursor.orEmpty()) }
            page = next.copy(items = (previous?.items.orEmpty() + incoming).distinctBy { it.id })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            verificationRequired = card.source == "tiktok" && failure.requiresTikTokVerification()
            error = if (verificationRequired) "TikTok 要求完成网页验证" else failure.message ?: "评论加载失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(core, card.id) { load(null) }
    val current = page
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(current?.items.orEmpty(), key = { it.id }) { comment ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlatformCommentAvatar(core.imageUrl(card.source, comment.avatar), comment.author, 34.dp)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(comment.author, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(comment.text, style = MaterialTheme.typography.bodyMedium)
                    Text(listOf(comment.timeText, comment.likeCount.takeIf { it > 0 }?.let { "$it 赞" }.orEmpty())
                        .filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (comment.replyCount > 0 && card.source == "youtube") {
                        val expanded = openedReply == comment.id
                        TextButton(onClick = {
                            replyJob?.cancel()
                            openedReply = if (expanded) null else comment.id
                            replies = null
                            replyError = null
                            if (!expanded) loadReplies(comment, null)
                        }) { Text(if (expanded) "收起回复" else "查看 ${comment.replyCount} 条回复") }
                        if (expanded) {
                            replies?.items.orEmpty().forEach { reply ->
                                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PlatformCommentAvatar(core.imageUrl(card.source, reply.avatar), reply.author, 26.dp)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(reply.author, style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(reply.text, style = MaterialTheme.typography.bodyMedium)
                                        Text(reply.timeText, style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            val loaded = replies
                            when {
                                replyLoading -> CircularProgressIndicator(Modifier.size(20.dp))
                                replyError != null -> {
                                    Text(replyError.orEmpty(), color = MaterialTheme.colorScheme.error)
                                    TextButton(onClick = { loadReplies(comment, loaded) }) { Text("重试回复") }
                                }
                                loaded?.hasMore == true && loaded.nextCursor.isNotBlank() ->
                                    TextButton(onClick = { loadReplies(comment, loaded) }) { Text("加载更多回复") }
                                loaded?.items.isNullOrEmpty() -> Text("暂无回复")
                            }
                        }
                    } else if (comment.replyCount > 0) {
                        TextButton(onClick = { runCatching { uriHandler.openUri(card.watchUrl(comment.id)) } }) {
                            Text("查看 ${comment.replyCount} 条回复")
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
        item {
            when {
                loading -> CircularProgressIndicator(Modifier.size(24.dp))
                error != null -> {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = {
                        if (verificationRequired) verifying = true else scope.launch { load(current) }
                    }) { Text(if (verificationRequired) "前往网页验证" else "重试") }
                }
                current?.items.isNullOrEmpty() -> Text("暂无评论")
                current?.hasMore == true && current.nextCursor.isNotBlank() ->
                    TextButton(onClick = { scope.launch { load(current) } }) { Text("加载更多评论") }
            }
        }
    }
    if (verifying) TikTokVerificationDialog(onDismiss = { verifying = false }, onRetry = {
        verifying = false
        scope.launch { load(current) }
    })
}

@Composable
private fun PlatformCommentAvatar(url: String?, author: String, size: Dp) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center) {
        if (!loaded) Text(author.removePrefix("@").take(1), style = MaterialTheme.typography.labelMedium)
        if (url != null) AsyncImage(
            model = url,
            contentDescription = if (loaded) "${author}的头像" else null,
            onSuccess = { loaded = true },
            onError = { loaded = false },
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}
