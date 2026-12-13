package dev.margbug.mydouyin.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.margbug.mydouyin.data.ThemeMode

enum class AppMode(val label: String, val brand: String, val sourceId: String, val accent: Color) {
    DOUYIN("抖音", "MyDouyin", "douyin", Color(0xFFFF2D55)),
    HONGGUO("红果短剧", "MyHongguo", "hongguo", Color(0xFFFF5E3A)),
    TIKTOK("TikTok", "MyTikTok", "tiktok", Color(0xFF25F4EE)),
    BILI("B站", "MyBili", "bili", Color(0xFFFF6B9A)),
    YOUTUBE("YouTube", "MyYouTube", "youtube", Color(0xFFFF4545)),
    RENREN("人人视频", "MyRenren", "renren", Color(0xFFB58CFF)),
    DONGPIAN("懂片帝", "MyDongpian", "dongpian", Color(0xFF6366F1)),
    TVBOX("TVBox 影视", "MyTV", "tvbox", Color(0xFF0EA5E9))
}

@Immutable
data class CupertinoColors(
    val isDark: Boolean,
    val background: Color,
    val secondaryBackground: Color,
    val groupedBackground: Color,
    val cardBackground: Color,
    val glassFill: Color,
    val glassBorder: Color,
    val separator: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val accent: Color,
    val systemBlue: Color = Color(0xFF0A84FF),
    val systemGreen: Color = Color(0xFF34C759),
    val systemOrange: Color = Color(0xFFFF9F0A),
    val systemRed: Color = Color(0xFFFF453A),
    val systemIndigo: Color = Color(0xFF5E5CE6),
    val systemPurple: Color = Color(0xFFBF5AF2)
)

private val DarkCupertino = CupertinoColors(
    isDark = true,
    background = Color(0xFF000000),
    secondaryBackground = Color(0xFF1C1C1E),
    groupedBackground = Color(0xFF000000),
    cardBackground = Color(0xFF1C1C1E),
    glassFill = Color(0xCC1C1C1E),
    glassBorder = Color(0x28FFFFFF),
    separator = Color(0x33545458),
    label = Color(0xFFFFFFFF),
    secondaryLabel = Color(0xFFB0B6C4),
    tertiaryLabel = Color(0x4DEBEBF5),
    accent = Color(0xFFFF2D55)
)

private val LightCupertino = CupertinoColors(
    isDark = false,
    background = Color(0xFFF0F3F8),
    secondaryBackground = Color(0xFFFFFFFF),
    groupedBackground = Color(0xFFF0F3F8),
    cardBackground = Color(0xFFFFFFFF),
    glassFill = Color(0xD9FFFFFF),
    glassBorder = Color(0x28546787),
    separator = Color(0x30546787),
    label = Color(0xFF172033),
    secondaryLabel = Color(0xFF536076),
    tertiaryLabel = Color(0xFF66758C),
    accent = Color(0xFFFF2D55)
)

val LocalCupertinoColors = staticCompositionLocalOf { DarkCupertino }

internal fun CupertinoColors.forPlaybackOverlay(): CupertinoColors = DarkCupertino.copy(
    accent = accent,
    secondaryLabel = Color(0xCCEDEDF5),
    tertiaryLabel = Color(0xABEDEDF5),
    systemBlue = Color(0xFF82C4FF)
)

private val CupertinoTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleSmall = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun MyDouyinTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    appMode: AppMode = AppMode.DOUYIN,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val accent = appMode.accent
    val cupertino = (if (dark) DarkCupertino else LightCupertino).copy(accent = accent)
    val material = if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = cupertino.background,
            surface = cupertino.cardBackground,
            surfaceVariant = Color(0xFF2C2C2E),
            onBackground = cupertino.label,
            onSurface = cupertino.label,
            onSurfaceVariant = cupertino.secondaryLabel,
            outline = cupertino.separator
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = cupertino.background,
            surface = cupertino.cardBackground,
            surfaceVariant = Color(0xFFE5E5EA),
            onBackground = cupertino.label,
            onSurface = cupertino.label,
            onSurfaceVariant = cupertino.secondaryLabel,
            outline = cupertino.separator
        )
    }
    CompositionLocalProvider(LocalCupertinoColors provides cupertino) {
        MaterialTheme(
            colorScheme = material,
            typography = CupertinoTypography,
            content = content
        )
    }
}
