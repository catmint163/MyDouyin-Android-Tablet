package dev.margbug.mydouyin.ui.components

import android.graphics.Paint
import dev.margbug.mydouyin.data.model.DanmakuItem

data class ScheduledDanmaku(
    val item: DanmakuItem,
    val lane: Int,
    val startMs: Long,
    val endMs: Long,
    val textWidth: Float
)

private class DanmakuLanes(
    private val width: Float,
    laneCount: Int,
    private val scrollDurationMs: Long,
    private val fixedDurationMs: Long,
    private val gapPx: Float,
    private val maxQueueDelayMs: Long
) {
    private val scrollLaneTailClearMs = LongArray(laneCount)
    private val scrollLaneTailExitMs = LongArray(laneCount)
    private val topLaneFreeAtMs = LongArray(laneCount)
    private val bottomLaneFreeAtMs = LongArray(laneCount)

    fun clear() {
        scrollLaneTailClearMs.fill(0)
        scrollLaneTailExitMs.fill(0)
        topLaneFreeAtMs.fill(0)
        bottomLaneFreeAtMs.fill(0)
    }

    fun place(item: DanmakuItem, requestedMs: Long, textWidth: Float): ScheduledDanmaku? {
        if (item.mode == 4 || item.mode == 5) {
            val lanes = if (item.mode == 4) bottomLaneFreeAtMs else topLaneFreeAtMs
            val lane = lanes.indices.firstOrNull { lanes[it] <= requestedMs } ?: return null
            val end = requestedMs + fixedDurationMs
            lanes[lane] = end
            return ScheduledDanmaku(item, lane, requestedMs, end, textWidth)
        }

        val duration = scrollDurationMs.coerceAtLeast(2500L)
        val speed = (width + textWidth) / duration.toFloat()
        val headCrossMs = (width / speed).toLong()
        val tailClearMs = ((textWidth + gapPx) / speed).toLong()
        fun startIn(lane: Int) = maxOf(requestedMs, scrollLaneTailClearMs[lane],
            scrollLaneTailExitMs[lane] - headCrossMs)
        val lane = scrollLaneTailClearMs.indices.minBy(::startIn)
        val start = startIn(lane)
        if (start - requestedMs > maxQueueDelayMs) return null

        val end = start + duration
        scrollLaneTailClearMs[lane] = start + tailClearMs
        scrollLaneTailExitMs[lane] = end
        return ScheduledDanmaku(item, lane, start, end, textWidth)
    }
}

object DanmakuScheduler {
    fun schedule(
        items: List<DanmakuItem>,
        paint: Paint,
        canvasWidth: Float,
        laneCount: Int,
        baseScrollMs: Long = 6500L,
        fixedDurationMs: Long = 4000L,
        gapPx: Float = 36f
    ): List<ScheduledDanmaku> {
        if (items.isEmpty() || canvasWidth <= 0f || laneCount <= 0) return emptyList()
        val lanes = DanmakuLanes(canvasWidth, laneCount, baseScrollMs, fixedDurationMs, gapPx, 0L)
        return items.asSequence().filter { it.text.isNotBlank() }.sortedBy { it.atMs }.mapNotNull { item ->
            lanes.place(item, item.atMs.coerceAtLeast(0L), paint.measureText(item.text).coerceAtLeast(12f))
        }.toList()
    }

    fun lowerBoundIndex(scheduled: List<ScheduledDanmaku>, minStartMs: Long): Int =
        lowerBound(scheduled.size) { scheduled[it].startMs < minStartMs }
}

/** Starts comments by video time and animates them using elapsed playback time at a fixed visual speed. */
internal class RealtimeDanmaku(
    width: Float,
    laneCount: Int,
    scrollDurationMs: Long,
    gapPx: Float
) {
    private val lanes = DanmakuLanes(width, laneCount, scrollDurationMs, 4000L, gapPx, 1_500L)
    private val inFlight = mutableListOf<ScheduledDanmaku>()
    private val emitted = mutableSetOf<DanmakuItem>()
    private var source: List<DanmakuItem>? = null
    private var cursor = 0
    private var discontinuity = -1L

    fun update(items: List<DanmakuItem>, frame: PlaybackClock.Frame, paint: Paint): List<ScheduledDanmaku> {
        if (frame.discontinuity != discontinuity) {
            discontinuity = frame.discontinuity
            lanes.clear()
            inFlight.clear()
            emitted.clear()
            source = null
        }
        val minMediaMs = frame.mediaMs - 1_250L
        if (items !== source) {
            source = items
            // A segment can arrive slightly late. Catch up without relaunching comments on screen.
            emitted.removeAll { it.atMs < minMediaMs }
            cursor = lowerBound(items.size) { items[it].atMs < minMediaMs }
        }
        inFlight.removeAll { it.endMs < frame.motionMs }
        while (cursor < items.size && items[cursor].atMs <= frame.mediaMs) {
            val item = items[cursor++]
            if (item.atMs < minMediaMs || !emitted.add(item)) continue
            lanes.place(item, frame.motionMs, paint.measureText(item.text).coerceAtLeast(12f))?.let(inFlight::add)
        }
        return inFlight
    }
}

private inline fun lowerBound(size: Int, isBefore: (Int) -> Boolean): Int {
    var low = 0
    var high = size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (isBefore(middle)) low = middle + 1 else high = middle
    }
    return low
}
