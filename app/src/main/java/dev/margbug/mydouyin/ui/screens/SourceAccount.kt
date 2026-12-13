package dev.margbug.mydouyin.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.PlatformAuthCode
import dev.margbug.mydouyin.data.PlatformCard
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.PlatformFeed
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.theme.AppMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class SourceAccount(
    val name: String,
    val avatar: String? = null,
    val profile: Uri? = null
)

internal suspend fun loadSourceAccount(
    mode: AppMode,
    context: Context,
    repo: CoreRepository
): SourceAccount? = when (mode) {
    AppMode.DOUYIN -> repo.dySelf().takeIf { it.loggedIn }?.user?.let {
        SourceAccount(it.name, CoreManager.imageUrl("dy", it.avatar), it.id.takeIf(String::isNotBlank)?.let { id ->
            Uri.Builder().scheme("https").authority("www.douyin.com").appendPath("user").appendPath(id).build()
        })
    }
    AppMode.BILI -> repo.biliAuthStatus().takeIf { it.loggedIn }?.account?.let {
        SourceAccount(it.name, CoreManager.imageUrl("bili", it.avatar),
            if (it.mid > 0) Uri.parse("https://space.bilibili.com/${it.mid}") else null)
    }
    AppMode.TVBOX, AppMode.DONGPIAN -> null
    else -> PlatformCore.get(context).auth(mode.sourceId).takeIf { it.signedIn }?.let {
        SourceAccount(it.account, profile = if (mode == AppMode.YOUTUBE) {
            Uri.parse("https://www.youtube.com/feed/you")
        } else null)
    }
}

