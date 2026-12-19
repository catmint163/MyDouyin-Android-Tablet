package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.SlimProgressBar
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.components.formatRelativeDate
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.cupertino.GlassIconButton
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

@Composable
internal fun LivePlaybackBar(
    playing: Boolean,
    viewers: String,
    danmaku: Boolean,
    muted: Boolean,
    fullscreen: Boolean,
    onPlay: () -> Unit,
    onDanmaku: () -> Unit,
    onMute: () -> Unit,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    quality: String? = null,
    onQuality: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    interaction: Boolean = false,
    onInteraction: (() -> Unit)? = null,
    onEnterRoom: (() -> Unit)? = null,
    onPictureInPicture: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        Row(
            Modifier.horizontalScroll(rememberScrollState()).widthIn(min = width),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveBarIcon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (playing) "暂停直播" else "播放直播", onPlay)
                Row(Modifier.padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).background(LocalCupertinoColors.current.accent, CircleShape))
                    Text(if (viewers.isBlank()) "直播中" else "直播中 · $viewers 人在看",
                        color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                if (onEnterRoom != null) {
                    TextButton(onClick = onEnterRoom,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                        Text("进入直播间")
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveBarIcon(Icons.Default.Subtitles, if (danmaku) "关闭直播弹幕" else "打开直播弹幕", onDanmaku, danmaku)
                if (onInteraction != null) {
                    LiveBarIcon(Icons.AutoMirrored.Filled.Comment, if (interaction) "关闭直播互动" else "打开直播互动",
                        onInteraction, interaction)
                }
                if (onShare != null) LiveBarIcon(Icons.Default.Share, "分享直播间", onShare)
                if (quality != null && onQuality != null) {
                    TextButton(onClick = onQuality,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                        Text(quality, style = MaterialTheme.typography.labelMedium)
                    }
                }
                LiveBarIcon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    if (muted) "取消静音" else "静音", onMute)
                if (onPictureInPicture != null) {
                    LiveBarIcon(Icons.Default.PictureInPictureAlt, "小窗播放（画中画）", onPictureInPicture)
                }
                LiveBarIcon(if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    if (fullscreen) "退出直播全屏" else "直播全屏", onFullscreen)
            }
        }
    }
}

