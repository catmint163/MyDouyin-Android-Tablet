package dev.margbug.mydouyin.core

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.DyContact
import dev.margbug.mydouyin.data.model.UnifiedComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume

internal class DouyinReplyVerification(message: String = "请在抖音页面完成账号验证后重试") : IllegalStateException(message)
internal class DouyinCommentLoginRequired : IllegalStateException("请登录抖音后继续")
internal class DouyinCommentUnconfirmed : IllegalStateException("抖音未确认结果，请先刷新评论区，确认未发表后再发送")

internal object DouyinWebBridge {
    const val accountPage = "https://www.douyin.com/user/self"
    const val desktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    private const val pageReady =
        "location.origin === 'https://www.douyin.com' && document.readyState === 'complete' && innerWidth > 0 && innerHeight > 0"
    private val challengePresent = """
        [...document.querySelectorAll('.captcha_verify_container, .vc-captcha-verify-container, #secsdk-captcha-drag-wrapper, iframe[src*="/verifycenter/captcha/"], #vc_captcha_wrapper, .second-verify-mask, .vc-second-valid-mask')]
          .some(el => el.getClientRects().length && getComputedStyle(el).visibility === 'visible')
    """.trimIndent()
    private val writes = Mutex()

    suspend fun fetchRepliesInBackground(context: Context, videoId: String, commentId: String, cursor: Int): CommentsResponse =
        withOfficialPage(context) { fetchRepliesOnPage(it, videoId, commentId, cursor) }

    private suspend fun <T> withOfficialPage(context: Context, action: suspend (WebView) -> T): T =
        withContext(Dispatchers.Main) {
            val view = officialWebView(context).apply {
                layout(0, 0, 1280, 720)
                loadUrl(accountPage)
            }
            try {
                action(view)
            } finally {
                view.stopLoading()
                view.destroy()
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    private fun officialWebView(context: Context) = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.userAgentString = desktopUserAgent
        settings.mediaPlaybackRequiresUserGesture = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && (request.url.scheme != "https" || request.url.host != "www.douyin.com")
        }
    }

    fun prepareSharePage(context: Context, link: Uri): WebView = officialWebView(context).apply {
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isFocusable = false
        isClickable = false
        isLongClickable = false
        loadUrl(link.toString())
    }

    suspend fun setCommentLiked(context: Context, video: String, comment: String, reply: Boolean, liked: Boolean, browser: WebView? = null) {
        val query = mapOf("cid" to comment, "aweme_id" to video, "digg_type" to (if (liked) "1" else "2"),
            "channel_id" to "0", "item_type" to "0", "level" to (if (reply) "3" else "1"))
        postCommentAction(context, "/aweme/v1/web/comment/digg", query, emptyMap(), browser)
    }

    suspend fun setRecommended(context: Context, id: String, recommended: Boolean) {
        val action = if (recommended) "submit" else "cancel"
        val body = buildMap {
            put("item_id", id)
            put("type", "2")
            put("source", "0")
            if (recommended) put("is_friend_recommend", "0")
        }
        postCommentAction(context, "/aweme/v1/web/familiar/recommend/$action",
            mapOf("app_name" to "douyin_web", "device_platform" to ""), body, null)
    }

    suspend fun markNotInterested(context: Context, id: String) {
        val item = mapOf("aweme_id" to id)
        postCommentAction(context, "/aweme/v1/web/commit/dislike/item/", item, item, null)
    }

    suspend fun shareTo(view: WebView, link: Uri, contact: DyContact, contacts: List<DyContact>) = writes.withLock {
        if (!hasOfficialSession()) throw DouyinCommentLoginRequired()
        val script = view.context.assets.open("douyin-share.js").bufferedReader().use { it.readText() }
        val args = JSONObject().put("name", contact.name).put("avatar", contact.avatar)
            .put("group", contact.group).put("path", link.encodedPath)
            .put("otherNames", JSONArray(contacts.filter { it.id != contact.id && it.group == contact.group }.map { it.name }))
        withContext(Dispatchers.Main) {
            if (view.url != link.toString()) view.loadUrl(link.toString())
            val result = withTimeoutOrNull(60_000) {
                val ready = "location.origin === 'https://www.douyin.com' && location.pathname === ${JSONObject.quote(link.encodedPath)} && document.readyState !== 'loading'"
                while (evaluate(view, ready) != "true") {
                    delay(150)
                }
                val key = JSONObject.quote(UUID.randomUUID().toString())
                evaluate(view, "void ($script)($args, $key)")
                val resultQuery = "window.androidShareResults?.[$key] ?? null"
                var raw = evaluate(view, resultQuery)
                while (raw == "null" || raw.isBlank()) {
                    if (evaluate(view, challengePresent) == "true") throw DouyinReplyVerification()
                    delay(200)
                    raw = evaluate(view, resultQuery)
                }
                JSONObject(raw)
            } ?: error("抖音未确认发送，请在会话里查看结果")
            check(result.optBoolean("ok")) { result.optString("message", "分享失败") }
        }
    }