@Composable
internal fun SourceAccountButton(
    mode: AppMode,
    account: SourceAccount?,
    tint: Color,
    onClick: () -> Unit
) {
    val label = when {
        mode == AppMode.TVBOX -> "TVBox 订阅管理"
        account != null -> "${mode.label}个人主页"
        else -> "登录${mode.label}"
    }
    FloatingGlass(Modifier.size(34.dp), clear = true) {
        Box(
            Modifier.matchParentSize().clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            if (account == null) {
                Icon(if (mode == AppMode.TVBOX) Icons.Default.VideoLibrary else Icons.Default.Person,
                    null, Modifier.size(18.dp), tint = tint)
            } else {
                AccountAvatar(account, Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun AccountAvatar(account: SourceAccount, modifier: Modifier) {
    Box(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        val initial = account.name.trim().firstOrNull()?.toString()
        if (initial != null) {
            Text(initial, color = MaterialTheme.colorScheme.onPrimaryContainer)
        } else {
            Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        if (!account.avatar.isNullOrBlank()) {
            AsyncImage(account.avatar, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun PlatformQrLogin(
    mode: AppMode,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val context = LocalContext.current
    val complete by rememberUpdatedState(onSuccess)
    var retry by remember { mutableIntStateOf(0) }
    var code by remember { mutableStateOf<PlatformAuthCode?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var message by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(true) }
    var externalFailed by remember { mutableStateOf(false) }
    LaunchedEffect(mode, retry) {
        waiting = true
        message = ""
        code = null
        bitmap = null
        externalFailed = false
        try {
            val core = PlatformCore.get(context)
            val auth = core.startLogin(mode.sourceId)
            val end = SystemClock.elapsedRealtime() + auth.expiresInSec.takeIf { it > 0 }.let { it ?: 120 } * 1000L
            code = auth
            bitmap = withContext(Dispatchers.Default) { loginQrBitmap(auth.qrUrl) }
            message = auth.hint.ifBlank { "用${mode.label} App 扫码，在另一台设备上确认登录。" }
            while (SystemClock.elapsedRealtime() < end) {
                delay(if (mode == AppMode.YOUTUBE) 5000 else 2000)
                val result = core.pollLogin(mode.sourceId, auth.sessionId)
                if (result.status == "confirmed") {
                    complete()
                    return@LaunchedEffect
                }
                if (result.status == "expired" || result.status == "failed") {
                    message = result.message.ifBlank { "授权已结束，请重新获取二维码。" }
                    return@LaunchedEffect
                }
                if (result.status == "scanned") message = result.message.ifBlank { "已扫码，请确认登录。" }
            }
            message = "二维码已过期，请重新获取。"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val detail = failure.message.orEmpty()
            message = if (mode == AppMode.YOUTUBE && detail.contains("海外代理")) {
                "暂时连不上 YouTube。可在「设置 → 网络」配置海外网络代理，再重新获取授权码。"
            } else detail.ifBlank { "登录服务暂时不可用" }
        } finally {
            waiting = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登录${mode.label}") },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val current = code
                val image = bitmap
                if (waiting && current == null) CircularProgressIndicator()
                if (waiting && image != null) {
                    Image(image.asImageBitmap(), "登录二维码",
                        Modifier.size(182.dp).background(Color.White).padding(8.dp))
                }
                if (waiting && current != null && current.userCode.isNotBlank()) {
                    Text(current.userCode, style = MaterialTheme.typography.headlineSmall)
                    val verification = Uri.parse(current.verificationUrl)
                    if (verification.scheme == "https") {
                        TextButton(onClick = { externalFailed = !openAccountLink(context, verification) }) {
                            Text("在浏览器中授权")
                        }
                    }
                }
                if (message.isNotBlank()) Text(message)
                if (externalFailed) Text("设备上没有能打开授权页面的应用")
            }
        },
        confirmButton = {
            if (!waiting) TextButton(onClick = { retry++ }) { Text("重新获取") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

private fun loginQrBitmap(value: String): Bitmap? {
    if (value.isBlank()) return null
    if (value.startsWith("data:image/") && value.substringBefore(',').endsWith(";base64")) {
        val bytes = Base64.decode(value.substringAfter(','), Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 320, 320)
    val pixels = IntArray(matrix.width * matrix.height) { index ->
        if (matrix[index % matrix.width, index / matrix.width]) android.graphics.Color.BLACK
        else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun SourceAccountHome(
    mode: AppMode,
    account: SourceAccount,
    onOpen: (PlatformCard) -> Unit,
    onBack: () -> Unit,
    onLogout: (suspend () -> Unit)?,
    onSwitchAccount: (() -> Unit)?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val channel = when (mode) {
        AppMode.HONGGUO -> "track"
        AppMode.RENREN -> "mine"
        AppMode.TIKTOK -> "following"
        AppMode.YOUTUBE -> "library"
        else -> null
    }
    var client by remember { mutableStateOf<PlatformCore?>(null) }
    var feed by remember { mutableStateOf<PlatformFeed?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var managementError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(mode, channel, retry) {
        if (channel == null) return@LaunchedEffect
        error = null
        try {
            val core = PlatformCore.get(context)
            feed = core.feed(mode.sourceId, channel)
            client = core
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "个人内容加载失败"
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text("${mode.label}个人主页", style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AccountAvatar(account, Modifier.size(54.dp))
            Text(account.name.ifBlank { "${mode.label}账号" }, style = MaterialTheme.typography.titleLarge)
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            account.profile?.let { profile ->
                TextButton(onClick = {
                    if (!openAccountLink(context, profile)) managementError = "无法打开官方主页"
                }) { Text("打开官方主页") }
            }
            if (onSwitchAccount != null) TextButton(onClick = onSwitchAccount) { Text("切换账号") }
            if (onLogout != null) TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        onLogout()
                        onBack()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        managementError = failure.message ?: "退出失败"
                    } finally {
                        busy = false
                    }
                }
            }) { Text("退出登录") }
        }
        managementError?.let { Text(it, Modifier.padding(12.dp)) }
        val page = feed
        val core = client
        when {
            error != null -> {
                Text(error.orEmpty(), Modifier.padding(12.dp))
                TextButton(onClick = { retry++ }) { Text("重试") }
            }
            page != null && core != null -> LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(page.items.distinctBy { it.id }) { PlatformMediaCard(core, it, onOpen) }
                page.shelves.filter { it.items.isNotEmpty() }.forEach { shelf ->
                    item(span = { GridItemSpan(maxLineSpan) }) { Text(shelf.title) }
                    items(shelf.items.distinctBy { it.id }) { PlatformMediaCard(core, it, onOpen) }
                }
                if (page.items.isEmpty() && page.shelves.all { it.items.isEmpty() }) {
                    item(span = { GridItemSpan(maxLineSpan) }) { Text("暂无个人内容") }
                }
            }
            channel != null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

private fun openAccountLink(context: Context, uri: Uri): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    true
} catch (_: ActivityNotFoundException) {
    false
}
