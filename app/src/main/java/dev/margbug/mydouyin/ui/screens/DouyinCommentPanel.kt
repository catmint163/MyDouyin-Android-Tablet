package dev.margbug.mydouyin.ui.screens

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.DouyinWebBridge
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.DyUserPosts
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.CommentInteractions
import dev.margbug.mydouyin.ui.components.CommentAuthorization
import dev.margbug.mydouyin.ui.components.CommentsSheet
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalOpenDouyinPanelVideo = compositionLocalOf<((DyVideo) -> Unit)?> { null }
internal val LocalOpenDouyinPanelSearch = compositionLocalOf<((String) -> Unit)?> { null }
internal val LocalDouyinCommentAccountSynced = compositionLocalOf<() -> Unit> { {} }

internal enum class PanelTab(val label: String) {
    AUTHOR("TA 的作品"), COMMENTS("评论"), MIX("合集"), RELATED("相关推荐")
}

@Composable
internal fun DouyinCommentPanel(
    repo: CoreRepository,
    video: DyVideo,
    overlayPanel: Modifier,
    loadReplies: suspend (String, Boolean, String) -> CommentsResponse,
    onDismiss: () -> Unit,
    initialTab: PanelTab = PanelTab.COMMENTS,
    onCollectionResolved: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val openVideo = LocalOpenDouyinPanelVideo.current
    val search = LocalOpenDouyinPanelSearch.current
    val accountSynced = LocalDouyinCommentAccountSynced.current
    var authorizedBrowser by remember(video.id) { mutableStateOf<WebView?>(null) }
    var authorization by remember(video.id) { mutableStateOf<DouyinCommentAccess?>(null) }
    DisposableEffect(video.id) {
        onDispose { authorizedBrowser?.destroy() }
    }
    var selected by remember(video.id) { mutableStateOf(initialTab) }
    var mixId by remember(video.id) { mutableStateOf(video.mixId) }
    var mixName by remember(video.id) { mutableStateOf(video.mixName) }
    var word by remember(video.id) { mutableStateOf(video.commentPrompt) }
    var emojis by remember(repo) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(repo, selected) {
        if (selected != PanelTab.COMMENTS || emojis.isNotEmpty()) return@LaunchedEffect
        try {
            emojis = repo.dyEmojiCatalog()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the original text if the emoji catalog is temporarily unavailable.
        }
    }
    LaunchedEffect(video.id, selected) {
        if (selected == PanelTab.COMMENTS && word.isBlank()) {
            word = try {
                repo.dyCommentPrompt(video.id)
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { "" }
        }
    }
    LaunchedEffect(video.id, selected) {
        if (selected == PanelTab.MIX && mixId.isBlank()) {
            try {
                val detail = repo.dyVideo(video.id)
                mixId = detail.mixId
                mixName = detail.mixName
                if (mixId.isNotBlank()) onCollectionResolved(mixId, mixName)
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) {
                // The current video may have no collection.
            }
        }
    }
    val navigation: @Composable RowScope.() -> Unit = {
        val c = LocalCupertinoColors.current
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            for (tab in PanelTab.entries) {
                val active = selected == tab
                Column(Modifier.clickable { selected = tab }.padding(vertical = 7.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (tab == PanelTab.COMMENTS) "评论 ${formatCount(video.comments.toLong())}" else tab.label,
                        color = if (active) c.label else c.secondaryLabel, maxLines = 1,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(5.dp))
                    if (active) Box(Modifier.width(18.dp).height(2.dp).background(c.accent, RoundedCornerShape(2.dp)))
                    else Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
    CommentsSheet(
        title = "评论", imageSrc = "dy",
        emojis = emojis,
        loadInitial = { repo.dyComments(video.id, reset = true) },
        loadMore = { repo.dyComments(video.id, reset = false) },
        loadReplies = { comment, reset, _, cursor -> loadReplies(comment.id, reset, cursor) },
        onDismiss = onDismiss,
        overlayPanel = overlayPanel,
        interactions = CommentInteractions(
            author = video.author,
            onLike = { comment, reply, liked ->
                DouyinWebBridge.setCommentLiked(context, video.id, comment.id, reply, liked, authorizedBrowser)
            },
            onSend = { text, root, reply, browser ->
                DouyinWebBridge.publishComment(context, video.id, text, root?.id, reply?.id, browser ?: authorizedBrowser,
                    interactive = browser != null)
            },
            onAuthorize = { reason, retry, onReady ->
                authorizedBrowser?.destroy()
                authorizedBrowser = null
                authorization = DouyinCommentAccess(video.id, startCheck = reason == CommentAuthorization.VERIFY && retry == null,
                    replyRetry = retry) { browser ->
                    authorizedBrowser = browser
                    authorization = null
                    accountSynced()
                    if (retry == null) onReady()
                }
            }
        ),
        navigation = navigation,
        commentBanner = if (word.isNotBlank() && search != null) ({
            val c = LocalCupertinoColors.current
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable { onDismiss(); search(word) }
                .padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Search, null, Modifier.size(15.dp), tint = c.secondaryLabel)
                Text("大家都在搜", color = c.secondaryLabel, style = MaterialTheme.typography.labelMedium)
                Text(word, color = c.systemBlue, style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }) else null,
        alternateContent = if (selected == PanelTab.COMMENTS) null else ({
            key(selected, mixId) {
                PanelVideoList(
                    emptyLabel = when (selected) {
                        PanelTab.AUTHOR -> "暂无可见作品"
                        PanelTab.MIX -> "这条视频没有合集"
                        else -> "暂无相关推荐"
                    },
                    heading = mixName.takeIf { selected == PanelTab.MIX }.orEmpty(),
                    currentVideoId = video.id.takeIf { selected == PanelTab.MIX },
                    onOpen = openVideo?.let { open ->
                        { item ->
                            val target = if (selected == PanelTab.MIX) item.copy(
                                mixId = item.mixId.ifBlank { mixId },
                                mixName = item.mixName.ifBlank { mixName }
                            ) else item
                            onDismiss()
                            open(target)
                        }
                    },
                    load = { cursor, shown ->
                        when (selected) {
                            PanelTab.AUTHOR -> if (video.authorId.isBlank()) DyUserPosts()
                                else repo.dyAuthorPosts(video.authorId, cursor, own = false, section = "")
                            PanelTab.MIX -> if (mixId.isBlank()) DyUserPosts()
                                else repo.dyVideoPanel("mix", mixId, cursor, "")
                            else -> repo.dyVideoPanel("related", video.id, cursor, shown.takeLast(120).joinToString(",") { it.id })
                        }
                    }
                )
            }
        })
    )
    authorization?.let { request ->
        Dialog(onDismissRequest = { authorization = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            DouyinLoginScreen(repo, onLoginSuccess = {}, onBack = { authorization = null }, commentAccess = request)
        }
    }
}

@Composable
private fun PanelVideoList(
    emptyLabel: String,
    heading: String,
    onOpen: ((DyVideo) -> Unit)?,
    currentVideoId: String?,
    load: suspend (String, List<DyVideo>) -> DyUserPosts
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    var videos by remember { mutableStateOf<List<DyVideo>>(emptyList()) }
    var page by remember { mutableStateOf<DyUserPosts?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    suspend fun fetch() {
        loading = true
        error = false
        try {
            val response = load(page?.cursor.orEmpty(), videos)
            videos = (videos + response.items).distinctBy { it.id }
            page = response
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }
    LaunchedEffect(Unit) { fetch() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (heading.isNotBlank()) item { Text(heading, color = c.label, style = MaterialTheme.typography.titleSmall) }
        items(videos, key = { it.id }) { item ->
            val current = item.id == currentVideoId
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .clickable(enabled = onOpen != null && !current) { onOpen?.invoke(item) }, horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(CoreManager.imageUrl("dy", item.wideCover.ifBlank { item.cover.ifBlank { item.poster } }), null,
                    Modifier.size(width = 96.dp, height = 56.dp).clip(RoundedCornerShape(7.dp)).background(c.separator),
                    contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f)) {
                    Text(item.desc.ifBlank { item.author }, color = c.label, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val duration = formatDuration(item.durationMs).takeIf { item.durationMs > 0 }.orEmpty()
                    val caption = if (current) listOf("正在播放", duration).filter { it.isNotBlank() }.joinToString(" · ") else duration
                    if (caption.isNotBlank()) Text(caption,
                        color = if (current) c.accent else c.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item {
            when {
                loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                error -> TextButton(onClick = { scope.launch { fetch() } }) { Text("加载失败，重试") }
                page?.hasMore == true -> TextButton(onClick = { scope.launch { fetch() } }) { Text("加载更多") }
                videos.isEmpty() -> Text(emptyLabel, color = c.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
