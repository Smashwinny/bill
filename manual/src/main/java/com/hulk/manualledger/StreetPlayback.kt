package com.hulk.manualledger

/** A pause preserves the route and elapsed time but drops the frame clock anchor. */
internal class StreetPlayback(private val route: StreetRoute) {
    private var elapsedNanos = 0L
    private var previousFrame: Long? = null
    private val seconds get() = elapsedNanos / 1_000_000_000f
    val finished get() = seconds >= route.duration

    fun pause() {
        previousFrame = null
    }

    fun frame(nowNanos: Long): StreetCamera {
        previousFrame?.let { elapsedNanos += (nowNanos - it).coerceAtLeast(0L) }
        previousFrame = nowNanos
        return route.at(seconds)
    }
}
