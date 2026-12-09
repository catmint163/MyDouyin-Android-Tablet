package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import dev.margbug.mydouyin.data.requiresTikTokVerification
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.components.formatPublishDate
import dev.margbug.mydouyin.ui.state.SearchSessionState
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException

internal sealed interface SearchDestination {
    data class Douyin(val video: DyVideo) : SearchDestination
    data class Hongguo(val seriesId: String) : SearchDestination
    data class Bili(val bvid: String, val cid: Long) : SearchDestination
    data class Platform(val card: PlatformCard) : SearchDestination
}

internal data class SourceSearchHit(
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val ratio: Float,
    val destination: SearchDestination
)

internal data class DouyinSearchCursor(val offset: Int, val searchId: String)

@Stable
internal class SourceSearchResults {
    var submitted by mutableStateOf("")
        private set
    var request by mutableIntStateOf(0)
        private set
    var results by mutableStateOf<List<SourceSearchHit>>(emptyList())
    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var needsLogin by mutableStateOf(false)
    var needsTikTokVerification by mutableStateOf(false)
    var nextDouyinPage by mutableStateOf<DouyinSearchCursor?>(null)
    var grid by mutableStateOf(LazyGridState())
        private set

    fun submit(query: String) {
        submitted = query
        grid = LazyGridState()
        results = emptyList()
        nextDouyinPage = null
        error = null
        needsLogin = false
        needsTikTokVerification = false
        loading = true
        loadingMore = false
        request++
    }

    fun loadMore() {
        if (loading || loadingMore || nextDouyinPage == null || needsLogin) return
        error = null
        loadingMore = true
        request++
    }
}

private fun DyVideo.toSearchHit() = SourceSearchHit(
    desc.ifBlank { author }, author.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty(),
    CoreManager.imageUrl("dy", wideCover.ifBlank { cover.ifBlank { poster } }),
    4f / 3f, SearchDestination.Douyin(this)
)

@Composable
internal fun rememberSourceSearchResults(mode: AppMode, repo: CoreRepository): SourceSearchResults {
    val context = LocalContext.current
    val state = remember(mode) { SourceSearchResults() }
    val request = state.request
    LaunchedEffect(state, request) {
        if (request == 0 || request != state.request) return@LaunchedEffect
        try {
            val submitted = state.submitted
            val results = when (mode) {
                AppMode.DOUYIN -> {
                    val cursor = state.nextDouyinPage
                    val page = repo.dySearch(submitted, cursor?.offset ?: 0, cursor?.searchId.orEmpty())
                    if (request != state.request) return@LaunchedEffect
                    state.nextDouyinPage = if (page.hasMore) DouyinSearchCursor(page.cursor, page.searchId) else null
                    val seen = state.results.mapNotNull {
                        (it.destination as? SearchDestination.Douyin)?.video?.id
                    }.toHashSet()
                    state.results + page.items.filter { seen.add(it.id) }.map { it.toSearchHit() }
                }
                AppMode.HONGGUO -> repo.hgSearch(submitted).items.map { series ->
                    SourceSearchHit(series.title, series.displayStatus, CoreManager.imageUrl("hg", series.coverUrl),
                        3f / 4f, SearchDestination.Hongguo(series.id))
                }
                AppMode.BILI -> repo.biliSearch(submitted).items.map { video ->
                    SourceSearchHit(video.title, video.author, CoreManager.imageUrl("bili", video.cover),
                        16f / 9f, SearchDestination.Bili(video.bvid, video.cid))
                }
                else -> {
                    val core = PlatformCore.get(context)
                    core.search(mode.sourceId, submitted).map { card ->
                        SourceSearchHit(card.title, card.author.ifBlank { card.subtitle }, core.imageUrl(card),
                            card.coverRatio, SearchDestination.Platform(card))
                    }
                }
            }
            if (request == state.request) state.results = results
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (request == state.request) {
                state.needsLogin = failure is DouyinSearchLoginRequired
                state.needsTikTokVerification = mode == AppMode.TIKTOK && failure.requiresTikTokVerification()
                state.error = if (state.needsTikTokVerification) "TikTok 要求完成网页验证" else failure.message ?: "搜索失败"
            }
        } finally {
            if (request == state.request) {
                state.loading = false
                state.loadingMore = false
            }
        }
    }
    return state
}

