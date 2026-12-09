package dev.margbug.mydouyin.core

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

internal const val TIKTOK_WEB_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/** Implements the upstream Android core's authenticated loopback webview.eval contract. */
internal class PlatformWebBridge(
    private val context: Context,
    private val http: OkHttpClient,
    private val request: Request,
    scope: CoroutineScope,
    private val tikTokLanguage: () -> String
) {
    private val connected = MutableStateFlow(false)
    private val json = Json { ignoreUnknownKeys = true }
    private val pages = mutableMapOf<String, SigningPage>()
    private var sequence = 0L

    init {
        scope.launch {
            while (isActive) {
                connect()
                delay(1_000)
            }
        }
    }

    suspend fun awaitConnection() {
        if (withTimeoutOrNull(5_000) { connected.first { it } } == null) {
            throw IOException("Android 网页播放服务连接失败，请重试")
        }
    }

    suspend fun resetTikTokPage() = withContext(Dispatchers.Main) {
        pages["www.tiktok.com"]?.reset()
    }

    private suspend fun connect() = coroutineScope {
        val closed = CompletableDeferred<Unit>()
        val socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected.value = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                launch { respond(text)?.let { webSocket.send(it) } }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                closed.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                closed.complete(Unit)
            }
        })
        try {
            closed.await()
        } finally {
            connected.value = false
            socket.cancel()
            coroutineContext.cancelChildren()
        }
    }

    private suspend fun respond(frame: String): String? {
        val call = runCatching { json.decodeFromString<WebCall>(frame) }.getOrNull() ?: return null
        val reply = try {
            require(call.method == "webview.eval") { "不支持的网页操作" }
            val url = call.params.url.toHttpUrlOrNull()
            require(url != null && url.host in signingHosts && url.isSameSite(url.host)) {
                "不支持的网页地址"
            }
            val result = withTimeout(call.params.timeoutMs.coerceIn(1, 45_000)) {
                withContext(Dispatchers.Main) {
                    val page = pages.getOrPut(url.host) { SigningPage(url.host) }
                    val pageUrl = if (url.host == "www.tiktok.com" && url.encodedPath == "/explore") {
                        url.newBuilder().setQueryParameter("lang", tikTokLanguage()).build()
                    } else url
                    page.evaluate(pageUrl, call.params.js)
                }
            }
            WebReply(call.id, result = result)
        } catch (_: TimeoutCancellationException) {
            WebReply(call.id, error = "网页请求超时，请检查网络后重试")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            WebReply(call.id, error = failure.message ?: "Android 网页请求失败")
        }
        return json.encodeToString(WebReply.serializer(), reply)
    }

    private inner class SigningPage(private val host: String) {
        private val lock = Mutex()
        private var browser: WebView? = null
        private var requested: HttpUrl? = null
        private var ready: CompletableDeferred<Unit>? = null

        suspend fun reset() = lock.withLock {
            val previous = browser
            browser = null
            requested = null
            ready = null
            previous?.destroy()
        }

        suspend fun evaluate(url: HttpUrl, js: String): WebResult = lock.withLock {
            val view = browser ?: createBrowser().also { browser = it }
            if (requested != url) {
                requested = url
                ready = CompletableDeferred()
                view.loadUrl(url.toString())
            }
            try {
                ready?.await()
                val pageUrl = view.url?.toHttpUrlOrNull()
                check(pageUrl?.isSameSite(host) == true) { "网页跳转到其他站点，请重试" }

                // evaluateJavascript returns immediately for a Promise. Poll only this call's result
                // on the trusted page, without exposing an Android JavaScript interface to frames.
                val key = JsonPrimitive("__mydouyinResult${++sequence}")
                view.evaluateJavascript(
                    """
                    Promise.resolve().then(() => (
                    ${js.trim().trimEnd(';')}
                    )).then(
                        value => { window[$key] = JSON.stringify({value}); },
                        error => { window[$key] = JSON.stringify({error: String(error)}); }
                    );
                    """.trimIndent(),
                    null
                )
                WebResult(awaitResult(view, key), CookieManager.getInstance().getCookie(url.toString()).orEmpty())
            } catch (failure: Exception) {
                // Retry a load that failed or timed out. Completed pages keep their JavaScript state.
                if (ready?.isCompleted != true || failure is TimeoutCancellationException ||
                    failure !is CancellationException
                ) {
                    requested = null
                    view.stopLoading()
                }
                throw failure
            }
        }

        private suspend fun awaitResult(view: WebView, key: JsonPrimitive): String {
            val readResult = """
                (() => {
                    const result = window[$key];
                    delete window[$key];
                    return result;
                })()
            """.trimIndent()
            while (true) {
                delay(125)
                check(browser === view && view.url?.toHttpUrlOrNull()?.isSameSite(host) == true) {
                    "网页已关闭或跳转，请重试"
                }
                val raw = suspendCancellableCoroutine { continuation ->
                    view.evaluateJavascript(readResult) { continuation.resume(it) }
                }
                if (raw == "null") continue
                val result = json.decodeFromString<ScriptResult>(json.decodeFromString<String>(raw))
                result.error?.let { throw IOException(it) }
                return result.value.orEmpty()
            }
        }

        @SuppressLint("SetJavaScriptEnabled")
        private fun createBrowser(): WebView = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            if (host == "www.tiktok.com") settings.userAgentString = TIKTOK_WEB_USER_AGENT

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val blocked = request.isForMainFrame &&
                        request.url.toString().toHttpUrlOrNull()?.isSameSite(host) != true
                    if (blocked) ready?.completeExceptionally(IOException("网页跳转到其他站点"))
                    return blocked
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (url == view.url && url.toHttpUrlOrNull()?.isSameSite(host) == true) ready?.complete(Unit)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        ready?.completeExceptionally(IOException("网页打开失败（${error.description}）"))
                    }
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                    if (request.isForMainFrame) {
                        ready?.completeExceptionally(IOException("网页打开失败（HTTP ${error.statusCode}）"))
                    }
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    ready?.completeExceptionally(IOException("网页进程已退出，请重试"))
                    requested = null
                    browser = null
                    view.destroy()
                    return true
                }
            }
        }
    }

    @Serializable private data class WebCall(val id: String, val method: String, val params: WebParams)
    @Serializable private data class WebParams(val url: String, val js: String, val timeoutMs: Long = 20_000)
    @Serializable private data class WebResult(val value: String, val cookies: String)
    @Serializable private data class WebReply(val id: String, val result: WebResult? = null, val error: String? = null)
    @Serializable private data class ScriptResult(val value: String? = null, val error: String? = null)

    private companion object {
        val signingHosts = setOf("www.youtube.com", "www.tiktok.com")

        fun HttpUrl.isSameSite(expectedHost: String) =
            isHttps && port == 443 && host == expectedHost && username.isEmpty() && password.isEmpty()
    }
}
