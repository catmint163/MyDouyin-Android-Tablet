package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DyUserPosts
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.state.DouyinSectionState
import dev.margbug.mydouyin.ui.state.DouyinSubTab
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException

@Composable
internal fun DouyinSectionPage(
    repo: CoreRepository,
    tab: DouyinSubTab,
    page: DouyinSectionState,
    accountKey: String?,
    onLogin: () -> Unit,
    onOpen: (DyVideo) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 16.dp
) {
    val colors = LocalCupertinoColors.current
    val tablet = LocalTabletLayout.current
    val drama = tab == DouyinSubTab.DRAMA
    val following = tab == DouyinSubTab.FOLLOWING

    suspend fun fetch(reset: Boolean) {
        page.loading = true
        page.error = null
        try {
            val cursor = if (reset) "" else page.cursor
            val next = if (drama) {
                val index = cursor.toIntOrNull() ?: 1
                val items = repo.dyDramaPage(index)
                DyUserPosts(items = items, cursor = (index + 1).toString(), hasMore = items.isNotEmpty())
            } else repo.dySocial(if (following) "following" else "friends", cursor)
            val previous = if (reset) emptyList() else page.items
            val merged = (previous + next.items).distinctBy(DyVideo::id)
            page.items = merged
            page.cursor = next.cursor
            page.hasMore = next.hasMore && (!drama || merged.size > previous.size)
            page.initialized = true
            if (reset) page.grid.requestScrollToItem(0)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            page.error = "${tab.label}暂时加载失败"
        } finally {
            page.loading = false
        }
    }

    val allowed = drama || accountKey != null
    var pagingRequest by remember(page, page.revision) { mutableIntStateOf(0) }
    LaunchedEffect(page, page.revision, allowed, pagingRequest) {
        if (allowed && (!page.initialized || pagingRequest > 0)) fetch(!page.initialized)
    }
    if (drama) {
        LaunchedEffect(page, page.revision) {
            snapshotFlow {
                val layout = page.grid.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                page.cursor.takeIf {
                    page.initialized && page.hasMore && !page.loading && page.error == null &&
                        layout.totalItemsCount == page.items.size + 2 && lastVisible >= layout.totalItemsCount - 3
                }
            }.collect { cursor ->
                if (cursor != null && cursor == page.cursor && !page.loading) pagingRequest++
            }
        }
    }
    LaunchedEffect(page, page.revision, allowed) {
        if (allowed && following) {
            try {
                page.liveRooms = repo.dyFollowedLive().distinctBy(DyVideo::id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The followed videos remain available if the live rooms fail to load.
            }
        }
    }

    if (!allowed) {
        Box(modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("登录抖音后查看${tab.label}", color = colors.label)
                Button(onClick = onLogin) { Text("登录抖音") }
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = if (tablet) GridCells.Adaptive(155.dp) else GridCells.Fixed(2),
        modifier = modifier.fillMaxSize().background(colors.background),
        state = page.grid,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(tab.label, color = colors.label, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 4.dp))
        }
        if (following && page.liveRooms.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("关注的直播", color = colors.label, fontWeight = FontWeight.Medium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(page.liveRooms, key = DyVideo::id) { item ->
                            Box(Modifier.width(123.dp)) {
                                DouyinVideoCard(item, badge = liveCardBadge(item)) { onOpen(item) }
                            }
                        }
                    }
                }
            }
        }
        items(page.items, key = DyVideo::id) { item ->
            DouyinVideoCard(item, badge = item.takeIf { it.isLive }?.let(::liveCardBadge)) { onOpen(item) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                when {
                    page.loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    page.error != null -> {
                        Text(page.error.orEmpty(), color = colors.secondaryLabel)
                        TextButton(onClick = { pagingRequest++ }) { Text("重试") }
                    }
                    page.hasMore && !drama -> TextButton(onClick = { pagingRequest++ }) { Text("加载更多") }
                    page.initialized && page.items.isEmpty() -> Text(
                        when (tab) {
                            DouyinSubTab.FOLLOWING -> "暂时没有关注账号的新作品"
                            DouyinSubTab.FRIENDS -> "暂时没有朋友分享的作品"
                            else -> "暂时没有可播放的短剧"
                        }, color = colors.secondaryLabel
                    )
                }
            }
        }
    }
}

private fun liveCardBadge(item: DyVideo): String =
    item.live?.viewers.orEmpty().let { if (it.isBlank()) "直播中" else "直播中 · $it" }