    suspend fun publishComment(context: Context, video: String, text: String, root: String?, reply: String?, browser: WebView? = null,
        interactive: Boolean = false): UnifiedComment? {
        val body = buildMap {
            put("aweme_id", video)
            put("text", text)
            put("text_extra", "[]")
            put("comment_send_celltime", "0")
            put("comment_video_celltime", "0")
            if (!root.isNullOrBlank()) {
                put("reply_id", root)
                put("reply_to_reply_id", reply ?: "0")
            }
        }
        val result = postCommentAction(context, "/aweme/v1/web/comment/publish", emptyMap(), body, browser, interactive)
        val comment = result.optJSONObject("comment") ?: return null
        return parseRepliesJson(JSONObject().put("comments", JSONArray().put(comment)).toString(), 0)
            .items.firstOrNull()?.takeIf { it.id.isNotBlank() }
    }

    private suspend fun postCommentAction(
        context: Context, path: String, query: Map<String, String>, body: Map<String, String>, browser: WebView?,
        interactive: Boolean = false
    ): JSONObject = writes.withLock {
        val perform: suspend (WebView) -> JSONObject = { view ->
            awaitOfficialPage(view)
            if (!hasOfficialSession()) throw DouyinCommentLoginRequired()
            awaitWebClient(view)
            if (interactive && evaluate(view, challengePresent) == "true") throw DouyinReplyVerification()
            val requestKey = JSONObject.quote(UUID.randomUUID().toString())
            evaluate(view, """
                (() => {
                  if (location.origin !== 'https://www.douyin.com') return;
                  const query = new URLSearchParams({
                    app_name:'aweme', enter_from:'video_detail', previous_page:'video_detail',
                    device_platform:'webapp', aid:'6383', channel:'channel_pc_web',
                    pc_client_type:'1', version_code:'170400', version_name:'17.4.0',
                    ...${JSONObject(query)}
                  });
                  const cookie = Object.fromEntries(document.cookie.split(';').map(x => x.trim().split(/=(.*)/s).slice(0,2)).filter(x => x.length === 2));
                  const fp = cookie.s_v_web_id || cookie.verifyFp;
                  for (const [k,v] of Object.entries({msToken:cookie.msToken, webid:cookie.webid, verifyFp:fp, fp})) {
                    if (v) query.set(k, v);
                  }
                  window.androidCommentReceipt = { key:$requestKey, response:null };
                  const accept = result => {
                    if (window.androidCommentReceipt?.key === $requestKey) window.androidCommentReceipt.response = result;
                  };
                  fetch(${JSONObject.quote(path)}+'?'+query,{
                    method:'POST', credentials:'include',
                    headers:{'content-type':'application/x-www-form-urlencoded; charset=UTF-8','x-secsdk-csrf-token':'DOWNGRADE'},
                    body:new URLSearchParams(${JSONObject(body)}).toString()
                  }).then(async response => {
                    accept({code:response.status, verify:response.headers.has('X-Vc-Bdturing-Parameters'), body:await response.text()});
                  }).catch(() => accept({code:0}));
                })()
            """.trimIndent())
            val receipt = "window.androidCommentReceipt?.key === $requestKey ? window.androidCommentReceipt.response : null"
            val response = withTimeoutOrNull(if (interactive) 300_000 else 16_000) {
                val ordinaryDeadline = android.os.SystemClock.elapsedRealtime() + 16_000
                var challengeSeen = false
                var raw = evaluate(view, receipt)
                while (raw == "null" || raw.isBlank()) {
                    if (evaluate(view, challengePresent) == "true") {
                        if (!interactive) throw DouyinReplyVerification()
                        challengeSeen = true
                    }
                    if (!challengeSeen && android.os.SystemClock.elapsedRealtime() >= ordinaryDeadline) {
                        throw DouyinCommentUnconfirmed()
                    }
                    delay(250)
                    raw = evaluate(view, receipt)
                }
                JSONObject(raw)
            } ?: throw DouyinCommentUnconfirmed()
            if (response.optBoolean("verify") || response.optInt("code") == 403) throw DouyinReplyVerification()
            if (response.optInt("code") == 401) throw DouyinCommentLoginRequired()
            val raw = response.optString("body")
            if (response.optInt("code") != 200 || raw.isBlank()) throw DouyinCommentUnconfirmed()
            val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: throw DouyinCommentUnconfirmed()
            val status = parsed.optInt("status_code", -1)
            val message = parsed.optCleanString("status_msg").take(100)
            if (status == 8) throw DouyinCommentLoginRequired()
            if (status == 2483 || message.contains("验证")) {
                throw DouyinReplyVerification(message.ifBlank { "抖音拒绝了这次回复（$status）" })
            }
            check(status == 0) { message.ifBlank { "抖音未接受操作（$status）" } }
            parsed
        }
        if (browser == null) withOfficialPage(context, action = perform) else withContext(Dispatchers.Main) { perform(browser) }
    }

