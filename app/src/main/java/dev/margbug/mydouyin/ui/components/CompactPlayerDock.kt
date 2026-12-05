package dev.margbug.mydouyin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

data class DockMenuAction(
    val label: String,
    val icon: ImageVector? = null,
    val active: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun CompactPlayerDock(
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    posMs: Long,
    durMs: Long,
    onSeek: (Long) -> Unit,
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit,
    menuActions: List<DockMenuAction>,
    rightIcon: ImageVector,
    rightContentDescription: String,
    rightTint: Color = Color.White,
    onRightClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val dockHeight = if (compact) 38.dp else 44.dp
    val barTouchH = if (compact) 18.dp else 20.dp
    val arrowRot by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "dockMenuRot"
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        AnimatedVisibility(
            visible = menuExpanded && menuActions.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 }
        ) {
            FloatingGlass(
                shape = RoundedCornerShape(18.dp),
                onMedia = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    menuActions.forEach { act ->
                        val bg = if (act.active) c.accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f)
                        val bd = if (act.active) c.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f)
                        val fg = if (act.active) Color.White else Color.White.copy(alpha = 0.92f)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(bg)
                                .border(0.75.dp, bd, CircleShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    act.onClick()
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            if (act.icon != null) {
                                Icon(
                                    imageVector = act.icon,
                                    contentDescription = act.label,
                                    tint = if (act.active) c.accent else fg,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = act.label,
                                color = fg,
                                fontSize = 12.sp,
                                fontWeight = if (act.active) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Three-piece floating capsule dock: left circle + center rounded rectangle + right circle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            FloatingGlass(
                onMedia = true,
                modifier = Modifier
                    .size(dockHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlay()
                    }
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier
                        .size(if (compact) 19.dp else 22.dp)
                        .align(Alignment.Center)
                )
            }

            Box(Modifier.weight(1f).height(dockHeight)) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleMenu()
                            }
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = if (durMs > 0L) "${formatDuration(posMs)} / ${formatDuration(durMs)}" else "菜单",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = if (compact) 10.sp else 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (menuExpanded) "收起" else "菜单",
                                color = if (menuExpanded) c.accent else Color.White.copy(alpha = 0.78f),
                                fontSize = if (compact) 10.sp else 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = null,
                                tint = if (menuExpanded) c.accent else Color.White.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .size(14.dp)
                                    .graphicsLayer { rotationZ = arrowRot }
                            )
                        }
                    }

                    if (durMs > 0L) {
                        SlimProgressBar(
                            posMs = posMs,
                            durMs = durMs,
                            accentColor = c.accent,
                            onSeek = onSeek,
                            idleBarHeight = 2.8.dp,
                            draggingBarHeight = 5.dp,
                            barTouchHeight = barTouchH,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp)
                        )
                    } else {
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            FloatingGlass(
                onMedia = true,
                modifier = Modifier
                    .size(dockHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRightClick()
                    }
            ) {
                Icon(
                    imageVector = rightIcon,
                    contentDescription = rightContentDescription,
                    tint = rightTint,
                    modifier = Modifier
                        .size(if (compact) 18.dp else 20.dp)
                        .align(Alignment.Center)
                )
            }
        }
    }
}
