package dev.margbug.mydouyin.ui.cupertino

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlin.math.roundToInt

fun Modifier.cupertinoPressScale(scaleDown: Float = 0.96f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "cupertinoPress"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                try {
                    waitForUpOrCancellation()
                } finally {
                    pressed = false
                }
            }
        }
}

@Composable
fun CupertinoGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    color: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    LiquidGlassSurface(
        modifier = modifier,
        shape = shape,
        tintOverride = color,
        blurRadius = 22.dp,
        elevation = 6.dp,
        content = content
    )
}

@Composable
fun <T> CupertinoSegmentedControl(
    items: List<T>,
    selectedIndex: Int,
    labelOf: (T) -> String,
    accentOf: ((T) -> Color)? = null,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val density = LocalDensity.current
    if (items.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (c.isDark) Color(0xFF2C2C2E).copy(alpha = 0.85f) else Color(0xFFE5E5EA).copy(alpha = 0.9f))
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(18.dp))
            .padding(3.dp)
    ) {
        val segWidth = maxWidth / items.size
        val segWidthPx = with(density) { segWidth.toPx() }
        var isDragging by remember { mutableStateOf(false) }
        var dragOffsetPx by remember { mutableFloatStateOf(safeIndex * segWidthPx) }

        LaunchedEffect(safeIndex, segWidthPx) {
            if (!isDragging) dragOffsetPx = safeIndex * segWidthPx
        }

        val thumbOffsetPx by animateFloatAsState(
            targetValue = if (isDragging) dragOffsetPx else safeIndex * segWidthPx,
            animationSpec = if (isDragging) androidx.compose.animation.core.snap()
            else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "segOffset"
        )
        val previewIdx = if (isDragging && segWidthPx > 0f) {
            (dragOffsetPx / segWidthPx).roundToInt().coerceIn(0, items.lastIndex)
        } else safeIndex

        val selectedItem = items[previewIdx]
        val thumbColor by animateColorAsState(
            targetValue = accentOf?.invoke(selectedItem)
                ?: if (c.isDark) Color(0xFF48484A) else Color.White,
            label = "segColor"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .draggableTabPointer(
                    count = items.size,
                    segWidthPx = segWidthPx,
                    safeIndex = safeIndex,
                    onDragStart = { off -> isDragging = true; dragOffsetPx = off },
                    onDragMove = { off -> dragOffsetPx = off },
                    onDragCancel = { isDragging = false },
                    onCommitIndex = { targetIdx ->
                        if (targetIdx != safeIndex) onSelect(targetIdx)
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetPx.roundToInt(), 0) }
                    .width(segWidth)
                    .height(30.dp)
                    .shadow(if (c.isDark) 0.dp else 2.dp, RoundedCornerShape(15.dp))
                    .clip(RoundedCornerShape(15.dp))
                    .background(thumbColor)
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { idx, item ->
                    val isSel = idx == previewIdx
                    val txtColor = when {
                        isSel && accentOf != null -> Color.White
                        isSel -> c.label
                        else -> c.secondaryLabel
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(segWidth)
                            .height(30.dp)
                    ) {
                        Text(
                            text = labelOf(item),
                            color = txtColor,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

data class CupertinoTabItem(
    val title: String,
    val icon: ImageVector
)

@Composable
fun CupertinoBottomTabBar(
    tabs: List<CupertinoTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(c.glassFill)
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = c.separator)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(54.dp)
        ) {
            tabs.forEachIndexed { idx, tab ->
                val selected = idx == selectedIndex
                val scale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1.0f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                    label = "tabScale"
                )
                val tint = if (selected) c.accent else c.secondaryLabel
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (idx != selectedIndex) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            }
                        }
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = tint,
                        modifier = Modifier
                            .size(23.dp)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.title,
                        color = tint,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
fun CupertinoGroupedSection(
    header: String? = null,
    footer: String? = null,
    modifier: Modifier = Modifier,
    glass: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalCupertinoColors.current
    val shape = RoundedCornerShape(if (glass) 20.dp else 14.dp)
    val surface = if (glass) {
        val top = if (c.isDark) Color(0xFF242833) else Color.White
        val bottom = if (c.isDark) Color(0xFF181B22) else Color(0xFFF7F9FC)
        Modifier.background(Brush.verticalGradient(listOf(top, bottom)))
    } else {
        Modifier.background(c.cardBackground)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header,
                color = c.secondaryLabel,
                style = if (glass) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 16.dp, bottom = if (glass) 8.dp else 6.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(surface)
                .border(0.5.dp, c.glassBorder, shape),
            content = content
        )
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                color = c.secondaryLabel,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 16.dp)
            )
        }
    }
}

@Composable
fun CupertinoListRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    iconBgColor: Color? = null,
    showChevron: Boolean = false,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val c = LocalCupertinoColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (icon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(iconBgColor ?: c.accent)
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = c.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = c.secondaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    color = c.secondaryLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
            if (trailing != null) {
                trailing()
            } else if (showChevron) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = c.tertiaryLabel,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = c.separator,
                modifier = Modifier.padding(start = if (icon != null) 58.dp else 16.dp)
            )
        }
    }
}

@Composable
fun CupertinoSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.systemGreen else if (c.isDark) Color(0xFF39393D) else Color(0xFFE9E9EA),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "switchThumb"
    )

    Box(
        modifier = modifier
            .size(width = 50.dp, height = 30.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .clip(RoundedCornerShape(15.dp))
            .background(trackColor)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(it)
                }
            )
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(26.dp)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CupertinoSheet(
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalCupertinoColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = c.cardBackground,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .size(width = 38.dp, height = 4.5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(c.tertiaryLabel)
            )
        },
        content = content
    )
}