    private fun hasOfficialSession(): Boolean =
        CookieManager.getInstance().getCookie(accountPage).orEmpty().split(';').any { cookie ->
            cookie.substringBefore('=').trim() in setOf("sessionid", "sessionid_ss") &&
                cookie.substringAfter('=', "").isNotBlank()
        }

    // The desktop verifies with a read. The user's original write is never replayed.
    suspend fun verifyCommentAccess(view: WebView, videoId: String) {
        awaitOfficialPage(view)
        if (!hasOfficialSession()) throw DouyinCommentLoginRequired()
        awaitWebClient(view)
        val endpoint = Uri.parse("/aweme/v1/web/comment/list/").buildUpon()
            .appendQueryParameter("device_platform", "webapp")
            .appendQueryParameter("aid", "6383")
            .appendQueryParameter("channel", "channel_pc_web")
            .appendQueryParameter("aweme_id", videoId)
            .appendQueryParameter("cursor", "0")
            .appendQueryParameter("count", "20")
            .appendQueryParameter("item_type", "0")
            .appendQueryParameter("insert_ids", "")
            .appendQueryParameter("whale_cut_token", "")
            .appendQueryParameter("cut_version", "1")
            .appendQueryParameter("rcFT", "")
            .build().toString()
        evaluate(view, """
            (() => {
              if (!($pageReady)) return;
              window.androidCommentAccess = null;
              fetch(${JSONObject.quote(endpoint)}, {credentials:'include'}).then(async response => {
                const body = await response.text();
                let status = -1;
                try { status = JSON.parse(body).status_code ?? -1; } catch (_) {}
                window.androidCommentAccess = {code:response.status, verify:response.headers.has('X-Vc-Bdturing-Parameters'), status};
              }).catch(() => { window.androidCommentAccess = {code:0}; });
            })()
        """.trimIndent())
        val response = withTimeoutOrNull(300_000) {
            var raw = evaluate(view, "window.androidCommentAccess ?? null")
            while (raw == "null" || raw.isBlank()) {
                delay(300)
                raw = evaluate(view, "window.androidCommentAccess ?? null")
            }
            JSONObject(raw)
        } ?: throw DouyinReplyVerification()
        if (response.optInt("code") == 401 || response.optInt("status") == 8) throw DouyinCommentLoginRequired()
        if (response.optInt("code") != 200 || response.optInt("status", -1) != 0 || response.optBoolean("verify")) {
            throw DouyinReplyVerification()
        }
    }

    private suspend fun awaitOfficialPage(view: WebView) {
        check(withTimeoutOrNull(12_000) {
            while (evaluate(view, pageReady) != "true") delay(250)
            true
        } == true) { "请等抖音页面加载完成后再操作" }
    }

    private suspend fun awaitWebClient(view: WebView) {
        check(withTimeoutOrNull(12_000) {
            while (evaluate(view, "typeof window.bdms === 'object'") != "true") {
                if (evaluate(view, challengePresent) == "true") throw DouyinReplyVerification()
                delay(250)
            }
            true
        } == true) { "抖音网页仍在加载，请稍后重试" }
    }

