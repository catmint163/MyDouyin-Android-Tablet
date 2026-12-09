package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.PlatformLoginCookie
import dev.margbug.mydouyin.data.TikTokRegion
import dev.margbug.mydouyin.core.TIKTOK_WEB_USER_AGENT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val TIKTOK_ORIGIN = "https://www.tiktok.com/"

@Composable
internal fun TikTokLoginDialog(onDismiss: () -> Unit, onLogin: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    TikTokWebDialog(
        onDismissRequest = onDismiss,
        title = "登录 TikTok",
        status = error,
        path = "login",
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val cookies = CookieManager.getInstance().getCookie(TIKTOK_ORIGIN).orEmpty()
                    .split(';').mapNotNull { entry ->
                        val parts = entry.split('=', limit = 2)
                        val name = parts.first().trim()
                        val value = parts.getOrNull(1)?.trim().orEmpty()
                        if (name.isEmpty() || value.isEmpty()) null else PlatformLoginCookie(name, value)
                    }
                if (cookies.none { it.name in setOf("sessionid", "sessionid_ss", "sid_tt") }) {
                    error = "请先在网页完成登录"
                } else {
                    busy = true
                    scope.launch {
                        try {
                            PlatformCore.get(context).importTikTokLogin(cookies)
                            onLogin()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = "关联失败，请重新登录后重试"
                        } finally {
                            busy = false
                        }
                    }
                }
            }) { Text("已登录，关联此设备") }
        }
    )
}

@Composable
internal fun TikTokVerificationDialog(onDismiss: () -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    TikTokWebDialog(
        onDismissRequest = onDismiss,
        title = "TikTok 网页验证",
        status = error ?: "按官方网页提示完成验证，再返回重试。",
        path = "explore",
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        PlatformCore.get(context).refreshTikTokWebPage()
                        onRetry()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = "无法刷新 TikTok 网页，请重试"
                    } finally {
                        busy = false
                    }
                }
            }) { Text("已完成，重试") }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TikTokWebDialog(
    onDismissRequest: () -> Unit,
    title: String,
    status: String?,
    path: String,
    confirmButton: @Composable () -> Unit
) {
    val region by PlatformCore.tikTokRegion.collectAsState()
    val language = (region ?: TikTokRegion.US).language
    val address = remember(path, language) {
        (TIKTOK_ORIGIN + path).toHttpUrlOrNull()!!.newBuilder().addQueryParameter("lang", language).build().toString()
    }
    var loadError by remember(address) { mutableStateOf(false) }
    var loading by remember(address) { mutableStateOf(true) }
    var refresh by remember(address) { mutableIntStateOf(0) }
    Dialog(onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismissRequest) { Text("关闭") }
                    confirmButton()
                }
                if (status != null) Text(status, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    key(address, refresh) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                WebView(context).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    if (path != "login") {
                                        settings.userAgentString = TIKTOK_WEB_USER_AGENT
                                    }
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.setSupportZoom(true)
                                    settings.builtInZoomControls = true
                                    settings.displayZoomControls = false
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                                            loading = newProgress < 100 && !loadError
                                        }
                                    }
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                            val url = request.url.toString().toHttpUrlOrNull() ?: return true
                                            if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) {
                                                return true
                                            }
                                            return request.isForMainFrame && url.host != "tiktok.com" &&
                                                !url.host.endsWith(".tiktok.com")
                                        }
                                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                            if (request.isForMainFrame) {
                                                loadError = true
                                                loading = false
                                            }
                                        }
                                    }
                                    loadUrl(address)
                                }
                            },
                            onRelease = { view ->
                                view.stopLoading()
                                view.destroy()
                            }
                        )
                    }
                    if (loadError) Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.wrapContentSize(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("无法打开 TikTok 网页，请检查网络后重试。")
                            TextButton(onClick = { loadError = false; loading = true; refresh++ }) { Text("重新加载网页") }
                        }
                    }
                }
            }
        }
    }
}
