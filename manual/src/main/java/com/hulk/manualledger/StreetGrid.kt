package com.hulk.manualledger

import java.time.YearMonth
import kotlin.math.*

/** Street centre lines lie half a cell from the plot centres, including the perimeter. */
internal class StreetGrid(month: YearMonth) {
    private val halfHeight = .5f - CalendarProjection.dayCenter(month, 1).y

    fun step(camera: StreetCamera, forward: Float, right: Float, seconds: Float): StreetCamera {
        val magnitude = hypot(forward, right)
        if (!magnitude.isFinite() || magnitude <= 0f || !seconds.isFinite() || seconds <= 0f) return camera
        val yaw = camera.heading * PI.toFloat() / 180f
        // The renderer looks along (cos, sin, 0) with +Z up.
        val dx = forward * cos(yaw) + right * sin(yaw)
        val dy = forward * sin(yaw) - right * cos(yaw)
        val distance = magnitude.coerceAtMost(1f) * .88f * seconds.coerceAtMost(.1f)

        val x = camera.x.coerceIn(-3.5f, 3.5f)
        val y = camera.y.coerceIn(-halfHeight, halfHeight)
        if (x != camera.x || y != camera.y) return camera.copy(x = x, y = y)
        val crossX = round(x + 3.5f) - 3.5f
        val crossY = round(y + halfHeight) - halfHeight
        val onColumn = x == crossX
        val onRow = y == crossY
        // Ignore small angular noise, especially when pushing against the perimeter.
        val threshold = magnitude * .2f
        val canX = abs(dx) > threshold && x * sign(dx) < 3.5f
        val canY = abs(dy) > threshold && y * sign(dy) < halfHeight
        val preferX = canX && (!canY || abs(dx) >= abs(dy))

        // Finish this block before turning. A sideways push seeks the nearest crossing.
        // Stop exactly on the crossing for one frame so interpolation never cuts a corner.
        fun advance(value: Float, nearest: Float, direction: Float): Float {
            val next = if ((nearest - value) * direction > 0f) nearest else nearest + sign(direction)
            return if (abs(next - value) <= distance + 1e-6f) next else value + sign(direction) * distance
        }
        return when {
            !canX && !canY -> camera.copy(x = x, y = y)
            onRow && (!onColumn || preferX) ->
                camera.copy(x = advance(x, crossX, if (canX) dx else crossX - x), y = y)
            onColumn ->
                camera.copy(x = x, y = advance(y, crossY, if (canY) dy else crossY - y))
            else -> camera // Outside the route contract. Never guess a path across a lot.
        }
    }
}
