package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.DouyinSearchLoginRequired
import dev.margbug.mydouyin.data.PlatformCard
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.state.SearchSessionState
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException

private data class SourceSearchHit(
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val ratio: Float,
    val open: () -> Unit
)

@Composable
internal fun SearchScreen(
    mode: AppMode,
    repo: CoreRepository,
    state: SearchSessionState,
    onOpenDouyinVideo: (DyVideo) -> Unit,
    onOpenHongguoSeries: (String, Int) -> Unit,
    onOpenBiliVideo: (String, Long) -> Unit,
    onOpenPlatformVideo: (PlatformCard) -> Unit,
    onDouyinLogin: () -> Unit,
    focusRequest: Int = 0,
    onSearchFocused: () -> Unit = {},
    submitRequest: Int = 0,
    onSearchSubmitted: () -> Unit = {}
) {
    val colors = LocalCupertinoColors.current
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var submitted by remember(mode) { mutableStateOf("") }
    var request by remember(mode) { mutableIntStateOf(0) }
    var results by remember(mode) { mutableStateOf<List<SourceSearchHit>>(emptyList()) }
    var loading by remember(mode) { mutableStateOf(false) }
    var error by remember(mode) { mutableStateOf<String?>(null) }
    var needsLogin by remember(mode) { mutableStateOf(false) }

    fun search() {
        val query = state.query.trim()
        if (query.isEmpty()) return
        focus.clearFocus()
        keyboard?.hide()
        submitted = query
        request++
    }

    LaunchedEffect(submitRequest) {
        if (submitRequest > 0) {
            search()
            onSearchSubmitted()
        }
    }

    LaunchedEffect(focusRequest) {
        if (focusRequest > 0) {
            focusRequester.requestFocus()
            keyboard?.show()
            onSearchFocused()
        }
    }

    LaunchedEffect(mode, request) {
        if (request == 0) return@LaunchedEffect
        loading = true
        error = null
        needsLogin = false
        results = emptyList()
        try {
            results = when (mode) {
                AppMode.DOUYIN -> repo.dySearch(submitted, reset = true).map { video ->
                    SourceSearchHit(video.desc.ifBlank { video.author }, video.author,
                        CoreManager.imageUrl("dy", video.wideCover.ifBlank { video.cover.ifBlank { video.poster } }),
                        4f / 3f) { onOpenDouyinVideo(video) }
                }
                AppMode.HONGGUO -> repo.hgSearch(submitted).items.map { series ->
                    SourceSearchHit(series.title, series.displayStatus, CoreManager.imageUrl("hg", series.coverUrl), 3f / 4f) {
                        onOpenHongguoSeries(series.id, 1)
                    }
                }
                AppMode.BILI -> repo.biliSearch(submitted).items.map { video ->
                    SourceSearchHit(video.title, video.author, CoreManager.imageUrl("bili", video.cover), 16f / 9f) {
                        onOpenBiliVideo(video.bvid, video.cid)
                    }
                }
                else -> {
                    val core = PlatformCore.get(context)
                    core.search(mode.sourceId, submitted).map { card ->
                        SourceSearchHit(card.title, card.author.ifBlank { card.subtitle }, core.imageUrl(card), card.coverRatio) {
                            onOpenPlatformVideo(card)
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            needsLogin = failure is DouyinSearchLoginRequired
            error = failure.message ?: "搜索失败"
        } finally {
            loading = false
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(Brush.radialGradient(listOf(colors.secondaryBackground, colors.background)))
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        val landing = submitted.isEmpty()
        if (landing) Spacer(Modifier.weight(1f))
        Column(
            Modifier.widthIn(max = if (landing) 460.dp else 600.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (landing) "引力场" else "${mode.label}搜索",
                color = colors.label, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = state.query,
                onValueChange = { state.query = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = { Text("搜索${mode.label}") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                trailingIcon = {
                    IconButton(onClick = ::search) { Icon(Icons.Default.Search, "搜索${mode.label}") }
                }
            )
        }
        if (landing) {
            Spacer(Modifier.weight(1f))
        } else if (loading || error != null || results.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loading) {
                    CircularProgressIndicator(color = colors.accent)
                } else if (error != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error.orEmpty(), color = colors.secondaryLabel)
                        if (needsLogin) TextButton(onClick = onDouyinLogin) { Text("登录抖音") }
                        else TextButton(onClick = ::search) { Text("重试") }
                    }
                } else {
                    Text("在${mode.label}未找到「$submitted」", color = colors.secondaryLabel)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(164.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 16.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(results) { hit ->
                    DesktopMediaCard(
                        source = "", cover = hit.imageUrl.orEmpty(), title = hit.title,
                        metadata = hit.subtitle, onClick = hit.open, ratio = hit.ratio
                    )
                }
            }
        }
    }
}

internal val PlatformCard.coverRatio: Float
    get() = when (aspect) {
        "2:3" -> 2f / 3f
        "3:4" -> 3f / 4f
        "9:16" -> 9f / 16f
        else -> 16f / 9f
    }
