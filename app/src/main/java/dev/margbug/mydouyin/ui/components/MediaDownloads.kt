package dev.margbug.mydouyin.ui.components

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.URLUtil
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

internal data class MediaDownload(
    val url: String,
    val name: String,
    val source: String,
    val video: Boolean = false
)

@Composable
internal fun rememberMediaDownloads(): (List<MediaDownload>) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<List<MediaDownload>>(emptyList()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val files = pending
        pending = emptyList()
        if (granted && files.isNotEmpty()) enqueueDownloads(context, files)
        else if (!granted) Toast.makeText(context, "需要存储权限才能下载", Toast.LENGTH_SHORT).show()
    }
    return { files ->
        if (files.isNotEmpty() && pending.isEmpty()) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pending = files.toList()
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else enqueueDownloads(context, files)
        }
    }
}

private fun enqueueDownloads(context: Context, files: List<MediaDownload>) {
    val manager = context.getSystemService(DownloadManager::class.java)
    val time = System.currentTimeMillis()
    val accepted = files.distinctBy(MediaDownload::url).withIndex().count { (index, file) ->
        val uri = Uri.parse(file.url)
        if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) return@count false
        val extension = if (file.video) "mp4" else {
            URLUtil.guessFileName(file.url, null, null).substringAfterLast('.', "").lowercase()
                .takeIf { it in setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "heic") } ?: "jpg"
        }
        val referer = when (file.source) {
            "dy" -> "https://www.douyin.com/"
            "bili" -> "https://www.bilibili.com/"
            else -> null
        }
        val base = file.name.replace(Regex("[^\\p{L}\\p{N}._-]"), "_").take(64).ifBlank { "MyDouyin" }
        runCatching {
            val request = DownloadManager.Request(uri)
                .setTitle(file.name)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "${base}_${time}_${index}.$extension")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (referer != null) request.addRequestHeader("Referer", referer)
            manager.enqueue(request)
        }.isSuccess
    }
    val message = when {
        accepted == 0 -> "暂时无法下载"
        accepted == 1 -> "已加入下载，请在「下载」查看进度"
        else -> "已加入 $accepted 个下载任务"
    }
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
