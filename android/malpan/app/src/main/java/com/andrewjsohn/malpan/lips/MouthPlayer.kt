package com.andrewjsohn.malpan.lips

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What the mouth view shows: live, frozen on one picture (stepped with ◀ ▶), or the last seconds replayed slowly
 * (looping until stopped). Replays and freezes work on a copy of the [MouthReel], so the live reel keeps filling.
 */
class MouthPlayer<T : Any> {
    enum class State { LIVE, FROZEN, REPLAY }

    var state by mutableStateOf(State.LIVE)
        private set
    var frames by mutableStateOf<List<MouthReel.Frame<T>>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var speed by mutableFloatStateOf(0.5f)

    /** When the replay started (ms on the clock passed to [tick]). */
    private var startedAt by mutableLongStateOf(-1L)

    /** The picture to show while not live (null when live, or nothing was kept). */
    val shown: T? get() = if (state == State.LIVE) null else frames.getOrNull(index)?.image

    /** 다시 보기: plays the last seconds at [speed], from the start, again and again. */
    fun replay(reel: MouthReel<T>) {
        val snap = if (state == State.LIVE || frames.isEmpty()) reel.snapshot() else frames
        if (snap.isEmpty()) return
        frames = snap
        index = 0
        startedAt = -1L
        state = State.REPLAY
    }

    /** 멈춤: holds the picture (live: the newest; replaying: the one on screen). */
    fun freeze(reel: MouthReel<T>) {
        when (state) {
            State.LIVE -> {
                val snap = reel.snapshot()
                if (snap.isEmpty()) return
                frames = snap
                index = snap.lastIndex
            }
            State.REPLAY -> {}
            State.FROZEN -> return
        }
        state = State.FROZEN
    }

    /** 계속: back to the live picture. */
    fun live() {
        state = State.LIVE
        frames = emptyList()
        index = 0
    }

    /** ◀ ▶ one picture at a time (freezes a replay where it is). */
    fun step(by: Int) {
        if (frames.isEmpty() || state == State.LIVE) return
        state = State.FROZEN
        index = (index + by).coerceIn(0, frames.lastIndex)
    }

    /** Moves a replay on; [nowMs] is any steady clock. */
    fun tick(nowMs: Long) {
        if (state != State.REPLAY) return
        if (startedAt < 0) startedAt = nowMs
        index = MouthReel.indexAt(frames, nowMs - startedAt, speed)
    }

    /** Speed changed mid-replay: start the loop again so the new speed shows at once. */
    fun changeSpeed(s: Float) {
        speed = s
        startedAt = -1L
    }
}
