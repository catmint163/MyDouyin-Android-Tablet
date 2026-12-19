package dev.margbug.mydouyin.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.margbug.mydouyin.BuildConfig
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.DEFAULT_INTERFACE_SCALE
import dev.margbug.mydouyin.data.INTERFACE_SCALE_RANGE
import dev.margbug.mydouyin.data.PROJECT_URL
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.ThemeMode
import dev.margbug.mydouyin.data.UpdateStatus
import dev.margbug.mydouyin.ui.cupertino.CupertinoGroupedSection
import dev.margbug.mydouyin.ui.cupertino.CupertinoListRow
import dev.margbug.mydouyin.ui.cupertino.CupertinoSwitch
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import java.util.Locale

internal const val DEVELOPER_COOLAPK_URL = "https://www.coolapk.com/u/19926680?from=qr"

@Composable
internal fun SettingsScreen(
    settingsStore: SettingsStore,
    settings: AppSettings,
    updateStatus: UpdateStatus?,
    onCheckForUpdates: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val tabletLayout = LocalTabletLayout.current
    val context = LocalContext.current
    val coreState by CoreManager.state.collectAsState()

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var verifyTikTok by remember { mutableStateOf(false) }
    var configuringProxy by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .wrapContentWidth()
            .widthIn(max = 800.dp)
            .fillMaxWidth()
    ) {
        Text("设置", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.label)

        CupertinoGroupedSection(header = "频道与账号", glass = true) {
            TikTokRegionSetting(Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            TextButton(onClick = { verifyTikTok = true }, modifier = Modifier.padding(horizontal = 6.dp)) {
                Text("TikTok 网页验证")
            }
        }
        CupertinoGroupedSection(header = "网络", glass = true) {
            CupertinoListRow(
                title = "海外网络代理",
                subtitle = "YouTube、TikTok 共用",
                showDivider = false,
                trailing = { TextButton(onClick = { configuringProxy = true }) { Text("配置") } }
            )
        }

        CupertinoGroupedSection(header = "外观", glass = true) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("界面缩放", color = c.label, style = MaterialTheme.typography.bodyMedium)
                    Text("${settings.interfaceScale}%", color = c.secondaryLabel, style = MaterialTheme.typography.labelLarge)
                }
                IconButton(
                    enabled = settings.interfaceScale > INTERFACE_SCALE_RANGE.first,
                    onClick = { settingsStore.update { it.copy(interfaceScale = (it.interfaceScale - 5).coerceIn(INTERFACE_SCALE_RANGE)) } }
                ) { Icon(Icons.Default.Remove, "缩小界面") }
                IconButton(
                    enabled = settings.interfaceScale < INTERFACE_SCALE_RANGE.last,
                    onClick = { settingsStore.update { it.copy(interfaceScale = (it.interfaceScale + 5).coerceIn(INTERFACE_SCALE_RANGE)) } }
                ) { Icon(Icons.Default.Add, "放大界面") }
                TextButton(
                    onClick = { settingsStore.update { it.copy(interfaceScale = DEFAULT_INTERFACE_SCALE) } },
                    enabled = settings.interfaceScale != DEFAULT_INTERFACE_SCALE
                ) { Text("恢复默认") }
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("主题", style = MaterialTheme.typography.bodyMedium, color = c.label, fontWeight = FontWeight.Medium)
                LiquidGlassSegmentedControl(
                    items = ThemeMode.entries,
                    selectedIndex = settings.themeMode.ordinal,
                    labelOf = { it.label },
                    onSelect = { idx ->
                        settingsStore.update { it.copy(themeMode = ThemeMode.entries[idx]) }
                    },
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
            CupertinoListRow(
                title = "液态玻璃",
                subtitle = "对浮动控件和评论背景应用实时模糊",
                icon = Icons.Default.BlurOn,
                iconBgColor = c.systemIndigo,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.liquidGlassEnabled,
                        onCheckedChange = { v -> settingsStore.update { it.copy(liquidGlassEnabled = v) } }
                    )
                }
            )
            CupertinoListRow(
                title = "自动隐藏播放控件",
                subtitle = "开启后单击显示控件、双击暂停。关闭后单击暂停或继续播放。",
                trailing = {
                    CupertinoSwitch(
                        checked = settings.autoHidePlaybackControls,
                        onCheckedChange = { enabled ->
                            settingsStore.update { it.copy(autoHidePlaybackControls = enabled) }
                        }
                    )
                }
            )
            CupertinoListRow(
                title = "自动隐藏片源切换入口",
                subtitle = "抖音推荐播放控件收起时生效",
                trailing = {
                    CupertinoSwitch(
                        checked = settings.autoHideSourceSwitcher,
                        onCheckedChange = { enabled -> settingsStore.update { it.copy(autoHideSourceSwitcher = enabled) } }
                    )
                }
            )
            CupertinoListRow(
                title = "自动隐藏顶部操作按钮",
                subtitle = "抖音推荐播放控件收起时隐藏消息、通知和账号",
                trailing = {
                    CupertinoSwitch(
                        checked = settings.autoHideHeaderActions,
                        onCheckedChange = { enabled -> settingsStore.update { it.copy(autoHideHeaderActions = enabled) } }
                    )
                }
            )
            CupertinoListRow(
                title = "自动隐藏系统状态栏",
                subtitle = "抖音推荐播放控件收起时隐藏时间、电量等系统信息",
                trailing = {
                    CupertinoSwitch(
                        checked = settings.autoHideStatusBar,
                        onCheckedChange = { enabled -> settingsStore.update { it.copy(autoHideStatusBar = enabled) } }
                    )
                }
            )
            CupertinoListRow(
                title = "显示顶部搜索栏",
                subtitle = "关闭后仍可从「引力场」搜索",
                trailing = {
                    CupertinoSwitch(
                        checked = settings.showHeaderSearch,
                        modifier = Modifier.semantics { contentDescription = "显示顶部搜索栏" },
                        onCheckedChange = { enabled -> settingsStore.update { it.copy(showHeaderSearch = enabled) } }
                    )
                }
            )
            CupertinoListRow(
                title = "等比例铺满播放区域",
                subtitle = "适用于所有片源的原生播放器。保持比例，居中裁切超出播放区域的画面。",
                showDivider = false,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.stretchVideoToFill,
                        onCheckedChange = { enabled ->
                            settingsStore.update { it.copy(stretchVideoToFill = enabled) }
                        }
                    )
                }
            )
        }

        CupertinoGroupedSection(
            header = "片源管理", glass = true,
            footer = "切换菜单只显示已开启的片源，至少保留一个。"
        ) {
            val enabledSources = settings.enabledSources
            AppMode.entries.forEach { source ->
                val checked = source in enabledSources
                CupertinoListRow(
                    title = source.label,
                    showDivider = source != AppMode.entries.last(),
                    trailing = {
                        CupertinoSwitch(
                            checked = checked,
                            enabled = !checked || enabledSources.size > 1,
                            modifier = Modifier.semantics { contentDescription = "片源 ${source.label}" },
                            onCheckedChange = { enabled ->
                                settingsStore.update {
                                    val hidden = if (enabled) it.hiddenSourceIds - source.sourceId
                                        else it.hiddenSourceIds + source.sourceId
                                    it.copy(hiddenSourceIds = hidden)
                                }
                            }
                        )
                    }
                )
            }
        }

        CupertinoGroupedSection(header = "抖音 · 推荐内容", glass = true) {
            CupertinoListRow(
                title = "过滤直播",
                subtitle = "仅在抖音推荐中隐藏直播，不影响直播频道",
                showDivider = false,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.douyinFilterRecommendedLive,
                        onCheckedChange = { enabled ->
                            settingsStore.update { it.copy(douyinFilterRecommendedLive = enabled) }
                        }
                    )
                }
            )
        }

        CupertinoGroupedSection(
            header = "抖音画质",
            glass = true,
            footer = "手动选择的档位会作为后续视频的画质上限。没有该档位时，会选用可用的较低档位。"
        ) {
            CupertinoListRow(
                title = "自动选择最高画质",
                subtitle = "按每条视频提供的档位选择",
                showDivider = false,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.douyinHighestQuality,
                        onCheckedChange = { enabled ->
                            settingsStore.update { it.copy(douyinHighestQuality = enabled) }
                        }
                    )
                }
            )
        }

        CupertinoGroupedSection(
            header = "后台播放与 OPPO 流体云",
            glass = true,
            footer = "通过系统 Media3 MediaSession 媒体会话接入 ColorOS 流体云胶囊与锁屏媒体卡片，切出桌面或锁屏时可继续播放音频并切换上下集。"
        ) {
            CupertinoListRow(
                title = "后台继续播放与流体云控制",
                subtitle = if (settings.backgroundPlayEnabled) "已开启 · 退到后台保持播放并显示流体云胶囊" else "未开启 · 退到后台时自动暂停",
                icon = Icons.Default.GraphicEq,
                iconBgColor = c.accent,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.backgroundPlayEnabled,
                        onCheckedChange = { v -> settingsStore.update { it.copy(backgroundPlayEnabled = v) } }
                    )
                }
            )
            CupertinoListRow(
                title = "系统通知与流体云授权",
                subtitle = if (hasNotifPermission) "已授权 · 播放时自动激活系统媒体卡片" else "未授权通知权限，点击立即开启以展示流体云",
                value = if (hasNotifPermission) "管理" else "开启",
                icon = Icons.Default.NotificationsActive,
                iconBgColor = if (hasNotifPermission) c.systemGreen else c.systemOrange,
                showChevron = true,
                showDivider = false,
                onClick = {
                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    }
                }
            )
        }

        CupertinoGroupedSection(
            header = "弹幕", glass = true,
            footer = "透明度、字号、速度和显示区域适用于抖音、红果短剧、哔哩哔哩的点播弹幕。抖音推荐流的直播使用独立样式。TikTok、YouTube、人人视频和 TVBox 暂无画面弹幕。"
        ) {
            CupertinoListRow(
                title = "默认开启弹幕",
                subtitle = "抖音、红果短剧、哔哩哔哩点播，以及抖音推荐流直播",
                icon = Icons.Default.Subtitles,
                iconBgColor = c.systemIndigo,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.danmakuEnabled,
                        onCheckedChange = { v -> settingsStore.update { it.copy(danmakuEnabled = v) } }
                    )
                }
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                SettingsSlider(
                    label = "弹幕透明度",
                    displayValue = "${(settings.danmakuOpacity * 100).toInt()}%",
                    value = settings.danmakuOpacity,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuOpacity = v) } },
                    valueRange = 0.25f..1.0f
                )
                SettingsSlider(
                    label = "弹幕字号比例",
                    displayValue = String.format(Locale.getDefault(), "%.1f×", settings.danmakuFontScale),
                    value = settings.danmakuFontScale,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuFontScale = v) } },
                    valueRange = 0.75f..1.35f
                )
                SettingsSlider(
                    label = "弹幕滚动速度",
                    displayValue = String.format(Locale.getDefault(), "%.1f×", settings.danmakuSpeed),
                    value = settings.danmakuSpeed,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuSpeed = v) } },
                    valueRange = 0.65f..1.6f
                )
                SettingsSlider(
                    label = "弹幕显示区域",
                    displayValue = "${(settings.danmakuAreaRatio * 100).toInt()}%",
                    value = settings.danmakuAreaRatio,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuAreaRatio = v) } },
                    valueRange = 0.30f..1.0f
                )
            }
        }

        CupertinoGroupedSection(header = "内核诊断", glass = true) {
            val statusStr = when (val s = coreState) {
                is CoreState.Ready -> "127.0.0.1:${s.port} · ${s.engine}"
                is CoreState.Error -> "异常：${s.message}"
                is CoreState.Initializing -> "正在启动..."
            }
            val hgStr = when (val s = coreState) {
                is CoreState.Ready -> if (s.hgReady) "已连接（CENC AES-128-CTR 流式解密就绪）" else "未连接"
                else -> "等待中"
            }
            val versionLabel = remember {
                runCatching {
                    val info = context.packageManager.getPackageInfo(context.packageName, 0)
                    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                    "v${info.versionName.orEmpty()} (build $code)"
                }.getOrDefault("未知版本")
            }
            CupertinoListRow(
                title = "核心引擎",
                subtitle = statusStr,
                icon = Icons.Default.Memory,
                iconBgColor = c.systemGreen
            )
            CupertinoListRow(
                title = "红果协议桥接",
                subtitle = hgStr,
                icon = Icons.Default.Security,
                iconBgColor = c.systemPurple
            )
            CupertinoListRow(
                title = "应用版本",
                subtitle = versionLabel,
                icon = Icons.Default.Info,
                iconBgColor = c.systemBlue,
                showDivider = false
            )
        }

        CupertinoGroupedSection(header = "应用更新", glass = true) {
            val status = when (updateStatus) {
                UpdateStatus.Checking -> "正在检查 GitHub Releases…"
                UpdateStatus.Current -> "已是最新版本"
                is UpdateStatus.Available -> "发现新版本 ${updateStatus.tag}"
                is UpdateStatus.Unavailable -> updateStatus.message
                null -> "启动时自动检查 GitHub Releases"
            }
            CupertinoListRow(
                title = "检查更新",
                subtitle = "当前 ${BuildConfig.VERSION_NAME} · $status",
                icon = Icons.Default.SystemUpdate,
                iconBgColor = c.systemBlue,
                showChevron = true,
                onClick = onCheckForUpdates.takeUnless { updateStatus == UpdateStatus.Checking }
            )
            SettingsLinkRow(
                title = "GitHub 发布页",
                icon = Icons.Default.NewReleases,
                url = "$PROJECT_URL/releases",
                showDivider = false
            )
        }

        CupertinoGroupedSection(header = "关于 MyDouyin", glass = true) {
            SettingsLinkRow(
                title = "MyDouyin Android 平板版",
                subtitle = "面向 Android 平板的多源视频客户端，支持横竖屏布局、弹幕和原生播放。",
                icon = Icons.Default.Code,
                url = PROJECT_URL
            )
            SettingsLinkRow(
                title = "065021 / MyDouyin-Android",
                subtitle = "Android 客户端与协议实现基础",
                icon = Icons.Default.PhoneAndroid,
                url = "https://github.com/065021/MyDouyin-Android"
            )
            SettingsLinkRow(
                title = "margbug01 / MyDouyin",
                subtitle = "桌面布局、平台图标与多源核心参考",
                icon = Icons.Default.DesktopWindows,
                url = "https://github.com/margbug01/MyDouyin"
            )
            SettingsLinkRow(
                title = "开发者酷安主页",
                icon = Icons.Default.PersonOutline,
                url = DEVELOPER_COOLAPK_URL,
                showDivider = false
            )
        }

        Spacer(Modifier.navigationBarsPadding().height(if (tabletLayout) 20.dp else 104.dp))
    }
    if (verifyTikTok) TikTokVerificationDialog(onDismiss = { verifyTikTok = false },
        onRetry = { verifyTikTok = false })
    if (configuringProxy) PlatformConfiguration(AppMode.YOUTUBE,
        onDismiss = { configuringProxy = false }, onSaved = {})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSlider(
    label: String,
    displayValue: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val c = LocalCupertinoColors.current
    val sliderColors = SliderDefaults.colors(
        activeTrackColor = c.systemBlue,
        inactiveTrackColor = c.separator
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.label)
        Text(displayValue, style = MaterialTheme.typography.labelLarge, color = c.secondaryLabel)
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.semantics { contentDescription = label },
        valueRange = valueRange,
        colors = sliderColors,
        thumb = { Box(Modifier.size(16.dp).background(c.systemBlue, CircleShape)) },
        track = {
            SliderDefaults.Track(
                sliderState = it, modifier = Modifier.height(4.dp), colors = sliderColors,
                thumbTrackGapSize = 0.dp, drawStopIndicator = null
            )
        }
    )
}

@Composable
private fun SettingsLinkRow(
    title: String,
    icon: ImageVector,
    url: String,
    subtitle: String? = null,
    showDivider: Boolean = true
) {
    val c = LocalCupertinoColors.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    CupertinoListRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconBgColor = c.systemIndigo,
        showDivider = showDivider,
        onClick = {
            runCatching { uriHandler.openUri(url) }.onFailure {
                Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
            }
        },
        trailing = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp), tint = c.secondaryLabel) }
    )
}
