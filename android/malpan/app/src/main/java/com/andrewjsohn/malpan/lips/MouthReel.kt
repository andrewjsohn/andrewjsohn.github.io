package com.andrewjsohn.malpan.lips

/**
 * The last few seconds of mouth pictures, in memory only, for 다시 보기 (slow replay). Older pictures drop off as new
 * ones come, so memory stays bounded ([maxMs], and at most [maxFrames] pictures).
 */
class MouthReel<T : Any>(val maxMs: Long = 6000, val maxFrames: Int = 200) {
    class Frame<T>(val timeMs: Long, val image: T)

    private val frames = ArrayDeque<Frame<T>>()

    val size: Int get() = frames.size
    val durationMs: Long get() = if (frames.size < 2) 0 else frames.last().timeMs - frames.first().timeMs

    fun add(timeMs: Long, image: T) {
        if (frames.isNotEmpty() && timeMs <= frames.last().timeMs) return
        frames.addLast(Frame(timeMs, image))
        while (frames.size > maxFrames || (frames.size > 1 && timeMs - frames.first().timeMs > maxMs)) frames.removeFirst()
    }

    fun clear() = frames.clear()

    /** A copy to play back (the reel goes on filling while the copy plays). */
    fun snapshot(): List<Frame<T>> = frames.toList()

    companion object {
        /**
         * The frame to show [elapsedMs] (real time) into a replay of [frames] at [speed] (0.5 = half speed), looping
         * with a short pause on the last frame.
         */
        fun <T> indexAt(frames: List<Frame<T>>, elapsedMs: Long, speed: Float, pauseMs: Long = 600): Int {
            if (frames.size < 2) return 0
            val t0 = frames.first().timeMs
            val span = frames.last().timeMs - t0
            val loop = (span / speed).toLong() + pauseMs
            val into = (elapsedMs % loop).coerceAtMost((span / speed).toLong())
            val t = t0 + (into * speed).toLong()
            // The last frame at or before t.
            var lo = 0
            var hi = frames.size - 1
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (frames[mid].timeMs <= t) lo = mid else hi = mid - 1
            }
            return lo
        }
    }
}
