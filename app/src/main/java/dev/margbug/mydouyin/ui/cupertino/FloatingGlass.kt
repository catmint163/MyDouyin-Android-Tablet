package dev.margbug.mydouyin.ui.cupertino

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

@Composable
internal fun FloatingGlass(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    onMedia: Boolean = LocalOnDarkMedia.current,
    panel: Boolean = false,
    selected: Boolean = false,
    clear: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val dark = onMedia || LocalCupertinoColors.current.isDark
    val glassEnabled = LocalLiquidGlassEnabled.current
    val haze = LocalHazeState.current
    val base = when {
        onMedia -> Color(0xFF111419)
        dark -> Color(0xFF1B202A)
        else -> Color(0xFFF8FAFF)
    }
    val tint = base.copy(alpha = when {
        panel && dark -> 0.55f
        panel -> 0.71f
        selected && dark -> 0.32f
        clear && dark -> 0.10f
        clear -> 0.24f
        dark -> 0.23f
        else -> 0.36f
    })
    val backdrop = if (glassEnabled && haze != null) {
        Modifier.hazeEffect(
            state = haze,
            style = HazeStyle(
                backgroundColor = base,
                tint = HazeTint(tint),
                blurRadius = when {
                    panel -> 23.dp
                    clear -> 9.dp
                    else -> 13.dp
                },
                noiseFactor = 0f,
                fallbackTint = HazeTint(base.copy(alpha = when {
                    panel -> 0.72f
                    clear -> 0.30f
                    else -> 0.48f
                }))
            )
        )
    } else {
        Modifier.background(base.copy(alpha = if (panel) 0.95f else 0.78f))
    }
    val edge = if (dark) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = if (selected) 0.57f else 0.39f),
            0.43f to Color.White.copy(alpha = 0.10f),
            0.74f to Color.White.copy(alpha = 0.18f),
            1f to if (selected && glassEnabled) Color(0x826D9EC5) else Color.White.copy(alpha = 0.29f)
        )
    } else {
        Brush.verticalGradient(listOf(Color.White, Color(0x40647490)))
    }
    Box(
        modifier.clip(shape).then(backdrop)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.075f), Color.Transparent)))
            .border(if (selected) 0.85.dp else 0.55.dp, edge, shape),
        content = content
    )
}

@Composable
internal fun GlassIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalCupertinoColors.current.label,
    onMedia: Boolean = LocalOnDarkMedia.current,
    selected: Boolean = false
) {
    FloatingGlass(
        modifier = modifier.size(44.dp),
        onMedia = onMedia,
        selected = selected
    ) {
        Box(
            Modifier.matchParentSize().clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, Modifier.size(19.dp), tint = tint)
        }
    }
}
