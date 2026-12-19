package dev.margbug.mydouyin.ui.components

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.UnifiedComment
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import dev.margbug.mydouyin.ui.theme.forPlaybackOverlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import dev.margbug.mydouyin.core.DouyinCommentLoginRequired
import dev.margbug.mydouyin.core.DouyinReplyVerification
import dev.margbug.mydouyin.core.DouyinCommentUnconfirmed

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

internal data class CommentInteractions(
    val author: String,
    val onLike: suspend (UnifiedComment, Boolean, Boolean) -> Unit,
    val onSend: suspend (String, UnifiedComment?, UnifiedComment?, WebView?) -> UnifiedComment?,
    val onAuthorize: ((CommentAuthorization, CommentReplyRetry?, () -> Unit) -> Unit)? = null
)

internal typealias CommentReplyRetry = suspend (WebView) -> Unit

internal enum class CommentAuthorization { LOGIN, VERIFY, CHECK }

private data class CommentReplyTarget(val root: UnifiedComment, val reply: UnifiedComment? = null) {
    val name: String get() = (reply ?: root).author.ifBlank { "评论者" }
}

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
    onLogin: (() -> Unit)? = null,
    interactions: CommentInteractions? = null,
    navigation: (@Composable RowScope.() -> Unit)? = null,
    commentBanner: (@Composable () -> Unit)? = null,
    alternateContent: (@Composable () -> Unit)? = null,
    emojis: Map<String, String> = emptyMap()
) {
    val overlayColors = LocalCupertinoColors.current.forPlaybackOverlay()
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<CommentsResponse?>(null) }
    var items by remember { mutableStateOf<List<UnifiedComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var initialFetchStarted by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var moreError by remember { mutableStateOf<String?>(null) }
    val replyStates = remember { mutableStateMapOf<String, ReplyState>() }
    val requestedCursors = remember { mutableSetOf<String>() }
    val listState = rememberLazyListState()
    val likeChanges = remember { mutableStateMapOf<String, Pair<Boolean, Long>>() }
    val liking = remember { mutableStateMapOf<String, Boolean>() }
    val postedReplies = remember { mutableStateMapOf<String, List<UnifiedComment>>() }
    var draft by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<CommentReplyTarget?>(null) }
    var sending by remember { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf("") }
    var authorization by remember { mutableStateOf<CommentAuthorization?>(null) }
    var unconfirmed by remember { mutableStateOf(false) }
    val composerFocus = remember { FocusRequester() }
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
                    val merged = ((if (reset) emptyList() else prev.items) + res.items +
                        postedReplies[key].orEmpty()).distinctBy { it.id.ifBlank { it.rpid.toString() } }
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

    fun reportAction(error: Exception) {
        authorization = when (error) {
            is DouyinCommentLoginRequired -> CommentAuthorization.LOGIN
            is DouyinReplyVerification -> CommentAuthorization.VERIFY
            is DouyinCommentUnconfirmed -> CommentAuthorization.CHECK
            else -> null
        }
        unconfirmed = error is DouyinCommentUnconfirmed
        actionMessage = error.message.orEmpty().ifBlank { "抖音暂时无法完成操作" }
    }

    fun rendered(comment: UnifiedComment): UnifiedComment = likeChanges[comment.id]?.let { (liked, count) ->
        comment.copy(liked = liked, likes = count)
    } ?: comment

    fun toggleLike(comment: UnifiedComment, reply: Boolean) {
        val actions = interactions ?: return
        if (comment.id.isBlank() || liking[comment.id] == true) return
        val current = rendered(comment)
        liking[comment.id] = true
        scope.launch {
            actionMessage = ""
            authorization = null
            unconfirmed = false
            try {
                actions.onLike(current, reply, !current.liked)
                likeChanges[comment.id] = !current.liked to (current.likes + if (current.liked) -1 else 1).coerceAtLeast(0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportAction(error)
            } finally {
                liking.remove(comment.id)
            }
        }
    }

    suspend fun submit(text: String, destination: CommentReplyTarget?, browser: WebView? = null) {
        val actions = checkNotNull(interactions)
        val posted = actions.onSend(text, destination?.root, destination?.reply, browser)
        draft = ""
        target = null
        if (posted != null && destination == null) {
            items = (listOf(posted) + items).distinctBy { it.id }
            listState.requestScrollToItem(0)
        } else if (posted != null && destination != null) {
            val root = destination.root.id
            postedReplies[root] = postedReplies[root].orEmpty() + posted
            val thread = replyStates[root]
            if (thread?.items?.isNotEmpty() == true) {
                replyStates[root] = thread.copy(expanded = true, items = (thread.items + posted).distinctBy { it.id })
            } else if (destination.root.replies == 0L) {
                replyStates[root] = ReplyState(items = listOf(posted), expanded = true)
            }
            items = items.map { if (it.id == root) it.copy(replies = it.replies + 1) else it }
        }
        actionMessage = if (posted == null) "已提交，可刷新评论区查看" else "已发送"
        authorization = null
        unconfirmed = false
    }

    fun send() {
        val actions = interactions ?: return
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        val destination = target
        actionMessage = ""
        authorization = null
        unconfirmed = false
        val openReplyPage = actions.onAuthorize
        if (destination != null && openReplyPage != null) {
            val sendOnPage: CommentReplyRetry = { browser ->
                check(draft.trim() == text && target == destination && !sending) { "回复内容已变化，请返回评论区重新发送" }
                sending = true
                try {
                    submit(text, destination, browser)
                } catch (cancelled: CancellationException) {
                    reportAction(DouyinCommentUnconfirmed())
                    throw cancelled
                } catch (failure: Exception) {
                    reportAction(failure)
                    throw failure
                } finally {
                    sending = false
                }
            }
            openReplyPage(CommentAuthorization.VERIFY, sendOnPage) {}
            return
        }
        sending = true
        scope.launch {
            try {
                submit(text, destination)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportAction(error)
            } finally {
                sending = false
            }
        }
    }

    LaunchedEffect(alternateContent == null) {
        if (alternateContent == null && !initialFetchStarted) {
            initialFetchStarted = true
            fetchInitial()
        }
    }
    LaunchedEffect(page, nearEnd, moreError, loadingMore) {
        val current = page
        if (paginationCursor != null && current?.hasMore == true && nearEnd && moreError == null && !loadingMore) {
            fetchMore(current)
        }
    }

    BackHandler(onBack = onDismiss)
    FloatingGlass(
        modifier = overlayPanel.imePadding().pointerInput(Unit) {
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
                    if (navigation == null) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = c.label)
                    } else navigation()
                    FloatingGlass(Modifier.size(38.dp), onMedia = true) {
                        IconButton(onClick = onDismiss, modifier = Modifier.matchParentSize()) {
                            Icon(Icons.Default.Close, contentDescription = "关闭评论", tint = c.label)
                        }
                    }
                }
                if (alternateContent != null) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { alternateContent() }
                } else {
                commentBanner?.invoke()
                when {
                    loading -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    }
                    error != null && items.isEmpty() -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                                    comment = rendered(item),
                                    imageSrc = imageSrc,
                                    emojis = emojis,
                                    replyState = replyStates[key]?.let { thread -> thread.copy(items = thread.items.map(::rendered)) },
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
                                    onRetryReplies = { fetchReplies(item, reset = replyStates[key]?.items.isNullOrEmpty()) },
                                    onLike = if (interactions == null) null else ({ comment, reply -> toggleLike(comment, reply) }),
                                    isLiking = { liking[it.id] == true },
                                    onReply = if (interactions == null) null else ({ reply ->
                                        target = CommentReplyTarget(item, reply)
                                        composerFocus.requestFocus()
                                    })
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
                if (interactions != null) {
                    if (actionMessage.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(actionMessage, Modifier.weight(1f), color = c.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                            if (unconfirmed) TextButton(onClick = {
                                val root = target?.root
                                if (root == null) fetchInitial() else fetchReplies(root, reset = true)
                            }) { Text(if (target == null) "刷新评论" else "刷新本楼回复") }
                            val reason = authorization
                            if (reason != null && target == null && interactions.onAuthorize != null) TextButton(onClick = {
                                interactions.onAuthorize.invoke(reason, null) {
                                    authorization = null
                                    actionMessage = if (unconfirmed) "授权已就绪，请刷新确认上次结果后再操作"
                                        else "授权已就绪，请手动重试原操作"
                                }
                            }) { Text("检查授权") }
                        }
                    }
                    CommentComposer(draft, target?.name, interactions.author, sending, composerFocus,
                        onChange = { draft = it }, onClearTarget = { target = null }, onSend = ::send)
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
    emojis: Map<String, String>,
    replyState: ReplyState?,
    canExpandReplies: Boolean,
    onToggleExpand: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    onRetryReplies: () -> Unit,
    onLike: ((UnifiedComment, Boolean) -> Unit)?,
    isLiking: (UnifiedComment) -> Boolean,
    onReply: ((UnifiedComment?) -> Unit)?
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
                DouyinEmojiText(body, emojis, MaterialTheme.typography.bodyMedium.copy(color = c.label))
            }
            if (comment.pics.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                CommentPictures(comment.pics, imageSrc, 76.dp)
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
                Spacer(Modifier.weight(1f))
                CommentActions(comment, onReply?.let { { it(null) } },
                    onLike?.let { { it(comment, false) } }, isLiking(comment))
            }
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

            if (replyState != null && replyState.expanded) {
                Spacer(Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.label.copy(alpha = 0.045f))
                        .drawBehind {
                            drawLine(c.label.copy(alpha = 0.20f), Offset(1.dp.toPx(), 6.dp.toPx()),
                                Offset(1.dp.toPx(), size.height - 6.dp.toPx()), 1.dp.toPx())
                        }
                        .padding(start = 9.dp, end = 6.dp, top = 9.dp, bottom = 9.dp)
                ) {
                    if (replyState.items.isNotEmpty()) {
                        replyState.items.forEach { rep ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AsyncImage(
                                    model = CoreManager.imageUrl(imageSrc, rep.avatar),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(24.dp).clip(CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = if (rep.replyTo.isNotBlank()) "${rep.author} 回复 @${rep.replyTo}" else rep.author.ifBlank { "匿名用户" },
                                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                                        color = c.secondaryLabel
                                    )
                                    if (rep.text.isNotBlank()) {
                                        DouyinEmojiText(rep.text, emojis, MaterialTheme.typography.bodySmall.copy(color = c.label))
                                    }
                                    CommentPictures(rep.pics, imageSrc)
                                    val meta = buildString {
                                        append(formatRelativeDate(rep.createdAt))
                                        if (rep.place.isNotBlank()) append(" · ${rep.place}")
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(meta, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                                            color = c.tertiaryLabel)
                                        CommentActions(rep, onReply?.let { { it(rep) } },
                                            onLike?.let { { it(rep, true) } }, isLiking(rep))
                                    }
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

@Composable
private fun CommentPictures(pics: List<String>, imageSrc: String, size: Dp = 70.dp) {
    if (pics.isEmpty()) return
    var previewIndex by remember(pics) { mutableStateOf<Int?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(pics) { index, pic ->
            AsyncImage(CoreManager.imageUrl(imageSrc, pic), "预览评论图片 ${index + 1}",
                Modifier.size(size).clip(RoundedCornerShape(8.dp)).clickable { previewIndex = index },
                contentScale = ContentScale.Crop)
        }
    }
    previewIndex?.let { start ->
        val pager = rememberPagerState(initialPage = start) { pics.size }
        val downloads = rememberMediaDownloads()
        Dialog(onDismissRequest = { previewIndex = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { previewIndex = null }) {
                        Icon(Icons.Default.Close, "关闭图片预览", tint = Color.White)
                    }
                    Text("${pager.currentPage + 1} / ${pics.size}", Modifier.weight(1f), color = Color.White)
                    IconButton(onClick = {
                        downloads(listOf(MediaDownload(pics[pager.currentPage], "评论图片", imageSrc)))
                    }) { Icon(Icons.Default.Download, "下载原图", tint = Color.White) }
                }
                HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
                    AsyncImage(
                        model = CoreManager.imageUrl(imageSrc, pics[index]),
                        contentDescription = "评论图片 ${index + 1}", contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentActions(comment: UnifiedComment, onReply: (() -> Unit)?, onLike: (() -> Unit)?, busy: Boolean) {
    val colors = LocalCupertinoColors.current
    if (onReply != null) Text("回复", Modifier.clip(CircleShape).clickable(onClick = onReply)
        .padding(horizontal = 7.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = colors.secondaryLabel)
    if (onLike == null) {
        if (comment.likes > 0) Text("赞 ${formatCount(comment.likes)}", color = colors.secondaryLabel,
            style = MaterialTheme.typography.labelSmall)
    } else {
        val tint = if (comment.liked) colors.accent else colors.secondaryLabel
        Row(Modifier.clip(CircleShape).clickable(enabled = !busy && comment.id.isNotBlank(), onClick = onLike)
            .padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(if (comment.liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (comment.liked) "取消点赞" else "点赞", Modifier.size(14.dp), tint = tint)
            Text(formatCount(comment.likes), color = tint, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun CommentComposer(
    draft: String, target: String?, author: String, sending: Boolean, focus: FocusRequester,
    onChange: (String) -> Unit, onClearTarget: () -> Unit, onSend: () -> Unit
) {
    val c = LocalCupertinoColors.current
    HorizontalDivider(color = c.separator)
    if (target != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("回复 @$target", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = c.systemBlue)
        IconButton(onClick = onClearTarget, enabled = !sending, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Close, "取消回复", Modifier.size(15.dp), tint = c.secondaryLabel)
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(draft, onChange, Modifier.weight(1f).focusRequester(focus), enabled = !sending,
            maxLines = 3, shape = RoundedCornerShape(17.dp),
            placeholder = { Text(if (target != null) "输入回复…" else if (author.isBlank()) "写评论…" else "评论 @$author",
                maxLines = 1, style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel) },
            textStyle = MaterialTheme.typography.bodySmall.copy(color = c.label),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = c.separator, focusedBorderColor = c.systemBlue,
                cursorColor = c.systemBlue))
        TextButton(onClick = onSend, enabled = draft.isNotBlank() && !sending) { Text(if (sending) "发送中" else "发送") }
    }
}
