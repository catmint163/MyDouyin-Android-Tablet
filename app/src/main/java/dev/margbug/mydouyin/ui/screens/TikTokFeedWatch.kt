package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.data.PlatformCard
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.PlatformFeed
import dev.margbug.mydouyin.data.requiresTikTokVerification
import dev.margbug.mydouyin.ui.theme.AppMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.SocketTimeoutException

@Composable
internal fun TikTokFeedWatch(
    section: PlatformSection,
    signedIn: Boolean,
    accountRevision: Int,
    onLogin: () -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    historyScope: CoroutineScope
) {
    val context = LocalContext.current
    val inPip = LocalPlatformPictureInPicture.current
    val scope = rememberCoroutineScope()
    var core by remember { mutableStateOf<PlatformCore?>(null) }
    var page by remember(section, accountRevision) { mutableStateOf<PlatformFeed?>(null) }
    var cards by remember(section, accountRevision) { mutableStateOf<List<PlatformCard>>(emptyList()) }
    var error by remember(section, accountRevision) { mutableStateOf<String?>(null) }
    var request by remember { mutableIntStateOf(0) }
    var retryingConnection by remember(section) { mutableStateOf(false) }
    var loadingMore by remember(section) { mutableStateOf(false) }
    var moreError by remember(section) { mutableStateOf<String?>(null) }
    var verificationRequired by remember(section) { mutableStateOf(false) }
    var moreVerificationRequired by remember(section) { mutableStateOf(false) }
    var verification by remember(section) { mutableStateOf<Boolean?>(null) }
    var continuous by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    val latestFullscreenChanged by rememberUpdatedState(onFullscreenChanged)

    DisposableEffect(Unit) { onDispose { latestFullscreenChanged(false) } }

    LaunchedEffect(section, accountRevision, request) {
        page = null
        cards = emptyList()
        error = null
        verificationRequired = false
        moreError = null
        moreVerificationRequired = false
        retryingConnection = false
        try {
            val client = PlatformCore.get(context)
            core = client
            val feed = try {
                client.feed("tiktok", section.channel)
            } catch (failure: IOException) {
                if (failure !is SocketTimeoutException && failure.message?.contains("连不上") != true) throw failure
                retryingConnection = true
                client.feed("tiktok", section.channel)
            }
            page = feed
            cards = feed.items.distinctBy { it.id }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val message = failure.message.orEmpty()
            verificationRequired = failure.requiresTikTokVerification()
            error = when {
                verificationRequired -> "TikTok 要求完成网页验证"
                "连不上" in message -> "TikTok 连接失败，请检查平板的网络或代理设置"
                else -> message.ifBlank { "视频加载失败" }
            }
        }
    }

    suspend fun loadMore() {
        val client = core ?: return
        val current = page ?: return
        if (loadingMore || !current.hasMore || current.nextCursor.isBlank()) return
        loadingMore = true
        moreError = null
        moreVerificationRequired = false
        try {
            val next = client.feed("tiktok", section.channel, current.nextCursor)
            if (page === current) {
                page = next.copy(hasMore = next.hasMore && next.nextCursor != current.nextCursor)
                cards = (cards + next.items).distinctBy { it.id }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            moreVerificationRequired = failure.requiresTikTokVerification()
            moreError = failure.message ?: "下一页加载失败"
        } finally {
            loadingMore = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (cards.isEmpty()) {
            Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    error != null -> {
                        Text(error.orEmpty(), color = Color.White)
                        Row {
                            if (verificationRequired) {
                                TextButton(onClick = { verification = false }) { Text("前往网页验证") }
                            } else {
                                if (!signedIn) TextButton(onClick = onLogin) { Text("登录 TikTok") }
                                TextButton(onClick = { request++ }) { Text("重试") }
                            }
                        }
                    }
                    page == null -> {
                        CircularProgressIndicator()
                        Text(if (retryingConnection) "正在重新连接 TikTok" else "正在加载 ${section.tab.title}",
                            color = Color.White, modifier = Modifier.padding(top = 12.dp))
                    }
                    else -> Text("暂无视频", color = Color.White)
                }
            }
        } else key(section, accountRevision, request) {
            val pager = rememberPagerState(pageCount = { cards.size })
            LaunchedEffect(pager.settledPage) {
                if (pager.settledPage >= cards.lastIndex - 1) loadMore()
            }
            VerticalPager(pager, modifier = Modifier.fillMaxSize(), key = { cards[it].id }) { index ->
                val card = cards[index]
                if (pager.settledPage == index) {
                    PlatformWatchScreen(
                        card = card, signedIn = signedIn, onLogin = onLogin, onBack = null,
                        onOpenRelated = {}, historyScope = historyScope,
                        continuous = continuous, onContinuousChange = { continuous = it },
                        onFullscreenChanged = {
                            fullscreen = it
                            onFullscreenChanged(it)
                        },
                        onEnded = {
                            if (continuous) scope.launch {
                                if (index == cards.lastIndex) {
                                    snapshotFlow { loadingMore }.first { !it }
                                    if (index == cards.lastIndex) loadMore()
                                }
                                if (index < cards.lastIndex && pager.settledPage == index) {
                                    pager.animateScrollToPage(index + 1)
                                }
                            }
                        }
                    )
                } else {
                    AsyncImage(core?.imageUrl(card), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
            }
        }
        moreError?.takeUnless { fullscreen || inPip }?.let {
            TextButton(onClick = {
                if (moreVerificationRequired) verification = true else scope.launch { loadMore() }
            },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 84.dp)) {
                Text(if (moreVerificationRequired) "前往网页验证" else "重试加载下一页", color = Color.White)
            }
        }
    }
    verification?.let { loadNextPage ->
        TikTokVerificationDialog(onDismiss = { verification = null }, onRetry = {
            verification = null
            if (loadNextPage) scope.launch { loadMore() } else request++
        })
    }
}
