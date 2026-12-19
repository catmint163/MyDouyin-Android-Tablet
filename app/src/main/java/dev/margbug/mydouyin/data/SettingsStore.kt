package dev.margbug.mydouyin.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

const val DEFAULT_INTERFACE_SCALE = 85
val INTERFACE_SCALE_RANGE = 75..115

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultSpeed: Float = 1.0f,
    val douyinPlaybackSpeed: Float = 1.0f,
    val danmakuEnabled: Boolean = true,
    val danmakuOpacity: Float = 0.90f,
    val danmakuSpeed: Float = 1.0f,
    val danmakuFontScale: Float = 1.0f,
    val danmakuAreaRatio: Float = 0.65f,
    val biliPreferredQn: Int = 80,
    val backgroundPlayEnabled: Boolean = true,
    val liquidGlassEnabled: Boolean = true,
    val interfaceScale: Int = DEFAULT_INTERFACE_SCALE,
    val autoHidePlaybackControls: Boolean = true,
    val autoHideSourceSwitcher: Boolean = false,
    val autoHideHeaderActions: Boolean = false,
    val autoHideStatusBar: Boolean = false,
    val showHeaderSearch: Boolean = true,
    val hiddenSourceIds: Set<String> = emptySet(),
    val stretchVideoToFill: Boolean = false,
    val douyinHighestQuality: Boolean = false,
    val douyinPreferredResolution: Int = 0,
    val douyinFilterRecommendedLive: Boolean = false,
    val collectedCompactTabs: Set<String> = emptySet()
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("mydouyin_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    @Suppress("DEPRECATION")
    internal fun shouldShowFirstLaunchNotice(context: Context): Boolean {
        if (prefs.getBoolean("first_launch_notice_handled", false)) return false
        val install = context.packageManager.getPackageInfo(context.packageName, 0)
        if (install.lastUpdateTime != install.firstInstallTime) {
            markFirstLaunchNoticeHandled()
            return false
        }
        return true
    }

    internal fun markFirstLaunchNoticeHandled() {
        prefs.edit().putBoolean("first_launch_notice_handled", true).apply()
    }

    private fun load(): AppSettings {
        val themeOrd = prefs.getInt("theme_mode", ThemeMode.DARK.ordinal)
        val theme = ThemeMode.entries.getOrElse(themeOrd) { ThemeMode.DARK }
        return AppSettings(
            themeMode = theme,
            defaultSpeed = prefs.getFloat("default_speed", 1.0f),
            douyinPlaybackSpeed = prefs.getFloat("douyin_playback_speed", 1.0f),
            danmakuEnabled = prefs.getBoolean("danmaku_enabled", true),
            danmakuOpacity = prefs.getFloat("danmaku_opacity", 0.90f),
            danmakuSpeed = prefs.getFloat("danmaku_speed", 1.0f),
            danmakuFontScale = prefs.getFloat("danmaku_font_scale", 1.0f),
            danmakuAreaRatio = prefs.getFloat("danmaku_area_ratio", 0.65f),
            biliPreferredQn = prefs.getInt("bili_qn", 80),
            backgroundPlayEnabled = prefs.getBoolean("background_play_enabled", true),
            liquidGlassEnabled = prefs.getBoolean("liquid_glass_enabled", true),
            interfaceScale = prefs.getInt("interface_scale", DEFAULT_INTERFACE_SCALE).coerceIn(INTERFACE_SCALE_RANGE),
            autoHidePlaybackControls = prefs.getBoolean("auto_hide_playback_controls", true),
            autoHideSourceSwitcher = prefs.getBoolean("auto_hide_source_switcher", false),
            autoHideHeaderActions = prefs.getBoolean("auto_hide_header_actions", false),
            autoHideStatusBar = prefs.getBoolean("auto_hide_status_bar", false),
            showHeaderSearch = prefs.getBoolean("show_header_search", true),
            hiddenSourceIds = prefs.getStringSet("hidden_source_ids", null).orEmpty().toSet(),
            stretchVideoToFill = prefs.getBoolean("stretch_video_to_fill", false),
            douyinHighestQuality = prefs.getBoolean("douyin_highest_quality", false),
            douyinPreferredResolution = prefs.getInt("douyin_preferred_resolution", 0),
            douyinFilterRecommendedLive = prefs.getBoolean("douyin_filter_recommended_live", false),
            collectedCompactTabs = prefs.getStringSet("collected_compact_tabs", null).orEmpty().toSet()
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putInt("theme_mode", next.themeMode.ordinal)
            .putFloat("default_speed", next.defaultSpeed)
            .putFloat("douyin_playback_speed", next.douyinPlaybackSpeed)
            .putBoolean("danmaku_enabled", next.danmakuEnabled)
            .putFloat("danmaku_opacity", next.danmakuOpacity)
            .putFloat("danmaku_speed", next.danmakuSpeed)
            .putFloat("danmaku_font_scale", next.danmakuFontScale)
            .putFloat("danmaku_area_ratio", next.danmakuAreaRatio)
            .putInt("bili_qn", next.biliPreferredQn)
            .putBoolean("background_play_enabled", next.backgroundPlayEnabled)
            .putBoolean("liquid_glass_enabled", next.liquidGlassEnabled)
            .putInt("interface_scale", next.interfaceScale)
            .putBoolean("auto_hide_playback_controls", next.autoHidePlaybackControls)
            .putBoolean("auto_hide_source_switcher", next.autoHideSourceSwitcher)
            .putBoolean("auto_hide_header_actions", next.autoHideHeaderActions)
            .putBoolean("auto_hide_status_bar", next.autoHideStatusBar)
            .putBoolean("show_header_search", next.showHeaderSearch)
            .putStringSet("hidden_source_ids", next.hiddenSourceIds)
            .putBoolean("stretch_video_to_fill", next.stretchVideoToFill)
            .putBoolean("douyin_highest_quality", next.douyinHighestQuality)
            .putInt("douyin_preferred_resolution", next.douyinPreferredResolution)
            .putBoolean("douyin_filter_recommended_live", next.douyinFilterRecommendedLive)
            .putStringSet("collected_compact_tabs", next.collectedCompactTabs)
            .apply()
    }
}
