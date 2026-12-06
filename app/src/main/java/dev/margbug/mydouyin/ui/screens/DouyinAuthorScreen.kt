package dev.margbug.mydouyin.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DyUser
import dev.margbug.mydouyin.data.model.DyUserPosts
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException

internal val LocalOpenDouyinAuthor = compositionLocalOf<((DyVideo, Boolean) -> Unit)?> { null }

private val accountSections = listOf("" to "作品", "liked" to "喜欢", "collected" to "收藏",
    "history" to "观看历史", "later" to "稍后再看")

@Composable
internal fun DouyinAuthorScreen(
    repo: CoreRepository,
    video: DyVideo,
    followRequested: Boolean,
    own: Boolean,
    onPlay: (DyVideo) -> Unit,
    onSwitchAccount: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalCupertinoColors.current
    val authorId = video.authorId
    var section by rememberSaveable(authorId) { mutableStateOf("") }
    val profileUri = remember(authorId) {
        Uri.Builder().scheme("https").authority("www.douyin.com")
            .appendPath("user").appendPath(authorId).build()
    }
    var profile by remember(authorId) { mutableStateOf<DyUser?>(null) }
    var posts by remember(authorId, section) { mutableStateOf<DyUserPosts?>(null) }
    var showing by remember(authorId, section) { mutableStateOf<List<DyVideo>>(emptyList()) }
    var loading by remember(authorId, section) { mutableStateOf(true) }
    var loadError by remember(authorId, section) { mutableStateOf<String?>(null) }
    var externalFailed by remember(authorId) { mutableStateOf(false) }
    var generation by remember(authorId) { mutableIntStateOf(0) }
    var nextRequest by remember(authorId, section) { mutableStateOf<String?>(null) }

    LaunchedEffect(authorId) {
        profile = try {
            if (own) repo.dySelf().user else repo.dyAuthor(authorId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    suspend fun fetchPosts(cursor: String) {
        loadError = null
        loading = true
        try {
            val page = repo.dyAuthorPosts(authorId, cursor, own, section)
            posts = page
            showing = (if (cursor.isEmpty()) page.items else showing + page.items).distinctBy { it.id }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            loadError = failure.message ?: "列表加载失败"
        } finally {
            loading = false
        }
    }
    LaunchedEffect(authorId, section, generation, nextRequest) { fetchPosts(nextRequest.orEmpty()) }

    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = colors.label)
            }
            Text(if (own) "我的主页" else "作者主页", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, color = colors.label)
            TextButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, profileUri))
                } catch (_: ActivityNotFoundException) {
                    externalFailed = true
                }
            }) { Text(if (followRequested) "在抖音中关注" else "在抖音中打开") }
            if (own) TextButton(onClick = onSwitchAccount) { Text("切换账号") }
        }
        val user = profile
        LazyVerticalGrid(
            columns = GridCells.Adaptive(140.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val avatar = user?.avatar.orEmpty().ifBlank { video.avatar }
                    if (avatar.isBlank()) {
                        Icon(Icons.Default.Person, null, Modifier.size(76.dp), tint = colors.secondaryLabel)
                    } else {
                        AsyncImage(CoreManager.imageUrl("dy", avatar), null,
                            Modifier.size(76.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(user?.name.orEmpty().ifBlank { video.author.ifBlank { "抖音用户" } },
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = colors.label)
                        if (user != null) {
                            Text("关注 ${formatCount(user.following.toLong())}   粉丝 ${formatCount(user.followers.toLong())}   获赞 ${formatCount(user.liked.toLong())}",
                                color = colors.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                            if (user.handle.isNotBlank()) Text("抖音号 ${user.handle}",
                                color = colors.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                            if (user.signature.isNotBlank()) Text(user.signature, color = colors.label)
                        }
                        if (externalFailed) Text("设备没有可打开抖音主页的应用", color = colors.secondaryLabel)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((key, label) in if (own) accountSections else accountSections.take(1)) {
                        Column(Modifier.clickable { section = key }.padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, fontWeight = if (key == section) FontWeight.Bold else FontWeight.Normal,
                                color = if (key == section) colors.label else colors.secondaryLabel)
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.width(22.dp).height(3.dp).clip(CircleShape)
                                .background(if (key == section) colors.accent else androidx.compose.ui.graphics.Color.Transparent))
                        }
                    }
                }
            }
            items(showing, key = { it.id }) { item ->
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(colors.cardBackground)
                        .clickable { onPlay(item) }
                ) {
                    AsyncImage(CoreManager.imageUrl("dy", item.cover.ifBlank { item.poster }), null,
                        Modifier.fillMaxWidth().aspectRatio(1.2f), contentScale = ContentScale.Crop)
                    Text(item.desc.ifBlank { if (item.isAlbum) "图文作品" else "视频作品" },
                        modifier = Modifier.padding(9.dp), color = colors.label,
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    val next = posts?.takeIf { it.hasMore }?.cursor.orEmpty()
                    when {
                        loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        loadError != null -> {
                            Text(loadError.orEmpty(), Modifier.weight(1f), color = colors.secondaryLabel)
                            TextButton(onClick = { generation++ }) { Text("重试") }
                        }
                        next.isNotBlank() -> TextButton(onClick = { nextRequest = next }) {
                            Text("加载更多")
                        }
                        showing.isEmpty() -> Text("此栏目暂无内容", color = colors.secondaryLabel)
                    }
                }
            }
        }
    }
}