@Composable
internal fun SearchScreen(
    mode: AppMode,
    state: SearchSessionState,
    searchResults: SourceSearchResults,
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
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val submitted = searchResults.submitted
    val results = searchResults.results
    val loading = searchResults.loading
    val error = searchResults.error
    val grid = searchResults.grid
    var verifying by remember(mode) { mutableStateOf(false) }

    fun search() {
        val query = state.query.trim()
        if (query.isEmpty()) return
        focus.clearFocus()
        keyboard?.hide()
        searchResults.submit(query)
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

    if (mode == AppMode.DOUYIN) {
        LaunchedEffect(searchResults, grid) {
            snapshotFlow {
                val layout = grid.layoutInfo
                val resultCount = searchResults.results.size
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index
                if (searchResults.nextDouyinPage != null && !searchResults.loading && !searchResults.loadingMore &&
                    searchResults.error == null && layout.totalItemsCount == resultCount + 1 &&
                    lastVisible != null && lastVisible >= resultCount - 3
                ) searchResults.request else null
            }.collect { request ->
                if (request != null && request == searchResults.request) searchResults.loadMore()
            }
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
        } else if (loading || (results.isEmpty() && searchResults.nextDouyinPage == null)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loading) {
                    CircularProgressIndicator(color = colors.accent)
                } else if (error != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, color = colors.secondaryLabel)
                        if (searchResults.needsLogin) TextButton(onClick = onDouyinLogin) { Text("登录抖音") }
                        else if (searchResults.needsTikTokVerification) {
                            TextButton(onClick = { verifying = true }) { Text("前往网页验证") }
                        }
                        else TextButton(onClick = ::search) { Text("重试") }
                    }
                } else {
                    Text("在${mode.label}未找到「$submitted」", color = colors.secondaryLabel)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(164.dp),
                state = grid,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 16.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(results) { hit ->
                    val video = (hit.destination as? SearchDestination.Douyin)?.video
                    val youtube = (hit.destination as? SearchDestination.Platform)?.card?.takeIf { it.source == "youtube" }
                    DesktopMediaCard(
                        source = "", cover = hit.imageUrl.orEmpty(), title = hit.title,
                        metadata = youtube?.author ?: hit.subtitle,
                        onClick = {
                            when (val destination = hit.destination) {
                                is SearchDestination.Douyin -> onOpenDouyinVideo(destination.video)
                                is SearchDestination.Hongguo -> onOpenHongguoSeries(destination.seriesId, 1)
                                is SearchDestination.Bili -> onOpenBiliVideo(destination.bvid, destination.cid)
                                is SearchDestination.Platform -> onOpenPlatformVideo(destination.card)
                            }
                        },
                        ratio = hit.ratio,
                        likes = video?.takeUnless { it.isLive }?.let { formatCount(it.likes.toLong()) },
                        duration = video?.takeIf { !it.isAlbum && !it.isLive && it.durationMs > 0 }
                            ?.let { formatDuration(it.durationMs) } ?: youtube?.youtubeDuration,
                        publishedDate = video?.createdAt?.takeIf { it > 0 }?.let(::formatPublishDate),
                        secondaryMetadata = youtube?.subtitle
                    )
                }
                if (mode == AppMode.DOUYIN) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                            when {
                                searchResults.loadingMore -> CircularProgressIndicator(Modifier.size(24.dp), color = colors.accent)
                                error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(error, color = colors.secondaryLabel)
                                    if (searchResults.needsLogin) TextButton(onClick = onDouyinLogin) { Text("登录抖音") }
                                    else TextButton(onClick = searchResults::loadMore) { Text("重试加载") }
                                }
                                searchResults.nextDouyinPage != null -> TextButton(onClick = searchResults::loadMore) { Text("加载更多") }
                                else -> Text("没有更多结果", color = colors.secondaryLabel)
                            }
                        }
                    }
                }
            }
        }
    }
    if (verifying) TikTokVerificationDialog(onDismiss = { verifying = false }, onRetry = {
        verifying = false
        searchResults.submit(submitted)
    })
}

internal val PlatformCard.coverRatio: Float
    get() = when (aspect) {
        "2:3" -> 2f / 3f
        "3:4" -> 3f / 4f
        "9:16" -> 9f / 16f
        else -> 16f / 9f
    }