@Composable
private fun LiveBarIcon(icon: ImageVector, label: String, onClick: () -> Unit, selected: Boolean = false) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(icon, label, tint = if (selected) LocalCupertinoColors.current.accent else Color.White,
            modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun DouyinCollectionPill(name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val foreground = Color.White.copy(alpha = 0.90f)
    FloatingGlass(
        modifier = modifier.widthIn(max = 420.dp),
        shape = RoundedCornerShape(8.dp),
        onMedia = true
    ) {
        Row(
            Modifier.clickable(role = Role.Button, onClickLabel = "打开合集", onClick = onClick)
                .heightIn(min = 28.dp)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Default.Layers, null, Modifier.size(14.dp), tint = foreground)
            Text(
                name.takeIf { it.isNotBlank() }?.let { "合集 · $it" } ?: "合集",
                color = foreground,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DesktopPlaybackBar(
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    danmaku: Boolean?,
    speed: Float,
    quality: String?,
    autoNext: Boolean?,
    muted: Boolean,
    zoom: Boolean,
    fullscreen: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleDanmaku: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onMute: () -> Unit,
    onZoom: (() -> Unit)?,
    onFullscreen: (() -> Unit)?,
    compact: Boolean = false,
    moreOptions: Boolean = false,
    onMoreOptionsChange: (Boolean) -> Unit = {},
    onPictureInPicture: (() -> Unit)? = null
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wideBar = maxWidth >= if (compact) 440.dp else 550.dp
        val showDanmaku = danmaku != null && maxWidth >= 420.dp
        val hasMoreOptions = compact && !wideBar && (autoNext != null || quality != null || onZoom != null)
        LaunchedEffect(hasMoreOptions, moreOptions) {
            if (!hasMoreOptions && moreOptions) onMoreOptionsChange(false)
        }
        Column {
            if (duration > 0) {
                SlimProgressBar(
                    posMs = position,
                    durMs = duration,
                    accentColor = Color.White,
                    onSeek = onSeek,
                    idleBarHeight = 2.dp,
                    barTouchHeight = 18.dp
                )
            }
            Row(
                Modifier.fillMaxWidth().height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                IconButton(onClick = onTogglePlay, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (isPlaying) "暂停" else "播放",
                        Modifier.size(18.dp), tint = Color.White
                    )
                }
                if (duration > 0) {
                    Text(
                        "${formatDuration(position)} / ${formatDuration(duration)}",
                        modifier = if (compact) Modifier.weight(1f) else Modifier,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showDanmaku) {
                    DesktopBarText("弹幕", onToggleDanmaku, danmaku)
                } else if (compact && danmaku != null) {
                    IconButton(onClick = onToggleDanmaku, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Subtitles, if (danmaku) "关闭弹幕" else "开启弹幕",
                            Modifier.size(17.dp), tint = Color.White.copy(alpha = if (danmaku) 1f else 0.58f))
                    }
                }
                if (!compact || duration <= 0) Spacer(Modifier.weight(1f))
                if (wideBar && autoNext != null) DesktopBarText("连播", onToggleAutoNext, autoNext)
                if (wideBar && quality != null) DesktopBarText(quality, onQuality)
                DesktopBarText(if (speed == 1f) "1×" else "${speed}×", onSpeed)
                IconButton(onClick = onMute, modifier = Modifier.size(32.dp)) {
                    Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        if (muted) "取消静音" else "静音", Modifier.size(17.dp), tint = Color.White)
                }
                if (wideBar && onZoom != null) {
                    IconButton(onClick = onZoom, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.CropFree, if (zoom) "适应画面" else "去黑边",
                            Modifier.size(17.dp), tint = if (zoom) LocalCupertinoColors.current.accent else Color.White)
                    }
                }
                if (hasMoreOptions) {
                    Box {
                        IconButton(onClick = { onMoreOptionsChange(true) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.MoreHoriz, "更多播放选项", Modifier.size(18.dp), tint = Color.White)
                        }
                        DropdownMenu(expanded = moreOptions, onDismissRequest = { onMoreOptionsChange(false) }) {
                            if (autoNext != null) {
                                DropdownMenuItem(
                                    text = { Text(if (autoNext) "关闭连播" else "开启连播") },
                                    onClick = {
                                        onMoreOptionsChange(false)
                                        onToggleAutoNext()
                                    }
                                )
                            }
                            if (quality != null) {
                                DropdownMenuItem(
                                    text = { Text("画质 · $quality") },
                                    onClick = {
                                        onMoreOptionsChange(false)
                                        onQuality()
                                    }
                                )
                            }
                            if (onZoom != null) {
                                DropdownMenuItem(
                                    text = { Text(if (zoom) "适应画面" else "去黑边") },
                                    onClick = {
                                        onMoreOptionsChange(false)
                                        onZoom()
                                    }
                                )
                            }
                        }
                    }
                }
                if (onPictureInPicture != null) {
                    IconButton(onClick = onPictureInPicture, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.PictureInPictureAlt, "小窗播放（画中画）", Modifier.size(18.dp), tint = Color.White)
                    }
                }
                if (onFullscreen != null) {
                    IconButton(onClick = onFullscreen, modifier = Modifier.size(32.dp)) {
                        Icon(if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            if (fullscreen) "退出全屏" else "全屏观看", Modifier.size(18.dp), tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopBarText(label: String, onClick: () -> Unit, active: Boolean? = null) {
    Box(
        Modifier.height(38.dp).clip(RoundedCornerShape(7.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            modifier = Modifier.widthIn(max = 68.dp),
            color = when (active) {
                true -> Color.White
                false -> Color.White.copy(alpha = 0.58f)
                null -> Color.White.copy(alpha = 0.88f)
            },
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun FeedPlaybackDock(
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    showDanmaku: Boolean,
    speed: Float,
    fullscreen: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleDanmaku: (() -> Unit)?,
    onSpeed: () -> Unit,
    onFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onPictureInPicture: (() -> Unit)? = null
) {
    val accent = LocalCupertinoColors.current.accent
    Column(modifier.fillMaxWidth()) {
        if (duration > 0) {
            SlimProgressBar(
                posMs = position,
                durMs = duration,
                accentColor = Color.White,
                trackColor = Color.White.copy(alpha = 0.32f),
                onSeek = onSeek,
                idleBarHeight = 2.dp,
                barTouchHeight = 22.dp
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassIconButton(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (isPlaying) "暂停" else "播放",
                    onTogglePlay,
                    tint = Color.White,
                    onMedia = true
                )
                if (duration > 0) {
                    Text(
                        "${formatDuration(position)} / ${formatDuration(duration)}",
                        color = Color.White.copy(alpha = 0.89f),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }
            Row(
                Modifier.padding(start = 8.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onToggleDanmaku != null) {
                    GlassIconButton(
                        Icons.Default.Subtitles,
                        if (showDanmaku) "关闭弹幕" else "开启弹幕",
                        onToggleDanmaku,
                        tint = if (showDanmaku) accent else Color.White,
                        onMedia = true,
                        selected = showDanmaku
                    )
                }
                FloatingGlass(Modifier.height(40.dp), onMedia = true) {
                    Box(
                        Modifier.fillMaxHeight().clickable(role = Role.Button, onClick = onSpeed).padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${speed}×", color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
                if (onPictureInPicture != null) {
                    GlassIconButton(Icons.Default.PictureInPictureAlt, "小窗播放（画中画）",
                        onPictureInPicture, tint = Color.White, onMedia = true)
                }
                if (onFullscreen != null) {
                    GlassIconButton(
                        if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        if (fullscreen) "退出全屏" else "全屏观看",
                        onFullscreen,
                        tint = Color.White,
                        onMedia = true
                    )
                }
            }
        }
    }
}

@Composable
internal fun FeedActionsRail(
    video: DyVideo,
    localLiked: Boolean,
    onLike: () -> Unit,
    onComments: () -> Unit,
    onShare: (() -> Unit)?,
    onOpenAuthor: ((followRequested: Boolean) -> Unit)? = null,
    onCollect: (() -> Unit)? = null,
    collected: Boolean = false,
    onListen: (() -> Unit)? = null,
    listening: Boolean = false,
    onMore: (() -> Unit)? = null,
    liveDanmaku: Boolean = false,
    modifier: Modifier = Modifier
) {
    FloatingGlass(modifier, shape = RoundedCornerShape(22.dp), onMedia = true) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (onOpenAuthor != null) {
                Box(Modifier.width(48.dp).height(56.dp), contentAlignment = Alignment.TopCenter) {
                    FloatingGlass(Modifier.size(43.dp), onMedia = true) {
                        Box(
                            Modifier.matchParentSize().border(1.2.dp, Color.White, CircleShape)
                                .clickable(role = Role.Button, onClickLabel = "打开作者主页") { onOpenAuthor(false) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (video.avatar.isBlank()) {
                                Icon(Icons.Default.Person, "打开 ${video.author} 的主页", tint = Color.White)
                            } else {
                                AsyncImage(
                                    model = CoreManager.imageUrl("dy", video.avatar),
                                    contentDescription = "打开 ${video.author} 的主页",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().padding(1.dp).clip(CircleShape)
                                )
                            }
                        }
                    }
                    Box(
                        Modifier.align(Alignment.BottomCenter).size(21.dp).clip(CircleShape)
                            .background(Color(0xFFFF2D55)).border(1.dp, Color.White, CircleShape)
                            .clickable(role = Role.Button) { onOpenAuthor(true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, "关注作者", Modifier.size(14.dp), tint = Color.White)
                    }
                }
            }
            if (video.isLive) {
                FeedAction(Icons.Default.Subtitles, "切换直播弹幕", "弹幕", onComments, liveDanmaku)
            } else {
                FeedAction(
                    Icons.Default.Favorite,
                    if (localLiked) "取消本地点赞" else "本地点赞",
                    formatCount(video.likes.toLong() + if (localLiked) 1 else 0),
                    onLike,
                    selected = localLiked
                )
                FeedAction(Icons.AutoMirrored.Filled.Comment, "打开评论", formatCount(video.comments.toLong()), onComments)
            }
            if (onCollect != null) {
                FeedAction(Icons.Default.Star, if (collected) "取消本地收藏" else "本地收藏",
                    formatCount(video.collects.toLong() + if (collected) 1 else 0), onCollect, collected)
            }
            if (onShare != null) {
                if (video.isLive) FeedAction(Icons.Default.Share, "分享直播间", "分享", onShare)
                else FeedAction(Icons.Default.Share, "分享作品", formatCount(video.shares.toLong()), onShare)
            }
            if (onListen != null) {
                FeedAction(Icons.Default.Headphones, "听抖音", if (listening) "收听中" else "听抖音", onListen, listening)
            }
            if (onMore != null) {
                Box(
                    Modifier.size(44.dp, 36.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onMore),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MoreHoriz, "更多操作", Modifier.size(19.dp), tint = Color.White)
                }
            }
        }
    }
}

@Composable
internal fun FeedVideoDetails(video: DyVideo, modifier: Modifier = Modifier, avatar: Boolean = true) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (avatar) AsyncImage(
                model = CoreManager.imageUrl("dy", video.avatar),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(26.dp).clip(CircleShape)
                    .border(0.6.dp, Color.White.copy(alpha = 0.7f), CircleShape)
            )
            Text(
                "@${video.author}",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!avatar && video.createdAt > 0L) {
                Text(
                    formatRelativeDate(video.createdAt),
                    color = Color.White.copy(alpha = 0.58f),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
        }
        if (video.desc.isNotBlank()) {
            Text(
                video.desc,
                color = Color.White.copy(alpha = 0.90f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun FeedAction(
    icon: ImageVector,
    label: String,
    count: String,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    val tint = if (selected) LocalCupertinoColors.current.accent else Color.White
    Column(
        Modifier.widthIn(min = 44.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp, 30.dp), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(19.dp), tint = tint)
        }
        Text(
            count,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall.copy(
                shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), blurRadius = 4f)
            ),
            maxLines = 1
        )
    }
}