    suspend fun fetchRepliesOnPage(
        view: WebView, videoId: String, commentId: String, cursor: Int, interactive: Boolean = false
    ): CommentsResponse {
        val atDouyin = "location.origin === 'https://www.douyin.com'"
        val ready = withTimeoutOrNull(12_000) {
            while (evaluate(view, "($atDouyin) && document.readyState === 'complete' && innerWidth > 0 && innerHeight > 0") != "true") {
                delay(250)
            }
            true
        }
        if (ready != true) throw DouyinReplyVerification()
        val endpoint = Uri.parse("/aweme/v1/web/comment/list/reply/").buildUpon()
            .appendQueryParameter("device_platform", "webapp")
            .appendQueryParameter("aid", "6383")
            .appendQueryParameter("channel", "channel_pc_web")
            .appendQueryParameter("item_id", videoId)
            .appendQueryParameter("comment_id", commentId)
            .appendQueryParameter("cut_version", "1")
            .appendQueryParameter("cursor", cursor.toString())
            .appendQueryParameter("count", "20")
            .appendQueryParameter("item_type", "0")
            .build().toString()
        val requestKey = JSONObject.quote(UUID.randomUUID().toString())
        val response = "window.androidReplyResult?.[$requestKey]"
        evaluate(view, """
            (() => {
              if (!($atDouyin)) return;
              const replies = window.androidReplyResult ??= {};
              replies[$requestKey] = null;
              fetch(${JSONObject.quote(endpoint)}, {credentials: 'include'})
                .then(async result => {
                  replies[$requestKey] = {code: result.status, verify: result.headers.has('X-Vc-Bdturing-Parameters'), body: await result.text()};
                })
                .catch(() => { replies[$requestKey] = {code: 0}; });
            })()
        """.trimIndent())
        val result = try {
            withTimeoutOrNull(if (interactive) 300_000 else 12_000) {
                var raw = evaluate(view, "$response ?? null")
                while (raw == "null" || raw.isBlank()) {
                    delay(250)
                    raw = evaluate(view, "$response ?? null")
                }
                JSONObject(raw)
            }
        } finally {
            evaluate(view, "if (window.androidReplyResult) delete window.androidReplyResult[$requestKey]")
        }
        val body = result?.optString("body").orEmpty()
        if (result == null || result.optBoolean("verify") || body.isBlank()) throw DouyinReplyVerification()
        check(result.optInt("code") == 200) { "抖音回复暂不可用（HTTP ${result.optInt("code")}）" }
        return parseRepliesJson(body, cursor)
    }

    private suspend fun evaluate(view: WebView, script: String): String = suspendCancellableCoroutine { call ->
        view.evaluateJavascript(script) { if (call.isActive) call.resume(it.orEmpty()) }
    }

    private fun JSONObject.optCleanString(key: String): String =
        if (isNull(key)) "" else optString(key, "").takeUnless { it == "null" }.orEmpty()

    private fun JSONObject.firstMediaUrl(vararg fields: String): String? =
        fields.firstNotNullOfOrNull { key ->
            optJSONObject(key)?.optJSONArray("url_list")?.optString(0)
                ?.takeUnless { it.isBlank() || it == "null" }
        }

    private fun parseRepliesJson(raw: String, prevCursor: Int): CommentsResponse {
        val root = JSONObject(raw)
        val statusCode = root.optInt("status_code", 0)
        if (statusCode != 0) {
            throw IllegalStateException("抖音回复接口返回状态 $statusCode")
        }
        val arr = root.optJSONArray("comments") ?: root.optJSONArray("reply_comments")
        val items = mutableListOf<UnifiedComment>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val user = c.optJSONObject("user")
                val avatar = user?.optJSONObject("avatar_thumb")?.optJSONArray("url_list")?.optString(0).orEmpty()
                val pics = mutableListOf<String>()
                val imgArr = c.optJSONArray("image_list")
                if (imgArr != null) {
                    for (k in 0 until imgArr.length()) {
                        val im = imgArr.optJSONObject(k) ?: continue
                        im.firstMediaUrl("origin_url", "medium_url", "thumb_url")?.let(pics::add)
                    }
                }
                val sticker = c.optJSONObject("sticker")?.firstMediaUrl("static_url", "animate_url")
                if (sticker != null && sticker !in pics) pics.add(sticker)
                val text = c.optCleanString("text")
                val cid = c.optCleanString("cid")
                items.add(
                    UnifiedComment(
                        id = cid,
                        author = user?.optCleanString("nickname").orEmpty(),
                        authorId = user?.optCleanString("sec_uid").orEmpty(),
                        avatar = if (avatar == "null") "" else avatar,
                        text = if (sticker != null && text.trim() == "[表情]") "" else text,
                        place = c.optCleanString("ip_label"),
                        replyTo = c.optCleanString("reply_to_username"),
                        likes = c.optLong("digg_count", 0L),
                        liked = c.optBoolean("user_digged") || c.optInt("user_digged") != 0,
                        replies = c.optLong("reply_comment_total", 0L),
                        createdAt = c.optLong("create_time", 0L) * 1000L,
                        pics = pics
                    )
                )
            }
        }
        val nextCursor = root.optInt("cursor", prevCursor)
        val hasMore = (root.optBoolean("has_more") || root.optInt("has_more", 0) != 0) && nextCursor > prevCursor
        return CommentsResponse(
            items = items,
            cursor = nextCursor.toString(),
            hasMore = hasMore,
            guestLimited = false
        )
    }

}
