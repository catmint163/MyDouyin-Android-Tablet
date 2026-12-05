package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DyUser
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.components.formatCount
import kotlinx.coroutines.CancellationException

internal val LocalOpenDouyinAuthor =
    compositionLocalOf<((DyVideo, Boolean) -> Unit)?> { null }

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun DouyinAuthorScreen(
    repo: CoreRepository,
    video: DyVideo,
    followRequested: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val profileUri = remember(video.authorId) {
        Uri.Builder().scheme("https").authority("www.douyin.com")
            .appendPath("user").appendPath(video.authorId).build()
    }
    var profile by remember(video.authorId) { mutableStateOf<DyUser?>(null) }
    LaunchedEffect(video.authorId) {
        profile = try {
            repo.dyAuthor(video.authorId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    var attempt by remember(profileUri) { mutableIntStateOf(0) }
    var loading by remember(profileUri) { mutableStateOf(true) }
    var pageFailed by remember(profileUri) { mutableStateOf(false) }
    var externalFailed by remember(profileUri) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回视频")
            }
            Column(Modifier.weight(1f)) {
                Text(profile?.name?.ifBlank { null } ?: video.author.ifBlank { "作者主页" },
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (followRequested) {
                    Text("在抖音主页点关注", style = MaterialTheme.typography.labelSmall)
                } else {
                    profile?.let {
                        Text("${formatCount(it.followers.toLong())} 粉丝 · ${it.works} 作品",
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            TextButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, profileUri))
                } catch (_: ActivityNotFoundException) {
                    externalFailed = true
                }
            }) { Text("在抖音中打开") }
        }
        if (externalFailed) Text("设备没有可打开该链接的应用", Modifier.padding(horizontal = 16.dp))
        if (pageFailed) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("抖音主页加载失败")
                Button(onClick = {
                    pageFailed = false
                    loading = true
                    attempt++
                }) { Text("重试") }
            }
        } else {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            key(profileUri, attempt) {
                AndroidView(
                    factory = { viewContext ->
                        WebView(viewContext).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val host = request.url.host.orEmpty()
                                    return request.url.scheme != "https" ||
                                        (host != "douyin.com" && !host.endsWith(".douyin.com"))
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    loading = false
                                }

                                override fun onReceivedError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    error: WebResourceError
                                ) {
                                    if (request.isForMainFrame) pageFailed = true
                                }

                                override fun onReceivedHttpError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    errorResponse: WebResourceResponse
                                ) {
                                    if (request.isForMainFrame) pageFailed = true
                                }
                            }
                            loadUrl(profileUri.toString())
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    onRelease = { webView ->
                        webView.stopLoading()
                        webView.destroy()
                    }
                )
            }
        }
    }
}
