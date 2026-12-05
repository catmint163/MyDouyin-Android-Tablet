package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.model.BiliDetailResponse
import dev.margbug.mydouyin.data.model.DanmakuItem
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

internal enum class BiliWatchTab(val title: String, val icon: ImageVector) {
    EPISODES("选集", Icons.AutoMirrored.Filled.PlaylistPlay),
    COMMENTS("评论", Icons.AutoMirrored.Filled.Comment),
    RELATED("相关推荐", Icons.Default.Explore),
    DANMAKU("弹幕", Icons.Default.Subtitles)
}

@Composable
internal fun BiliWatchSidebar(
    detail: BiliDetailResponse,
    tab: BiliWatchTab,
    onSelect: (BiliWatchTab) -> Unit,
    currentCid: Long,
    danmaku: List<DanmakuItem>,
    onOpenVideo: (String, Long) -> Unit,
    onSelectPart: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    comments: @Composable () -> Unit
) {
    val c = LocalCupertinoColors.current
    val video = detail.video
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.clip(shape).background(c.cardBackground).border(1.dp, c.glassBorder, shape)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 5.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsyncImage(CoreManager.imageUrl("bili", video.avatar), null,
                Modifier.size(36.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f)) {
                Text(video.author.ifBlank { "UP 主" }, color = c.label, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (video.tname.isNotBlank()) Text(video.tname, color = c.secondaryLabel,
                    style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "关闭侧栏", tint = c.secondaryLabel) }
        }
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp)) {
            BiliWatchTab.entries.forEach { item ->
                val selected = item == tab
                val tint = if (selected) c.accent else c.secondaryLabel
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                        .selectable(selected, role = Role.Tab) { onSelect(item) }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(item.icon, null, Modifier.size(16.dp), tint = tint)
                    val title = if (item == BiliWatchTab.COMMENTS) "评论 ${formatCount(video.reply)}" else item.title
                    Text(title, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        modifier = Modifier.padding(top = 3.dp, bottom = 7.dp))
                    Box(Modifier.width(22.dp).height(2.dp).background(if (selected) c.accent else c.cardBackground))
                }
            }
        }
        HorizontalDivider(color = c.separator)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == BiliWatchTab.COMMENTS) {
                comments()
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(11.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (tab) {
                        BiliWatchTab.EPISODES -> {
                            if (detail.pages.size > 1) {
                                item { Text("分P选集", color = c.secondaryLabel, style = MaterialTheme.typography.labelLarge) }
                                items(detail.pages, key = { "part-${it.cid}" }) { part ->
                                    BiliSidebarItem("P${part.index}  ${part.part}", null, part.durationMs,
                                        selected = part.cid == currentCid, onClick = { onSelectPart(part.cid) })
                                }
                            }
                            detail.season?.takeIf { it.episodes.isNotEmpty() }?.let { season ->
                                item { Text(season.title, color = c.secondaryLabel, style = MaterialTheme.typography.labelLarge) }
                                items(season.episodes.distinctBy { it.bvid to it.cid },
                                    key = { "episode-${it.bvid}-${it.cid}" }) { episode ->
                                    val target = episode.bvid.ifBlank { video.bvid }
                                    BiliSidebarItem(episode.title, episode.cover, episode.durationMs,
                                        selected = target == video.bvid && episode.cid == currentCid,
                                        onClick = {
                                            if (target == video.bvid) onSelectPart(episode.cid)
                                            else onOpenVideo(target, episode.cid)
                                        })
                                }
                            }
                            if (detail.pages.size <= 1 && detail.season?.episodes.isNullOrEmpty()) {
                                item { Text("此视频没有其他选集", color = c.secondaryLabel) }
                            }
                        }
                        BiliWatchTab.RELATED -> {
                            items(detail.related.distinctBy { it.bvid }, key = { it.bvid }) { related ->
                                BiliSidebarItem(related.title, related.cover, related.durationMs,
                                    subtitle = "${related.author} · ${formatCount(related.view)}播放",
                                    onClick = { onOpenVideo(related.bvid, related.cid) })
                            }
                            if (detail.related.isEmpty()) item { Text("暂无相关推荐", color = c.secondaryLabel) }
                        }
                        BiliWatchTab.DANMAKU -> {
                            if (danmaku.isEmpty()) item { Text("暂无弹幕", color = c.secondaryLabel) }
                            items(danmaku) { message ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                        .clickable { onSeek(message.atMs) }.padding(6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Text(formatDuration(message.atMs), color = c.accent,
                                        style = MaterialTheme.typography.labelSmall)
                                    Text(message.text, color = c.label, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        BiliWatchTab.COMMENTS -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun BiliSidebarItem(
    title: String,
    cover: String?,
    duration: Long,
    selected: Boolean = false,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (selected) c.accent.copy(alpha = 0.14f) else c.cardBackground)
            .clickable(role = Role.Button, onClick = onClick).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!cover.isNullOrBlank()) {
            AsyncImage(CoreManager.imageUrl("bili", cover), null,
                Modifier.width(101.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(7.dp)),
                contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = if (selected) c.accent else c.label, maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            val meta = listOfNotNull(subtitle, duration.takeIf { it > 0 }?.let(::formatDuration)).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, color = c.secondaryLabel, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
    }
}
