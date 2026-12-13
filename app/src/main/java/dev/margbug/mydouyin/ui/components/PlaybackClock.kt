package dev.margbug.mydouyin.ui.components

import android.os.SystemClock
import kotlin.math.abs

/** Interpolates the player position between updates for frame-synced overlays. */
class PlaybackClock {
    internal data class Frame(val mediaMs: Long, val motionMs: Long, val discontinuity: Long)

    private data class Anchor(
        val position: Long,
        val timeNs: Long,
        val playing: Boolean,
        val speed: Float,
        val motionNs: Long = 0L,
        val discontinuity: Long = 0L
    ) {
        private fun elapsed(time: Long) = if (playing) (time - timeNs).coerceAtLeast(0L) else 0L

        fun positionAt(time: Long): Long = if (!playing) position else {
            position + (elapsed(time) * speed.toDouble() / 1_000_000.0).toLong()
        }

        fun motionAt(time: Long) = motionNs + elapsed(time)
    }

    @Volatile
    private var anchor = Anchor(0L, SystemClock.elapsedRealtimeNanos(), false, 1f)

    fun sync(mediaPosMs: Long, isPlaying: Boolean, speed: Float, discontinuity: Boolean = false) {
        val now = SystemClock.elapsedRealtimeNanos()
        val previous = anchor
        val actual = mediaPosMs.coerceAtLeast(0L)
        val predicted = previous.positionAt(now)
        val nextSpeed = speed.coerceIn(0.25f, 4f)
        val position = when {
            discontinuity -> actual
            previous.playing && isPlaying && nextSpeed != previous.speed && abs(actual - predicted) <= 250L -> predicted
            previous.playing && isPlaying && predicted > actual && predicted - actual <= 250L -> predicted
            else -> actual
        }
        anchor = Anchor(position, now, isPlaying, nextSpeed, previous.motionAt(now),
            previous.discontinuity + if (discontinuity) 1L else 0L)
    }

    fun nowMs(): Long = anchor.positionAt(SystemClock.elapsedRealtimeNanos())

    fun isPlaying(): Boolean = anchor.playing

    internal fun frame(): Frame {
        val current = anchor
        val now = SystemClock.elapsedRealtimeNanos()
        return Frame(current.positionAt(now), current.motionAt(now) / 1_000_000L, current.discontinuity)
    }
}
