package com.hulk.manualledger

import java.time.YearMonth
import kotlin.math.*

internal interface StreetPath {
    val duration: Float
    fun at(seconds: Float): StreetCamera
}

/** On an unobstructed street grid a shortest path needs at most two turns. */
internal class StreetJourney(month: YearMonth, private val origin: StreetCamera, private val target: StreetCamera) : StreetPath {
    private val halfHeight = .5f - CalendarProjection.dayCenter(month, 1).y
    // Horizontal slide controls also accept positions within .001 of the centre line.
    private fun onRow(p: StreetCamera) = abs(p.y - (round(p.y + halfHeight) - halfHeight)) < .001f
    private fun onColumn(p: StreetCamera) = p.x == round(p.x + 3.5f) - 3.5f

    private fun route(): List<StreetCamera> {
        val a = origin
        val b = target
        val candidates = mutableListOf<List<StreetCamera>>()
        fun via(vararg corners: StreetCamera) {
            val result = mutableListOf(a)
            for (point in corners) {
                if (point.x != result.last().x || point.y != result.last().y) result += point
            }
            if (result.size > 1 && result.last().x == b.x && result.last().y == b.y) result.removeAt(result.lastIndex)
            result += b
            candidates += result
        }
        if (a.y == b.y && onRow(a) || a.x == b.x && onColumn(a)) via()
        if (onRow(a) && onColumn(b)) via(a.copy(x = b.x))
        if (onColumn(a) && onRow(b)) via(a.copy(y = b.y))
        if (onRow(a) && onRow(b)) for (i in 0..7) {
            val x = i - 3.5f
            via(a.copy(x = x), b.copy(x = x))
        }
        if (onColumn(a) && onColumn(b)) for (i in 0..(2 * halfHeight).toInt()) {
            val y = i - halfHeight
            via(a.copy(y = y), b.copy(y = y))
        }
        return candidates.minWith(compareBy<List<StreetCamera>> { path ->
            path.zipWithNext().sumOf { (p, q) ->
                abs(p.x.toDouble() - q.x) + abs(p.y.toDouble() - q.y)
            }
        }.thenBy { it.size })
    }

    val points = route()
    private data class Leg(val from: StreetCamera, val to: StreetCamera, val start: Float, val length: Float)
    private val legs = mutableListOf<Leg>()
    private var total = 0f
    override val duration get() = min(10f, total)

    init {
        var pose = origin
        fun leg(end: StreetCamera, length: Float) {
            legs += Leg(pose, end, total, length)
            total += length
            pose = end
        }
        fun turn(end: StreetCamera) {
            val delta = ((end.heading - pose.heading) % 360f + 540f) % 360f - 180f
            val next = end.copy(heading = pose.heading + delta)
            if (pose != next) leg(next, max(.35f, abs(delta) / 150f))
        }
        for (point in points.drop(1)) {
            val dx = point.x - pose.x
            val dy = point.y - pose.y
            if (dx == 0f && dy == 0f) continue
            turn(pose.copy(heading = atan2(dy, dx) * 180f / PI.toFloat(), elevation = 8f))
            leg(pose.copy(x = point.x, y = point.y), max(.1f, hypot(dx, dy) / 1.1f))
        }
        turn(target)
    }

    override fun at(seconds: Float): StreetCamera {
        if (seconds >= duration) return target
        if (seconds <= 0f) return origin
        val time = seconds * total / duration
        val leg = legs.firstOrNull { time < it.start + it.length } ?: return target
        val t = ((time - leg.start) / leg.length).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        val a = leg.from
        val b = leg.to
        return StreetCamera(a.x + (b.x-a.x)*t, a.y + (b.y-a.y)*t,
            a.heading + (b.heading-a.heading)*smooth, a.elevation + (b.elevation-a.elevation)*smooth,
            a.eye + (b.eye-a.eye)*smooth, a.fov + (b.fov-a.fov)*smooth)
    }
}
