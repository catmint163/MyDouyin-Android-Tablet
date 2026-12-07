package dev.margbug.mydouyin.ui.cupertino

import android.graphics.RuntimeShader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlin.math.abs
import kotlin.math.roundToInt

val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }
val LocalLiquidGlassEnabled = staticCompositionLocalOf { true }
val LocalOnDarkMedia = staticCompositionLocalOf { false }

private const val OPPO_SOFT_LIGHT_AGSL = """
uniform float2 uSize;
uniform float uDarkMode;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uSize, float2(1.0, 1.0));
    float2 centered = uv - float2(0.5, 0.5);

    // OPPO ColorOS soft-box top diffused overhead illumination
    float topBloom = exp(-uv.y * 5.2) * (1.0 - abs(centered.x) * 0.45);

    // Silky feathered center luminescence (gentle warm pearl glow)
    float radialDist = length(float2(centered.x * 0.85, (uv.y - 0.15) * 1.35));
    float centerGlow = exp(-radialDist * radialDist * 3.8) * 0.24;

    // Smooth non-chromatic feathered edge diffusion
    float edgeDist = max(abs(centered.x), abs(centered.y));
    float featherRim = smoothstep(0.26, 0.50, edgeDist) * 0.14;

    // Gentle warm soft-light tone
    half3 warmPearl = uDarkMode > 0.5 ? half3(0.96, 0.96, 0.99) : half3(1.0, 0.995, 0.985);
    float rawAlpha = topBloom * 0.22 + centerGlow + featherRim;
    float intensity = uDarkMode > 0.5 ? rawAlpha * 0.48 : rawAlpha * 0.72;
    return half4(warmPearl * half(intensity), half(clamp(intensity, 0.0, 0.34)));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberSoftLightShaderBrush(isDarkSurface: Boolean): ShaderBrush? {
    val shader = remember {
        runCatching { RuntimeShader(OPPO_SOFT_LIGHT_AGSL) }.getOrNull()
    } ?: return null
    return remember(shader, isDarkSurface) {
        object : ShaderBrush() {
            override fun createShader(size: androidx.compose.ui.geometry.Size): android.graphics.Shader {
                shader.setFloatUniform("uSize", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uDarkMode", if (isDarkSurface) 1f else 0f)
                return shader
            }
        }
    }
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    tintOverride: Color? = null,
    blurRadius: Dp = 32.dp,
    elevation: Dp = 12.dp,
    fallbackTintOverride: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalCupertinoColors.current
    val hazeState = LocalHazeState.current
    val softLightEnabled = LocalLiquidGlassEnabled.current
    val darkSurface = c.isDark || onDarkMedia

    val baseTint = tintOverride ?: if (darkSurface) {
        Color(0x8A1A1B20)
    } else {
        Color(0xB8F8F9FC)
    }

    val fallbackBg = fallbackTintOverride ?: tintOverride?.copy(alpha = 0.90f) ?: if (darkSurface) {
        Color(0xD81B1C22)
    } else {
        Color(0xF0F7F8FB)
    }

    val softRimBrush = remember(darkSurface) {
        if (darkSurface) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = 0.24f),
                    0.50f to Color.White.copy(alpha = 0.09f),
                    1.00f to Color.White.copy(alpha = 0.14f)
                )
            )
        } else {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = 0.92f),
                    0.55f to Color.White.copy(alpha = 0.56f),
                    1.00f to Color.Black.copy(alpha = 0.05f)
                )
            )
        }
    }

    val fallbackInnerDiffuser = remember(darkSurface) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (darkSurface) 0.11f else 0.42f),
                Color.Transparent,
                Color.White.copy(alpha = if (darkSurface) 0.04f else 0.12f)
            )
        )
    }

    val agslBrush = if (softLightEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberSoftLightShaderBrush(darkSurface)
    } else {
        null
    }

    val hazeModifier = if (softLightEnabled && hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = if (darkSurface) Color(0xFF141418) else Color(0xFFF3F4F8),
                tint = HazeTint(color = baseTint),
                blurRadius = blurRadius,
                noiseFactor = 0.045f,
                fallbackTint = HazeTint(color = fallbackBg)
            )
        )
    } else {
        Modifier.background(fallbackBg)
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (darkSurface) 0.36f else 0.11f),
                spotColor = Color.Black.copy(alpha = if (darkSurface) 0.36f else 0.11f)
            )
            .clip(shape)
            .then(hazeModifier)
            .drawBehind {
                if (agslBrush != null) {
                    drawRect(brush = agslBrush)
                } else {
                    drawRect(brush = fallbackInnerDiffuser)
                }
            }
            .border(width = 0.75.dp, brush = softRimBrush, shape = shape),
        content = content
    )
}

@Composable
fun SoftLightSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    tintOverride: Color? = null,
    blurRadius: Dp = 32.dp,
    elevation: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) = LiquidGlassSurface(
    modifier = modifier,
    shape = shape,
    onDarkMedia = onDarkMedia,
    tintOverride = tintOverride,
    blurRadius = blurRadius,
    elevation = elevation,
    content = content
)

@Composable
internal fun Modifier.draggableTabPointer(
    count: Int,
    segWidthPx: Float,
    safeIndex: Int,
    onDragStart: (Float) -> Unit,
    onDragMove: (Float) -> Unit,
    onDragCancel: () -> Unit,
    onCommitIndex: (Int) -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val maxOffsetPx = (count - 1).coerceAtLeast(0) * segWidthPx
    return pointerInput(count, segWidthPx, safeIndex) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (segWidthPx <= 0f || count <= 0) return@awaitEachGesture
            val downX = down.position.x
            val downY = down.position.y
            var moved = false
            var latestOffset = (safeIndex * segWidthPx).coerceIn(0f, maxOffsetPx)
            var lastHapticIdx = safeIndex
            val slop = viewConfiguration.touchSlop
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                        ?: break
                    if (!change.pressed) {
                        val targetIdx = if (moved) {
                            change.consume()
                            (latestOffset / segWidthPx).roundToInt().coerceIn(0, count - 1)
                        } else {
                            (downX / segWidthPx).toInt().coerceIn(0, count - 1)
                        }
                        onDragCancel()
                        if (targetIdx != safeIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onCommitIndex(targetIdx)
                        break
                    }
                    val cx = change.position.x
                    val dx = cx - downX
                    val dy = change.position.y - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop * 1.4f)) {
                        if (abs(dx) >= abs(dy)) {
                            moved = true
                            latestOffset = (cx - segWidthPx / 2f).coerceIn(0f, maxOffsetPx)
                            onDragStart(latestOffset)
                        } else {
                            break
                        }
                    }
                    if (moved) {
                        change.consume()
                        latestOffset = (cx - segWidthPx / 2f).coerceIn(0f, maxOffsetPx)
                        onDragMove(latestOffset)
                        val hoverIdx = (latestOffset / segWidthPx).roundToInt().coerceIn(0, count - 1)
                        if (hoverIdx != lastHapticIdx) {
                            lastHapticIdx = hoverIdx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }
            } finally {
                onDragCancel()
            }
        }
    }
}

@Composable
fun <T> LiquidGlassSegmentedControl(
    items: List<T>,
    selectedIndex: Int,
    labelOf: (T) -> String,
    accentOf: ((T) -> Color)? = null,
    onSelect: (Int) -> Unit,
    onReselect: ((Int) -> Unit)? = null,
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    height: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val density = LocalDensity.current
    if (items.isEmpty()) return

    val darkSurface = c.isDark || onDarkMedia
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    SoftLightSurface(
        shape = CircleShape,
        onDarkMedia = onDarkMedia,
        blurRadius = 32.dp,
        elevation = 10.dp,
        modifier = modifier.height(height)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.5.dp)
        ) {
            val segWidth = maxWidth / items.size
            val segWidthPx = with(density) { segWidth.toPx() }

            var isDragging by remember { mutableStateOf(false) }
            var dragOffsetPx by remember { mutableFloatStateOf(safeIndex * segWidthPx) }

            LaunchedEffect(safeIndex, segWidthPx) {
                if (!isDragging) {
                    dragOffsetPx = safeIndex * segWidthPx
                }
            }

            val animatedOffsetPx by animateFloatAsState(
                targetValue = if (isDragging) dragOffsetPx else safeIndex * segWidthPx,
                animationSpec = if (isDragging) snap() else spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                label = "softSegOffsetPx"
            )
            val lensScale by animateFloatAsState(
                targetValue = if (isDragging) 1.04f else 1.0f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                label = "softSegLensScale"
            )

            val previewIndex = if (isDragging && segWidthPx > 0f) {
                (dragOffsetPx / segWidthPx).roundToInt().coerceIn(0, items.lastIndex)
            } else {
                safeIndex
            }
            val selectedItem = items[previewIndex]
            val thumbColor by animateColorAsState(
                targetValue = accentOf?.invoke(selectedItem)?.copy(alpha = 0.90f)
                    ?: if (darkSurface) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.95f),
                label = "softSegColor"
            )
            val thumbBorderColor = if (accentOf != null) {
                Color.White.copy(alpha = 0.36f)
            } else if (darkSurface) {
                Color.White.copy(alpha = 0.28f)
            } else {
                Color.White
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .draggableTabPointer(
                        count = items.size,
                        segWidthPx = segWidthPx,
                        safeIndex = safeIndex,
                        onDragStart = { off -> isDragging = true; dragOffsetPx = off },
                        onDragMove = { off -> dragOffsetPx = off },
                        onDragCancel = { isDragging = false },
                        onCommitIndex = { targetIdx ->
                            if (targetIdx != safeIndex) onSelect(targetIdx)
                            else onReselect?.invoke(targetIdx)
                        }
                    )
            ) {
                // Draggable & spring-snapping soft-light lens
                Box(
                    modifier = Modifier
                        .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                        .width(segWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = lensScale
                            scaleY = lensScale
                        }
                        .shadow(if (darkSurface && accentOf == null) 0.dp else 4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(thumbColor)
                        .border(0.75.dp, thumbBorderColor, CircleShape)
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    items.forEachIndexed { idx, item ->
                        val isSel = idx == previewIndex
                        val txtColor = when {
                            isSel && accentOf != null -> Color.White
                            isSel && darkSurface -> Color.White
                            isSel -> Color(0xFF141418)
                            darkSurface -> Color.White.copy(alpha = 0.78f)
                            else -> Color(0xFF3E3E45)
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(segWidth)
                                .fillMaxHeight()
                        ) {
                            Text(
                                text = labelOf(item),
                                color = txtColor,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingLiquidGlassBottomBar(
    tabs: List<CupertinoTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onReselect: ((Int) -> Unit)? = null,
    onDarkMedia: Boolean = LocalOnDarkMedia.current,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    if (tabs.isEmpty()) return

    val darkSurface = c.isDark || onDarkMedia
    val safeIndex = selectedIndex.coerceIn(0, tabs.lastIndex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        FloatingGlass(
            onMedia = onDarkMedia,
            modifier = Modifier
                .widthIn(max = 388.dp).fillMaxWidth()
                .height(54.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                val tabWidth = maxWidth / tabs.size
                val tabWidthPx = with(density) { tabWidth.toPx() }

                var isDragging by remember { mutableStateOf(false) }
                var dragOffsetPx by remember { mutableFloatStateOf(safeIndex * tabWidthPx) }

                LaunchedEffect(safeIndex, tabWidthPx) {
                    if (!isDragging) {
                        dragOffsetPx = safeIndex * tabWidthPx
                    }
                }

                val animatedOffsetPx by animateFloatAsState(
                    targetValue = if (isDragging) dragOffsetPx else safeIndex * tabWidthPx,
                    animationSpec = if (isDragging) snap() else spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMediumLow),
                    label = "softTabLensOffsetPx"
                )
                val lensScale by animateFloatAsState(
                    targetValue = if (isDragging) 1.05f else 1.0f,
                    animationSpec = spring(dampingRatio = 0.64f, stiffness = Spring.StiffnessMedium),
                    label = "softTabLensScale"
                )
                val previewIndex = if (isDragging && tabWidthPx > 0f) {
                    (dragOffsetPx / tabWidthPx).roundToInt().coerceIn(0, tabs.lastIndex)
                } else {
                    safeIndex
                }

                val lensFill = if (darkSurface) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.06f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.94f),
                            Color.White.copy(alpha = 0.72f)
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .draggableTabPointer(
                            count = tabs.size,
                            segWidthPx = tabWidthPx,
                            safeIndex = safeIndex,
                            onDragStart = { off -> isDragging = true; dragOffsetPx = off },
                            onDragMove = { off -> dragOffsetPx = off },
                            onDragCancel = { isDragging = false },
                            onCommitIndex = { targetIdx ->
                                if (targetIdx != safeIndex) onSelect(targetIdx)
                                else onReselect?.invoke(targetIdx)
                            }
                        )
                ) {
                    // Draggable soft-light sliding lens
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                            .width(tabWidth)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = lensScale
                                scaleY = lensScale
                            }
                            .clip(CircleShape)
                            .background(lensFill)
                            .border(
                                0.75.dp,
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.12f), Color(0x8878A4D0))),
                                CircleShape
                            )
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            val selected = idx == previewIndex
                            val scale by animateFloatAsState(
                                targetValue = if (selected) 1.08f else 1.0f,
                                animationSpec = spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium),
                                label = "floatingTabScale"
                            )
                            val tint = when {
                                selected -> c.accent
                                darkSurface -> Color.White.copy(alpha = 0.78f)
                                else -> Color(0xFF3C3C43)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.title,
                                    tint = tint,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                )
                                Spacer(Modifier.height(1.dp))
                                Text(
                                    text = tab.title,
                                    color = tint,
                                    fontSize = 10.5.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SoftLightOptionOverlay(
    title: String,
    options: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val c = LocalCupertinoColors.current
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(24.dp)
    ) {
        val maxPanelHeight = (maxHeight * 0.80f).coerceIn(200.dp, 420.dp)
        SoftLightSurface(
            shape = RoundedCornerShape(24.dp),
            onDarkMedia = true,
            tintOverride = Color(0xEC16181F),
            blurRadius = 28.dp,
            elevation = 16.dp,
            modifier = Modifier
                .widthIn(min = 250.dp, max = 340.dp)
                .heightIn(max = maxPanelHeight)
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onDismiss)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "关闭",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.14f))
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp)
                ) {
                    options.forEachIndexed { idx, (label, selected) ->
                        val rowShape = RoundedCornerShape(14.dp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .clip(rowShape)
                                .background(
                                    if (selected) c.accent.copy(alpha = 0.24f)
                                    else Color.White.copy(alpha = 0.06f)
                                )
                                .then(
                                    if (selected) Modifier.border(1.dp, c.accent.copy(alpha = 0.80f), rowShape)
                                    else Modifier
                                )
                                .clickable { onSelect(idx) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else Color(0xFFF2F3F7),
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(c.accent)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "已选中",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
