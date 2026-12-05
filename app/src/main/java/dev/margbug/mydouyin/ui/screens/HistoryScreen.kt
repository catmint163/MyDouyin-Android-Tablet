package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.HubHistoryItem
import dev.margbug.mydouyin.ui.components.formatRelativeDate
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.HistorySessionState
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    repo: CoreRepository,
    state: HistorySessionState,
    onOpenItem: (HubHistoryItem) -> Unit
) {
    val c = LocalCupertinoColors.current
    val tabletLayout = LocalTabletLayout.current
    val scope = rememberCoroutineScope()
    var showClearConfirm by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableIntStateOf(0) }
    val filters = remember { listOf("all" to "全部", "douyin" to "抖音", "hongguo" to "红果", "bili" to "B站") }

    fun refreshHistory(showSpinner: Boolean = true) {
        scope.launch {
            if (showSpinner && state.items.isEmpty()) {
                state.loading = true
            }
            runCatching { repo.hubHistory() }.onSuccess {
                state.items = it
                state.loaded = true
            }
            state.loading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshHistory(showSpinner = !state.loaded)
    }

    val filteredItems = remember(state.items, selectedFilter) {
        val key = filters[selectedFilter].first
        if (key == "all") state.items else state.items.filter { it.src == key }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("观看历史", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.label)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { refreshHistory() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "刷新", tint = c.systemBlue)
                }
                if (state.items.isNotEmpty()) {
                    TextButton(onClick = { showClearConfirm = true }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = c.systemRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("清空", color = c.systemRed)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LiquidGlassSegmentedControl(
            items = filters,
            selectedIndex = selectedFilter,
            labelOf = { it.second },
            onSelect = { selectedFilter = it },
            height = 36.dp,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        when {
            state.loading && state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
            state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无观看记录", color = c.secondaryLabel)
            }
            filteredItems.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("该分类下暂无观看记录", color = c.secondaryLabel)
            }
            tabletLayout -> {
                val timeline = remember(filteredItems) {
                    val dateFormat = SimpleDateFormat("yyyy年M月d日", Locale.SIMPLIFIED_CHINESE)
                    filteredItems.groupBy { entry ->
                        if (entry.at > 0) dateFormat.format(Date(entry.at)) else "日期未知"
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(158.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 18.dp)
                ) {
                    timeline.forEach { (date, entries) ->
                        item(key = date, span = { GridItemSpan(maxLineSpan) }) {
                            Text(date, color = c.label, style = MaterialTheme.typography.titleSmall)
                        }
                        items(entries, key = { "${it.src}_${it.id}_${it.at}" }) { entry ->
                            val (source, platform) = when (entry.src) {
                                "hongguo" -> "hg" to "红果短剧"
                                "bili" -> "bili" to "B站"
                                else -> "dy" to "抖音"
                            }
                            val episode = if (entry.ep > 0) " · 第${entry.ep}集" else ""
                            DesktopMediaCard(
                                source, entry.cover, entry.title.ifBlank { entry.id },
                                "$platform$episode · ${formatRelativeDate(entry.at)}",
                                { onOpenItem(entry) }, ratio = 3f / 4f
                            )
                        }
                    }
                }
            }
            else -> LazyColumn(
                state = state.listState,
                contentPadding = PaddingValues(
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                        if (tabletLayout) 20.dp else 100.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredItems, key = { "${it.src}_${it.id}_${it.at}" }) { item ->
                    val imgSrc = when (item.src) {
                        "hongguo" -> "hg"
                        "bili" -> "bili"
                        else -> "dy"
                    }
                    val srcLabel = when (item.src) {
                        "hongguo" -> "红果短剧"
                        "bili" -> "B站"
                        else -> "抖音"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .cupertinoPressScale()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.cardBackground)
                            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                            .clickable { onOpenItem(item) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = CoreManager.imageUrl(imgSrc, item.cover),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 96.dp, height = 64.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = item.title.ifBlank { item.id },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.label
                            )
                            val epLabel = if (item.ep > 0) " · 第${item.ep}集" else ""
                            Text(
                                text = "$srcLabel$epLabel · ${formatRelativeDate(item.at)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.secondaryLabel
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清空观看历史", fontWeight = FontWeight.Bold) },
            text = { Text("清空后将移除所有平台的本地观看记录，是否继续？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        scope.launch {
                            runCatching { repo.clearHistory() }.onSuccess { state.items = emptyList() }
                        }
                    }
                ) {
                    Text("清空", color = c.systemRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = c.systemBlue)
                }
            }
        )
    }
}
