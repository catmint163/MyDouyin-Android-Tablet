package dev.margbug.mydouyin.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.mydouyin.data.model.DanmakuItem
import kotlin.math.floor

@Composable
fun DanmakuOverlay(
    items: List<DanmakuItem>,
    clock: PlaybackClock,
    enabled: Boolean,
    opacity: Float,
    speedFactor: Float = 1.0f,
    fontScale: Float = 1.0f,
    areaRatio: Float = 0.65f,
    modifier: Modifier = Modifier,
    constantScrollSpeed: Boolean = false
) {
    if (!enabled || items.isEmpty()) return

    val density = LocalDensity.current
    val textSizePx = with(density) { (16.5f * fontScale.coerceIn(0.75f, 1.4f)).sp.toPx() }
    val laneHeightPx = with(density) { (26f * fontScale.coerceIn(0.75f, 1.4f)).dp.toPx() }
    val gapPx = with(density) { 24.dp.toPx() }
    val topPaddingPx = with(density) { 10.dp.toPx() }
    val scrollDurationMs = (6800f / speedFactor.coerceIn(0.6f, 1.8f)).toLong()
    val alphaInt = (opacity.coerceIn(0.15f, 1f) * 255).toInt()

    val fillPaint = remember(textSizePx, alphaInt) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            alpha = alphaInt
            setShadowLayer(4f, 0f, 1.5f, android.graphics.Color.argb((alphaInt * 0.7f).toInt(), 0, 0, 0))
        }
    }
    val strokePaint = remember(textSizePx, alphaInt) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = android.graphics.Color.argb((alphaInt * 0.72f).toInt(), 0, 0, 0)
        }
    }

    // VSYNC tick state read ONLY inside Canvas draw lambda -> zero recomposition per frame,
    // and throttled when paused to save battery.
    val vsyncTick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(clock, enabled) {
        var pausedAt = -1L
        while (enabled) {
            if (clock.isPlaying()) {
                pausedAt = -1L
                withFrameNanos { frameNanos ->
                    vsyncTick.longValue = frameNanos
                }
            } else {
                val now = clock.nowMs()
                if (now != pausedAt) {
                    pausedAt = now
                    vsyncTick.longValue = System.nanoTime()
                }
                kotlinx.coroutines.delay(120L)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val usableHeight = (heightPx * areaRatio.coerceIn(0.25f, 1.0f)).coerceAtLeast(laneHeightPx)
        val laneCount = floor(usableHeight / laneHeightPx).toInt().coerceIn(1, 14)

        val realtime = remember(clock, widthPx, laneCount, textSizePx, scrollDurationMs, gapPx, constantScrollSpeed) {
            if (constantScrollSpeed && widthPx > 0f) RealtimeDanmaku(widthPx, laneCount, scrollDurationMs, gapPx) else null
        }
        val realtimeItems = remember(items, realtime) {
            if (realtime != null) items.filter { it.text.isNotBlank() }.sortedBy { it.atMs } else emptyList()
        }
        val scheduled = remember(items, widthPx, laneCount, textSizePx, scrollDurationMs, gapPx, realtime) {
            if (realtime != null) emptyList() else DanmakuScheduler.schedule(
                items = items,
                paint = fillPaint,
                canvasWidth = widthPx,
                laneCount = laneCount,
                baseScrollMs = scrollDurationMs,
                fixedDurationMs = 4000L,
                gapPx = gapPx
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read vsyncTick to subscribe ONLY the GPU draw pass to VSYNC
            @Suppress("UNUSED_VARIABLE")
            val tick = vsyncTick.longValue
            val frame = clock.frame()
            val nowMs = if (realtime != null) frame.motionMs else frame.mediaMs
            val displayed = realtime?.update(realtimeItems, frame, fillPaint) ?: scheduled
            val maxWin = scrollDurationMs.coerceAtLeast(4500L)
            val startIdx = if (realtime != null) 0 else DanmakuScheduler.lowerBoundIndex(scheduled, nowMs - maxWin)

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                for (i in startIdx until displayed.size) {
                    val sd = displayed[i]
                    if (sd.startMs > nowMs && realtime == null) break
                    if (nowMs < sd.startMs || nowMs > sd.endMs) continue

                    val d = sd.item
                    val x = when (d.mode) {
                        4, 5 -> (size.width - sd.textWidth) / 2f
                        else -> {
                            val progress = (nowMs - sd.startMs).toFloat() / (sd.endMs - sd.startMs).toFloat()
                            size.width - (size.width + sd.textWidth) * progress
                        }
                    }
                    val y = when (d.mode) {
                        4 -> (size.height - topPaddingPx - sd.lane * laneHeightPx).coerceAtLeast(topPaddingPx + laneHeightPx)
                        else -> topPaddingPx + (sd.lane + 1) * laneHeightPx - (laneHeightPx * 0.22f)
                    }

                    // Gentle edge fade for smooth visual entry/exit
                    val edgeAlpha = if (d.mode == 4 || d.mode == 5) {
                        alphaInt
                    } else {
                        val fadeIn = ((nowMs - sd.startMs) / 180f).coerceIn(0f, 1f)
                        val fadeOut = ((sd.endMs - nowMs) / 220f).coerceIn(0f, 1f)
                        (alphaInt * minOf(fadeIn, fadeOut)).toInt()
                    }

                    val rgb = (d.color and 0xFFFFFFL).toInt()
                    val argb = (edgeAlpha shl 24) or (if (rgb == 0) 0xFFFFFF else rgb)
                    fillPaint.color = argb
                    strokePaint.alpha = (edgeAlpha * 0.72f).toInt()

                    nc.drawText(d.text, x, y, strokePaint)
                    nc.drawText(d.text, x, y, fillPaint)
                }
            }
        }
    }
}
