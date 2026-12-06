package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.margbug.mydouyin.core.AppLauncher
import dev.margbug.mydouyin.core.DouyinCommentUnconfirmed
import dev.margbug.mydouyin.core.DouyinReplyVerification
import dev.margbug.mydouyin.core.DouyinWebBridge
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.ui.components.CommentReplyRetry
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class DouyinReplyRequest(
    val videoId: String,
    val commentId: String,
    val cursor: Int,
    val onLoaded: (CommentsResponse) -> Unit
)

internal data class DouyinCommentAccess(
    val videoId: String,
    val startCheck: Boolean,
    val replyRetry: CommentReplyRetry?,
    val onReady: (WebView) -> Unit
)

@Composable
internal fun DouyinLoginScreen(
    repo: CoreRepository,
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit,
    replyRequest: DouyinReplyRequest? = null,
    commentAccess: DouyinCommentAccess? = null
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val fitLoginForm = remember(context) {
        context.assets.open("douyin-login-layout.js").bufferedReader().use { it.readText() }
    }
    val scope = rememberCoroutineScope()
    val verifying = replyRequest != null
    var statusText by remember(verifying) {
        mutableStateOf(if (commentAccess?.replyRetry != null) "请在本页确认抖音已登录，再点「发送回复」"
            else if (commentAccess != null) "请在抖音页面登录或完成验证，再点「检查授权」"
            else if (verifying) "如抖音页面要求验证，完成后会继续加载回复"
            else "在网页完成登录后，点「同步登录态」")
    }
    var syncing by remember { mutableStateOf(false) }
    var replyUnconfirmed by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var retainedView by remember { mutableStateOf<WebView?>(null) }
    var qrMenuOpen by remember { mutableStateOf(false) }
    val dyInstalled = remember { AppLauncher.findInstalledDouyinPackage(context) != null }

    fun loadVerifiedReplies() {
        val request = replyRequest ?: return
        val view = webViewRef ?: return
        if (syncing) return
        syncing = true
        statusText = "正在通过抖音网页读取回复。如出现验证，请先在下方完成"
        scope.launch {
            try {
                val result = DouyinWebBridge.fetchRepliesOnPage(
                    view, request.videoId, request.commentId, request.cursor, interactive = true
                )
                request.onLoaded(result)
            } catch (_: DouyinReplyVerification) {
                statusText = "抖音仍在等待验证。完成后点「继续加载回复」"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                statusText = failure.message ?: "抖音暂未返回回复，请重试"
            } finally {
                syncing = false
            }
        }
    }

    LaunchedEffect(webViewRef, replyRequest) {
        if (replyRequest != null && webViewRef != null) loadVerifiedReplies()
    }

    fun checkCommentAccess() {
        val request = commentAccess ?: return
        val view = webViewRef ?: return
        if (syncing) return
        syncing = true
        statusText = "正在向抖音检查授权。如页面出现验证，请先完成"
        scope.launch {
            try {
                DouyinWebBridge.verifyCommentAccess(view, request.videoId)
                val cookies = CookieManager.getInstance().apply { flush() }
                    .getCookie(DouyinWebBridge.accountPage).orEmpty()
                val account = repo.dySaveCookies(cookies)
                check(account.user != null && account.loggedIn) { "抖音未确认账号登录，请在下方登录后再检查" }
                retainedView = view
                request.onReady(view)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                statusText = failure.message ?: "暂时无法确认抖音授权"
            } finally {
                syncing = false
            }
        }
    }

    fun retryCommentReply() {
        val request = commentAccess ?: return
        val retry = request.replyRetry ?: return
        val view = webViewRef ?: return
        if (syncing || replyUnconfirmed) return
        syncing = true
        statusText = "正在发送楼中楼回复。如抖音弹出验证，请在本页完成"
        scope.launch {
            try {
                retry(view)
                retainedView = view
                request.onReady(view)
            } catch (failure: DouyinReplyVerification) {
                statusText = failure.message.orEmpty() + "。如果网页没有验证提示，可以在下方抖音网页的评论区回复"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                replyUnconfirmed = failure is DouyinCommentUnconfirmed
                statusText = failure.message ?: "抖音未接受这条回复，请稍后重试"
            } finally {
                syncing = false
            }
        }
    }

    LaunchedEffect(webViewRef, commentAccess) {
        if (commentAccess?.startCheck == true && webViewRef != null) checkCommentAccess()
    }

    fun syncLogin() {
        if (syncing) return
        val cookies = CookieManager.getInstance().apply { flush() }
        val raw = cookies.getCookie(DouyinWebBridge.accountPage).orEmpty()
        val hasSession = raw.split(';').any { cookie ->
            cookie.substringBefore('=').trim() in setOf("sessionid", "sessionid_ss") &&
                cookie.substringAfter('=', "").isNotBlank()
        }
        syncing = true
        scope.launch {
            try {
                val account = if (hasSession) repo.dySaveCookies(raw) else repo.dySelf()
                if (account.loggedIn && account.user != null) {
                    onLoginSuccess()
                } else {
                    statusText = "抖音未确认账号登录。请在网页完成登录或验证后，再点「同步登录态」"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                statusText = "暂时无法确认抖音登录，请稍后再同步"
            } finally {
                syncing = false
            }
        }
    }

    fun captureAndOpenDouyin() {
        val wv = webViewRef
        if (wv != null && wv.width > 0 && wv.height > 0) {
            val bmp = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            wv.draw(canvas)
            val saved = AppLauncher.saveBitmapToGallery(context, bmp, "Douyin_Login_QR")
            bmp.recycle()
            val opened = AppLauncher.launchDouyinScan(context)
            statusText = when {
                saved && opened -> "已保存登录页截图到相册并唤起抖音，请在抖音扫一扫右上角「相册」选择"
                saved -> "已保存截图到相册，请打开抖音扫一扫识别"
                opened -> "已唤起抖音扫一扫"
                else -> "未检测到已安装的抖音客户端"
            }
        } else {
            AppLauncher.launchDouyinScan(context)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
    Column(Modifier.widthIn(max = 900.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 10.dp)) {
        CupertinoGlassSurface(
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = c.systemBlue)
                }
                Text(
                    text = if (commentAccess != null) "抖音评论授权" else if (verifying) "抖音账号验证" else "登录抖音",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = c.label,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Row {
                    IconButton(onClick = { webViewRef?.zoomBy(0.8f) }) {
                        Icon(Icons.Default.ZoomOut, contentDescription = "缩小网页", tint = c.label)
                    }
                    IconButton(onClick = { webViewRef?.zoomBy(1.25f) }) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "放大网页", tint = c.label)
                    }
                    if (dyInstalled && !verifying) {
                        Box {
                            IconButton(onClick = { qrMenuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "扫码选项", tint = c.label)
                            }
                            DropdownMenu(expanded = qrMenuOpen, onDismissRequest = { qrMenuOpen = false }) {
                                DropdownMenuItem(text = { Text("截屏二维码并打开抖音") }, onClick = {
                                    qrMenuOpen = false
                                    captureAndOpenDouyin()
                                })
                                DropdownMenuItem(text = { Text("扫一扫") }, onClick = {
                                    qrMenuOpen = false
                                    AppLauncher.launchDouyinScan(context)
                                })
                            }
                        }
                    }
                }
                TextButton(enabled = !syncing && !replyUnconfirmed, onClick = {
                    if (commentAccess?.replyRetry != null) retryCommentReply()
                    else if (commentAccess != null) checkCommentAccess()
                    else if (verifying) loadVerifiedReplies() else syncLogin()
                }) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = c.systemBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (commentAccess?.replyRetry != null) "发送回复" else if (commentAccess != null) "检查授权"
                        else if (verifying) "继续加载回复" else "同步登录态", color = c.systemBlue)
                }
            }
        }

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = c.secondaryLabel,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        AndroidView(
            factory = { ctx ->
                val browser = DouyinLoginWebView(ctx).apply {
                    @SuppressLint("SetJavaScriptEnabled")
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    isFocusableInTouchMode = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.userAgentString = DouyinWebBridge.desktopUserAgent
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            view.evaluateJavascript(fitLoginForm, null)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val host = uri.host.orEmpty()
                            return request.isForMainFrame &&
                                (uri.scheme != "https" || !(host == "douyin.com" ||
                                    host.endsWith(".douyin.com") || host == "sso.bytedance.com" ||
                                    host == "passport.bytedance.com"))
                        }
                    }
                    val url = if (commentAccess?.replyRetry != null) {
                        "https://www.douyin.com/video/${Uri.encode(commentAccess.videoId)}"
                    } else DouyinWebBridge.accountPage
                    loadUrl(url)
                    webViewRef = this
                }
                ScrollView(ctx).apply {
                    isFillViewport = true
                    isScrollbarFadingEnabled = false
                    addView(browser, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                }
            },
            onRelease = { viewport ->
                val wv = viewport.getChildAt(0) as WebView
                viewport.removeView(wv)
                if (retainedView !== wv) {
                    wv.stopLoading()
                    wv.destroy()
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 10.dp)
                .clip(RoundedCornerShape(14.dp))
        )
    }
    }
}

private class DouyinLoginWebView(context: Context) : WebView(context) {
    private val minimumViewportHeight = (800 * resources.displayMetrics.density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The outer scroller resizes with the keyboard. Keep the desktop form's own viewport tall.
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            maxOf(minimumViewportHeight, MeasureSpec.getSize(heightMeasureSpec))
        } else {
            minimumViewportHeight
        }
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }
}
