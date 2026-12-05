package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.PlatformLoginCookie
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val TIKTOK_ORIGIN = "https://www.tiktok.com/"

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TikTokLoginDialog(onDismiss: () -> Unit, onLogin: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(error ?: "登录 TikTok") },
        text = {
            AndroidView(
                modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 530.dp),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val url = request.url.toString().toHttpUrlOrNull() ?: return true
                                return !url.isHttps || url.port != 443 ||
                                    (url.host != "tiktok.com" && !url.host.endsWith(".tiktok.com"))
                            }
                        }
                        loadUrl("${TIKTOK_ORIGIN}login")
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                }
            )
        },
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
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
