package com.hulk.manualledger

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Decorative shoreline only. The calendar owns every hit target and every building. */
internal fun DrawScope.drawIslandCoast(camera: CalendarProjection, weeks: Int) {
    fun point(x: Float, y: Float, z: Float = -.13f): Offset =
        camera.project(ScenePoint(x, y, z)).let { Offset(it.x, it.y) }
    val half = weeks * .5f
    val foam = Color(0xFFF1FFFB)
    // The reflected sky stays still while the coastline rotates with the camera.
    for (i in 1..135) {
        val at = Offset(size.width * ((i * 73) % 137) / 137f, size.height * ((i * i * 7 + 29 * i) % 139) / 139f)
        val width = (2 + i % 12).dp.toPx()
        drawLine(foam.copy(alpha = .13f + .045f * (i % 5)), at, at + Offset(width, 0f), .8.dp.toPx())
        if (i % 4 == 0) drawLine(foam.copy(alpha = .32f), at + Offset(-width, 4f), at + Offset(-width*.25f, 4f), .7.dp.toPx())
    }

    // A rounded quay with extra room for the weekday promenade on the south side.
    fun coast(margin: Float, irregularity: Float, z: Float): Path {
        // Widen the promenade into the existing shallow water, keeping the outer surf fixed.
        val south = if (margin <= .37f) .47f else .29f
        val path = Path()
        for (corner in 0..3) {
            val x = if (corner == 0 || corner == 3) 3.53f else -3.53f
            val y = if (corner < 2) half + south else -half
            val nx = if (corner == 0 || corner == 2) -x else x
            val ny = if (corner == 0 || corner == 2) y else south - y
            for (k in 0..30) {
                val a = (corner + k.coerceAtMost(6)/6.0) * PI * .5
                val t = (k - 6).coerceAtLeast(0) / 24f
                val phase = (corner * 30 + k) * PI / 60
                val r = margin + irregularity * (.54 + .31*sin(phase*11) + .15*cos(phase*23)).toFloat()
                val p = point(x + (nx-x)*t + r*cos(a).toFloat(), y + (ny-y)*t + r*sin(a).toFloat(), z)
                if (corner == 0 && k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
        }
        path.close()
        return path
    }
    drawPath(coast(.78f, .39f, -.18f), Color(0x305DE3CD))
    drawPath(coast(.61f, .3f, -.17f), Color(0x5679E9CE))
    drawPath(coast(.49f, .21f, -.16f), Color(0x88A1E8CF))
    drawPath(coast(.5f, .21f, -.16f), foam.copy(.65f), style = Stroke(.85.dp.toPx()))
    drawPath(coast(.37f, .15f, -.14f), Color(0xFFFFF1CA))
    drawPath(coast(.31f, .06f, -.09f), Color(0xFFCCAB84))
    drawPath(coast(.3f, 0f, 0f), Color(0xFFF5E4BC))

    // Small lateen sails give the open water a scale reference.
    fun sail(x: Float, y: Float, side: Float) {
        fun triangle(a: Offset, b: Offset, c: Offset, color: Color) {
            drawPath(Path().apply {
                moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
            }, color)
        }
        val bow = point(x, y - .21f * side)
        val stern = point(x, y + .16f * side)
        for (sign in listOf(-1, 1)) {
            drawLine(foam.copy(.65f), stern, point(x + sign * .12f, y + .65f * side), .8.dp.toPx())
        }
        drawLine(Color(0xFF305368), bow, stern, 2.dp.toPx())
        val mast = point(x,y,.33f)
        val jib = point(x,y,-.08f)
        // Keep both sails visible even when looking straight down the keel.
        val span = (mast - jib).getDistance().coerceAtLeast(5.dp.toPx()) * .54f
        triangle(mast, jib, jib + Offset(span * side, -span * .12f), foam)
        triangle(mast * .77f + jib * .23f, jib, jib - Offset(span * side * .86f, span * .14f), Color(0xFFFF9958))
        val glow = Color(0xFFFFDC82)
        drawCircle(Brush.radialGradient(listOf(glow.copy(.7f), Color.Transparent), mast, span), span, mast)
        drawCircle(Color(0xFFFFF8C8), 1.2.dp.toPx(), mast)
    }
    sail(-2.12f, -half-1.48f, 1f)
    sail(1.85f, half+1.74f, -1f)
}
