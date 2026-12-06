package dev.margbug.mydouyin.core

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

internal data class LivePageMessages(
    val connected: Boolean,
    val messages: List<DouyinLiveMessage>,
    val hasMoreFrames: Boolean = false
)

// The official room page owns the push session and acknowledges its messages.
internal class DouyinLiveWebSession @SuppressLint("SetJavaScriptEnabled") constructor(context: Context, private val webRid: String) {
    private val view: WebView

    init {
        require(webRid.isNotEmpty() && webRid.all(Char::isDigit))
        check(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) { "当前 WebView 版本无法接收直播弹幕" }
        view = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.isForMainFrame && (request.url.scheme != "https" || request.url.host != "live.douyin.com")

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url
                    val path = url.path.orEmpty()
                    if (url.host.orEmpty().startsWith("pull-") || listOf(".m3u8", ".flv", ".m4s", ".mp4").any { path.endsWith(it) }) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(byteArrayOf()))
                    }
                    return null
                }
            }
            WebViewCompat.addDocumentStartJavaScript(this, pushListener, setOf("https://live.douyin.com"))
            layout(0, 0, 1280, 720)
            loadUrl(Uri.Builder().scheme("https").authority("live.douyin.com").appendPath(webRid).build().toString())
        }
    }

    suspend fun read(): LivePageMessages {
        val raw = evaluate("window.androidLiveMessages?.() ?? null")
        return withContext(Dispatchers.Default) {
            val batch = runCatching { JSONArray(raw) }.getOrNull()
                ?: return@withContext LivePageMessages(false, emptyList())
            val frames = batch.optJSONArray(1) ?: JSONArray()
            val messages = (0 until frames.length()).flatMap { index ->
                runCatching { decodePushFrame(Base64.decode(frames.getString(index), Base64.DEFAULT)) }.getOrDefault(emptyList())
            }
            LivePageMessages(batch.optBoolean(0), messages, batch.optBoolean(2))
        }
    }

    suspend fun send(roomId: String, message: String) {
        require(roomId.isNotEmpty() && roomId.all(Char::isDigit)) { "直播间信息未就绪" }
        require(message.isNotBlank() && message.codePointCount(0, message.length) <= 50) { "请输入 1 到 50 个字" }
        val ready = withTimeoutOrNull(10_000) {
            while (evaluate("location.origin === 'https://live.douyin.com' && location.pathname === '/$webRid' && typeof window.bdms === 'object'") != "true") delay(250)
            true
        }
        check(ready == true) { "直播网页还没准备好" }
        evaluate("""
            (() => {
              if (location.origin !== 'https://live.douyin.com' || location.pathname !== '/$webRid') return;
              window.androidChatReceipt = null;
              const query = new URLSearchParams({
                aid: '6383', app_name: 'douyin_web', live_id: '1', device_platform: 'web',
                language: navigator.language, cookie_enabled: navigator.cookieEnabled,
                screen_width: screen.width, screen_height: screen.height,
                browser_language: navigator.language, browser_platform: navigator.platform,
                enter_from: window.__INVISIBLE_QUERY__?.enter_from_merge ?? '',
                room_id: ${JSONObject.quote(roomId)}, content: ${JSONObject.quote(message)}, type: '0'
              });
              const request = new XMLHttpRequest();
              request.open('GET', '/webcast/room/chat/?' + query);
              request.withCredentials = true;
              request.timeout = 8000;
              request.setRequestHeader('Content-Type', 'application/json');
              request.onload = () => {
                try {
                  const result = JSON.parse(request.responseText);
                  window.androidChatReceipt = {code: result.status_code ?? -1, message: result.data?.prompts || result.data?.toast || ''};
                } catch (_) { window.androidChatReceipt = {code: -1}; }
              };
              request.onerror = request.ontimeout = () => { window.androidChatReceipt = {code: -1}; };
              request.send();
            })()
        """.trimIndent())
        val receipt = withTimeoutOrNull(10_000) {
            var raw = evaluate("window.androidChatReceipt ?? null")
            while (raw == "null" || raw.isBlank()) {
                delay(200)
                raw = evaluate("window.androidChatReceipt ?? null")
            }
            runCatching { JSONObject(raw) }.getOrNull()
        }
        val code = receipt?.optInt("code", -1) ?: -1
        check(code == 0) {
            receipt?.optString("message")?.take(100)?.takeIf(String::isNotBlank)
                ?: if (code == -1) "未收到发送确认，请先在互动栏查看" else "抖音拒绝了发送（$code）"
        }
    }

    private suspend fun evaluate(script: String): String = suspendCancellableCoroutine { call ->
        view.evaluateJavascript(script) { if (call.isActive) call.resume(it.orEmpty()) }
    }

    fun close() {
        view.stopLoading()
        view.destroy()
    }
}

private val pushListener = """
    if (window === window.top) {
      const frames = [];
      let open = false, last = 0, bufferedBytes = 0;
      window.androidLiveMessages = () => {
        const ready = [];
        let bytes = 0;
        while (frames.length && frames[0].done && bytes < 384 * 1024) {
          const frame = frames.shift();
          bufferedBytes -= frame.size;
          bytes += frame.size;
          if (frame.encoded) ready.push(frame.encoded);
        }
        return [open && Date.now() - last < 40000, ready, frames[0]?.done === true];
      };
      window.WebSocket = new Proxy(window.WebSocket, {
        construct(target, args, newTarget) {
          const socket = Reflect.construct(target, args, newTarget);
          const url = new URL(socket.url);
          if (url.protocol !== 'wss:' || !url.hostname.endsWith('.douyin.com') ||
              url.pathname.replace(/\/$/, '') !== '/webcast/im/push/v2') return socket;
          socket.addEventListener('open', () => { open = true; last = Date.now(); });
          socket.addEventListener('close', () => { open = false; });
          socket.addEventListener('message', async event => {
            last = Date.now();
            const data = event.data;
            const size = data.size ?? data.byteLength;
            if (typeof data === 'string' || !size || size > 512 * 1024) return;
            const frame = {size, done: false, encoded: ''};
            frames.push(frame);
            bufferedBytes += size;
            while (frames.length > 128 || bufferedBytes > 4 * 1024 * 1024) bufferedBytes -= frames.shift().size;
            try {
              const bytes = new Uint8Array(data instanceof Blob ? await data.arrayBuffer() : data);
              let text = '';
              for (let i = 0; i < bytes.length; i += 8192) text += String.fromCharCode(...bytes.subarray(i, i + 8192));
              frame.encoded = btoa(text);
            } catch (_) {
              frame.encoded = '';
            } finally { frame.done = true; }
          });
          return socket;
        }
      });
    }
""".trimIndent()
