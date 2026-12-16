package com.hulk.manualledger

import java.time.YearMonth
import kotlin.math.*

/** Street coordinates use the same units as the calendar plots. */
internal data class StreetCamera(
    val x: Float, val y: Float, val heading: Float, val elevation: Float,
    val eye: Float = .115f, val fov: Float = 72f,
) {
    fun look(dx: Float, dy: Float, zoom: Float) = copy(
        heading = (heading + dx) % 360f,
        elevation = (elevation + dy).coerceIn(-36f, 76f),
        fov = (fov / zoom).coerceIn(42f, 92f),
    )

    fun move(distance: Float) = copy(x = (x + distance).coerceIn(-3.52f, 3.52f))

    /** Descend along the empty street, never through occupied plots. */
    fun arriving(progress: Float): StreetCamera {
        val remaining = (1f - progress).coerceIn(0f, 1f)
        return copy(eye = eye + 2.85f * remaining * remaining,
            elevation = elevation - (elevation + 47f) * remaining,
            fov = fov + 5f * remaining)
    }

    companion object {
        fun forDay(month: YearMonth, day: Int, height: Float): StreetCamera {
            val plot = CalendarProjection.dayCenter(month, day)
            val direction = if (plot.x > 0f) 1f else -1f
            val distance = (1.06f + height * .33f).coerceAtMost(1.85f)
            val offset = if (abs(plot.x) + distance <= 3.5f) direction else -direction
            val x = plot.x + offset * distance
            val heading = atan2(-.27f, plot.x - x) * 180f / PI.toFloat()
            return StreetCamera(x, plot.y + .5f, heading, 6f + height * 5f)
        }
    }
}

private operator fun ScenePoint.minus(p: ScenePoint) = ScenePoint(x-p.x, y-p.y, z-p.z)
private fun ScenePoint.cross(p: ScenePoint) = ScenePoint(y*p.z-z*p.y, z*p.x-x*p.z, x*p.y-y*p.x)
private fun ScenePoint.dot(p: ScenePoint) = x*p.x + y*p.y + z*p.z

internal data class StreetHit(val day: Int, val layer: CityLayer?)

internal fun streetHit(origin: ScenePoint, far: ScenePoint, scene: CityScene): StreetHit? {
    val ray = far - origin
    var closest = 1f
    var result: StreetHit? = null
    for (faces in listOf(scene.buildings, scene.ground)) for (face in faces) {
        if (face.day == null) continue
        val a = face.corners.first()
        for (i in 1 until face.corners.lastIndex) {
            val e1 = face.corners[i] - a
            val e2 = face.corners[i+1] - a
            val p = ray.cross(e2)
            val det = e1.dot(p)
            if (abs(det) < 1e-7f) continue
            val delta = origin - a
            val u = delta.dot(p) / det
            if (u !in 0f..1f) continue
            val q = delta.cross(e1)
            val v = ray.dot(q) / det
            if (v < 0f || u + v > 1f) continue
            val t = e2.dot(q) / det
            if (t > 0f && t < closest) {
                closest = t
                result = StreetHit(face.day, face.layer)
            }
        }
    }
    return result
}

/** Follow the grid through occupied rows. Each turn is made at a crossing, never through a lot. */
internal class StreetRoute(origin: StreetCamera, month: YearMonth, occupied: Set<Int>) : StreetPath {
    private data class Leg(val from: StreetCamera, val to: StreetCamera, val start: Float, val duration: Float)
    private val legs = mutableListOf<Leg>()
    override var duration = 0f
        private set

    init {
        var pose = origin
        fun leg(next: StreetCamera, seconds: Float) {
            if (seconds <= 0f) return
            legs += Leg(pose, next, duration, seconds)
            duration += seconds
            pose = next
        }
        fun turn(degrees: Float) {
            val delta = ((degrees - pose.heading) % 360f + 540f) % 360f - 180f
            leg(pose.copy(heading = pose.heading + delta, elevation = 10f),
                max(.42f, abs(delta) / 75f))
        }
        val rows = occupied.map { CalendarProjection.dayCenter(month, it).y + .5f }.distinct().sorted()
        val rowAnchor = CalendarProjection.dayCenter(month, 1).y + .5f
        val onStreet = abs(origin.y - rowAnchor - round(origin.y - rowAnchor)) < .001f
        val lines = if (onStreet) (rows + origin.y).distinct() else rows.ifEmpty { listOf(rowAnchor) }
        val current = lines.minBy { abs(it - origin.y) }
        val itinerary = listOf(current) + lines.filter { it != current }.sortedBy { abs(it - current) }
        var east = cos(origin.heading * PI / 180.0) >= 0
        if (origin.x > 2.45f) east = false
        if (origin.x < -2.45f) east = true
        // A paused north-south leg resumes along its intersection column.
        if (origin.y != current) {
            turn(if (current > pose.y) 90f else -90f)
            leg(pose.copy(y = current), abs(pose.y-current) / .42f)
        }
        for ((i, row) in itinerary.withIndex()) {
            if (i > 0) {
                turn(if (row > pose.y) 90f else -90f)
                leg(pose.copy(y = row), abs(pose.y-row) / .42f)
            }
            turn(if (east) -7f else -173f)
            val exit = if (east) 2.5f else -2.5f
            leg(pose.copy(x = exit), abs(pose.x-exit) / .42f)
            east = !east
        }
        turn(if (east) -12f else -168f)
    }

    override fun at(seconds: Float): StreetCamera {
        val leg = legs.firstOrNull { seconds < it.start + it.duration } ?: return legs.last().to
        val t = ((seconds - leg.start) / leg.duration).coerceIn(0f,1f)
        val smooth = t * t * (3f - 2f * t)
        val a = leg.from
        val b = leg.to
        return a.copy(x = a.x + (b.x-a.x)*t, y = a.y + (b.y-a.y)*t,
            heading = a.heading + (b.heading-a.heading)*smooth,
            elevation = a.elevation + (b.elevation-a.elevation)*smooth)
    }
}
