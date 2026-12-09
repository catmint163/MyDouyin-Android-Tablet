package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.data.PlatformCore
import dev.margbug.mydouyin.data.TikTokRegion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun TikTokRegionSetting(modifier: Modifier = Modifier, onSaved: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current by PlatformCore.tikTokRegion.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(retry) {
        error = null
        try {
            PlatformCore.get(context).tikTokRegion()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "无法读取 TikTok 区域"
        }
    }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TikTok 区域", style = MaterialTheme.typography.titleSmall)
                Text("设置请求语言与地区提示", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                TextButton(enabled = current != null && !saving, onClick = { expanded = true }) {
                    Text(if (saving) "正在保存" else current?.let { "${it.name} · ${it.displayName}" } ?: "读取中")
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    TikTokRegion.entries.forEach { region ->
                        DropdownMenuItem(
                            text = { Text("${region.name} · ${region.displayName}") },
                            onClick = {
                                expanded = false
                                if (current != region && !saving) {
                                    saving = true
                                    scope.launch {
                                        error = null
                                        try {
                                            PlatformCore.get(context).setTikTokRegion(region)
                                            onSaved()
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            error = failure.message ?: "无法保存 TikTok 区域"
                                        } finally {
                                            saving = false
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
        error?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (current == null) TextButton(onClick = { retry++ }) { Text("重新读取") }
        }
    }
}
