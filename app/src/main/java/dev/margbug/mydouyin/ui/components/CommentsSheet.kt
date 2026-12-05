package dev.margbug.mydouyin.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.UnifiedComment
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import dev.margbug.mydouyin.ui.theme.forPlaybackOverlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class ReplyState(
    val items: List<UnifiedComment> = emptyList(),
    val loading: Boolean = false,
    val expanded: Boolean = false,
    val hasMore: Boolean = false,
    val page: Int = 1,
    val cursor: String = "",
    val error: String? = null,
    val emptyHint: String? = null
)

@Composable
internal fun BoxScope.playbackCommentsPanel(sidePanel: Boolean, topClearance: Dp = 0.dp): Modifier {
    val safeInsets = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    return if (sidePanel) {
        Modifier.align(Alignment.CenterEnd)
            .then(safeInsets)
            .padding(top = topClearance + 8.dp, end = 8.dp, bottom = 8.dp)
            .widthIn(max = 340.dp).fillMaxWidth().fillMaxHeight()
    } else {
        Modifier.align(Alignment.BottomCenter)
            .then(safeInsets)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .fillMaxWidth().fillMaxHeight(0.62f)
    }
}

@Composable
internal fun CommentsSheet(
    title: String,
    imageSrc: String,
    loadInitial: suspend () -> CommentsResponse,
    loadMore: (suspend (CommentsResponse) -> CommentsResponse)? = null,
    loadReplies: (suspend (comment: UnifiedComment, reset: Boolean, page: Int, cursor: String) -> CommentsResponse)? = null,
    onDismiss: () -> Unit,
    overlayPanel: Modifier,
    showHeader: Boolean = true,
    paginationCursor: ((CommentsResponse) -> String)? = null,
    onLogin: (() -> Unit)? = null
) {
    val overlayColors = LocalCupertinoColors.current.forPlaybackOverlay()
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<CommentsResponse?>(null) }
    var items by remember { mutableStateOf<List<UnifiedComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var moreError by remember { mutableStateOf<String?>(null) }
    val replyStates = remember { mutableStateMapOf<String, ReplyState>() }
    val requestedCursors = remember { mutableSetOf<String>() }
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= layout.totalItemsCount - 4
        }
    }

    fun fetchMore(currentPage: CommentsResponse) {
        val loader = loadMore ?: return
        if (loadingMore) return
        loadingMore = true
        moreError = null
        scope.launch {
            try {
                val next = loader(currentPage)
                val cursorOf = paginationCursor
                if (cursorOf != null) {
                    requestedCursors.add(cursorOf(currentPage))
                    val nextCursor = cursorOf(next)
                    page = next.copy(hasMore = next.hasMore && nextCursor.isNotBlank() && nextCursor !in requestedCursors)
                    items = (items + next.items).distinctBy { it.rpid }
                } else {
                    page = next
                    items = items + next.items
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                moreError = failure.message ?: "加载更多评论失败"
            } finally {
                loadingMore = false
            }
        }
    }

    fun fetchInitial() {
        scope.launch {
            loading = true
            error = null
            moreError = null
            requestedCursors.clear()
            runCatching { loadInitial() }
                .onSuccess { res ->
                    page = res
                    items = if (paginationCursor == null) res.items else res.items.distinctBy { it.rpid }
                }
                .onFailure { error = it.message }
            loading = false
        }
    }

    fun fetchReplies(comment: UnifiedComment, reset: Boolean) {
        val loader = loadReplies ?: return
        val key = comment.id.ifBlank { "${comment.rpid}_${comment.createdAt}" }
        val prev = replyStates[key] ?: ReplyState()
        val targetPage = if (reset) 1 else prev.page + 1
        val targetCursor = if (reset) "" else prev.cursor
        replyStates[key] = prev.copy(loading = true, expanded = true, error = null, emptyHint = null)

        scope.launch {
            runCatching { loader(comment, reset, targetPage, targetCursor) }
                .onSuccess { res ->
                    val merged = if (reset) res.items else prev.items + res.items
                    val hint = when {
                        merged.isEmpty() && res.guestLimited -> "未登录状态，暂无法展开更多回复"
                        merged.isEmpty() -> "暂无回复数据"
                        else -> null
                    }
                    replyStates[key] = ReplyState(
                        items = merged,
                        loading = false,
                        expanded = true,
                        hasMore = res.hasMore && res.items.isNotEmpty(),
                        page = targetPage,
                        cursor = res.cursor,
                        error = null,
                        emptyHint = hint
                    )
                }
                .onFailure { err ->
                    replyStates[key] = prev.copy(
                        loading = false,
                        expanded = true,
                        error = err.message ?: "加载回复失败"
                    )
                }
        }
    }

    LaunchedEffect(Unit) { fetchInitial() }
    LaunchedEffect(page, nearEnd, moreError, loadingMore) {
        val current = page
        if (paginationCursor != null && current?.hasMore == true && nearEnd && moreError == null && !loadingMore) {
            fetchMore(current)
        }
    }

    BackHandler(onBack = onDismiss)
    FloatingGlass(
        modifier = overlayPanel.pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent() }
        },
        shape = RoundedCornerShape(26.dp),
        onMedia = true,
        panel = true
    ) {
        CompositionLocalProvider(LocalCupertinoColors provides overlayColors) {
            val c = LocalCupertinoColors.current
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 16.dp, top = if (showHeader) 0.dp else 12.dp)
            ) {
                if (showHeader) Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = c.label)
                    FloatingGlass(Modifier.size(38.dp), onMedia = true) {
                        IconButton(onClick = onDismiss, modifier = Modifier.matchParentSize()) {
                            Icon(Icons.Default.Close, contentDescription = "关闭评论", tint = c.label)
                        }
                    }
                }
                when {
                    loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    }
                    error != null && items.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(text = error ?: "加载评论失败", color = c.systemRed)
                                Button(
                                    onClick = { fetchInitial() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                                ) { Text("重试") }
                            }
                        }
                    }
                    items.isEmpty() && page?.hasMore != true -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (page?.guestLimited == true) "登录后可查看更多评论" else "暂无评论",
                                    color = c.secondaryLabel
                                )
                                if (page?.guestLimited == true && onLogin != null) {
                                    TextButton(onClick = onLogin) { Text("登录 B 站", color = c.systemBlue) }
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(bottom = 28.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            itemsIndexed(
                                items,
                                key = { idx, item -> "${idx}_${item.id}_${item.rpid}_${item.createdAt}" }
                            ) { _, item ->
                                val key = item.id.ifBlank { "${item.rpid}_${item.createdAt}" }
                                CommentRow(
                                    comment = item,
                                    imageSrc = imageSrc,
                                    replyState = replyStates[key],
                                    canExpandReplies = loadReplies != null && item.replies > 0,
                                    onToggleExpand = {
                                        val st = replyStates[key]
                                        if (st != null && st.expanded && st.items.isNotEmpty()) {
                                            replyStates[key] = st.copy(expanded = false)
                                        } else if (st != null && st.items.isNotEmpty()) {
                                            replyStates[key] = st.copy(expanded = true)
                                        } else {
                                            fetchReplies(item, reset = true)
                                        }
                                    },
                                    onLoadMoreReplies = { fetchReplies(item, reset = false) },
                                    onRetryReplies = { fetchReplies(item, reset = true) }
                                )
                            }
                            val currentPage = page
                            if (loadMore != null && currentPage != null && currentPage.hasMore) {
                                item {
                                    moreError?.let { message ->
                                        Text(message, color = c.systemRed, style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(
                                        onClick = { fetchMore(currentPage) },
                                        enabled = !loadingMore,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            when {
                                                loadingMore -> "正在加载更多..."
                                                moreError != null -> "重试加载评论"
                                                else -> "加载更多评论"
                                            },
                                            color = c.systemBlue
                                        )
                                    }
                                }
                            } else if (paginationCursor != null) {
                                item {
                                    val footer = if (currentPage?.guestLimited == true) {
                                        "游客可查看的主评论已加载。"
                                    } else {
                                        "已加载 ${items.size} 条主评论，楼中楼回复可展开查看。"
                                    }
                                    Text(footer, color = c.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                                    if (currentPage?.guestLimited == true && onLogin != null) {
                                        TextButton(onClick = onLogin) { Text("登录后查看更多评论", color = c.systemBlue) }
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

@Composable
private fun CommentRow(
    comment: UnifiedComment,
    imageSrc: String,
    replyState: ReplyState?,
    canExpandReplies: Boolean,
    onToggleExpand: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    onRetryReplies: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AsyncImage(
            model = CoreManager.imageUrl(imageSrc, comment.avatar),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(36.dp).clip(CircleShape)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = comment.author.ifBlank { "匿名用户" },
                    style = MaterialTheme.typography.labelMedium,
                    color = c.secondaryLabel
                )
                if (comment.place.isNotBlank()) {
                    Text(
                        text = comment.place,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.tertiaryLabel
                    )
                }
                if (comment.score.isNotBlank()) {
                    Text(
                        text = "${comment.score}分",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accent
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            val body = if (comment.replyTo.isNotBlank()) {
                "回复 @${comment.replyTo}: ${comment.text}"
            } else {
                comment.text
            }
            if (body.isNotBlank()) {
                Text(text = body, style = MaterialTheme.typography.bodyMedium, color = c.label)
            }
            if (comment.pics.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(comment.pics) { pic ->
                        AsyncImage(
                            model = CoreManager.imageUrl(imageSrc, pic),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = formatRelativeDate(comment.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.tertiaryLabel
                )
                Text(
                    text = "赞 ${formatCount(comment.likes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel
                )
                if (canExpandReplies) {
                    val expanded = replyState?.expanded == true && !replyState.loading && replyState.items.isNotEmpty()
                    Text(
                        text = if (expanded) "收起回复" else "展开 ${comment.replies} 条回复",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.systemBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleExpand)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            if (replyState != null && replyState.expanded) {
                Spacer(Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.secondaryBackground.copy(alpha = 0.65f))
                        .border(0.5.dp, c.separator, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (replyState.items.isNotEmpty()) {
                        replyState.items.forEach { rep ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AsyncImage(
                                    model = CoreManager.imageUrl(imageSrc, rep.avatar),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(22.dp).clip(CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val repBody = if (rep.replyTo.isNotBlank()) {
                                        "${rep.author} 回复 @${rep.replyTo}：${rep.text}"
                                    } else {
                                        "${rep.author}：${rep.text}"
                                    }
                                    Text(
                                        text = repBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.label
                                    )
                                    val meta = buildString {
                                        append(formatRelativeDate(rep.createdAt))
                                        if (rep.place.isNotBlank()) append(" · ${rep.place}")
                                        if (rep.likes > 0) append(" · 赞 ${formatCount(rep.likes)}")
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.tertiaryLabel
                                    )
                                }
                            }
                        }
                    }
                    when {
                        replyState.loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = c.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text("正在加载回复...", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
                            }
                        }
                        replyState.error != null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = replyState.error,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.systemRed,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "重试",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.systemBlue,
                                    modifier = Modifier.clickable(onClick = onRetryReplies)
                                )
                            }
                        }
                        replyState.emptyHint != null -> {
                            Text(
                                text = replyState.emptyHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.secondaryLabel
                            )
                        }
                        replyState.hasMore -> {
                            Text(
                                text = "展开更多回复",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = c.systemBlue,
                                modifier = Modifier
                                    .clickable(onClick = onLoadMoreReplies)
                                    .padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
