package com.hulk.manualledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth

private val mapGold = Color(0xFFFFD58D)
private val mapSea = Color(0xFF53978F)
private val mapGround = Color(0xFF344A58)

@Composable
internal fun StreetMap(
    month: YearMonth, days: Map<Int, List<CityFloor>>, camera: StreetCamera, day: Int,
    modifier: Modifier, target: Int? = day, points: List<StreetCamera> = emptyList(), onOpen: () -> Unit,
) {
    StreetPlan(month, days, camera, day, target, points, null,
        modifier.width(108.dp).testTag("street-map").semantics {
            contentDescription = "打开街区地图，已选${month.monthValue}月${day}日" +
                if (target == null) "，返回漫游路线" else if (points.isNotEmpty()) "，前往${target}日" else ""
        }.clip(RoundedCornerShape(15.dp)).clickable(onClick = onOpen))
}

@Composable
internal fun StreetAtlas(
    month: YearMonth, days: Map<Int, List<CityFloor>>, camera: StreetCamera, day: Int,
    target: Int, points: List<StreetCamera>, onPreview: (Int) -> Unit, modifier: Modifier,
) {
    StreetPlan(month, days, camera, day, target, points, onPreview, modifier.fillMaxWidth())
}

@Composable
private fun StreetPlan(
    month: YearMonth, days: Map<Int, List<CityFloor>>, camera: StreetCamera, day: Int,
    target: Int?, points: List<StreetCamera>, onPreview: ((Int) -> Unit)?, modifier: Modifier,
) {
    val expanded = onPreview != null
    val totals = remember(days, expanded) {
        if (expanded) days.mapValues { CityCalendarModel.total(it.value) } else emptyMap()
    }
    val peak = remember(totals) { totals.values.maxOrNull() ?: 0.0 }
    val offset = month.atDay(1).dayOfWeek.value - 1
    val weeks = (offset + month.lengthOfMonth() + 6) / 7
    val inset = if (expanded) 12.dp else 9.dp
    val height = (if (expanded) 44.dp else 13.dp) * weeks + inset * 2
    Box(modifier.height(height).clip(RoundedCornerShape(15.dp))
        .background(Color(0xFF102637).copy(alpha = if (expanded) 1f else .83f)).padding(inset)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width / 7f
            val h = size.height / weeks
            val gap = if (expanded) 4.dp.toPx() else 1.35.dp.toPx()
            val radius = CornerRadius(if (expanded) 7.dp.toPx() else 1.5.dp.toPx())
            repeat(weeks * 7) { slot ->
                val date = slot - offset + 1
                val valid = date in 1..month.lengthOfMonth()
                val origin = Offset(slot % 7 * w + gap, slot / 7 * h + gap)
                val extent = Size(w - gap * 2, h - gap * 2)
                val fill = when {
                    !valid -> mapGround.copy(alpha = .35f)
                    date == target -> mapGold
                    !days[date].isNullOrEmpty() -> if (expanded) Color(0xFF27665F) else mapSea
                    else -> mapGround
                }
                drawRoundRect(fill, origin, extent, radius)
                val amount = totals[date] ?: 0.0
                if (expanded && amount > 0.0 && peak > 0.0) {
                    val start = origin + Offset(extent.width * .16f, extent.height * .84f)
                    val span = extent.width * .68f
                    val ink = if (date == target) Color(0xFF704313) else Color(0xFFB0F5D8)
                    drawLine(ink.copy(alpha = .18f), start, start + Offset(span, 0f), 2.dp.toPx())
                    drawLine(ink, start, start + Offset(span * (amount / peak).toFloat(), 0f), 2.dp.toPx())
                }
                if (date == day && day != target) {
                    drawRoundRect(Color.White.copy(.65f), origin, extent, radius, style = Stroke(1.dp.toPx()))
                }
            }
            fun project(p: StreetCamera) = Offset((p.x + 3.5f) * w, (p.y + weeks * .5f) * h)
            for (i in 1 until points.size) {
                drawLine(mapGold, project(points[i - 1]), project(points[i]),
                    if (expanded) 2.5.dp.toPx() else 1.4.dp.toPx(), StrokeCap.Round)
            }
            if (points.isNotEmpty() && target == null) {
                drawCircle(mapGold, 3.dp.toPx(), project(points.last()))
            }
            if (points.isNotEmpty() && target != null) {
                val goal = CalendarProjection.dayCenter(month, target)
                val door = project(points.last())
                val plot = Offset((goal.x + 3.5f) * w, (goal.y + weeks * .5f) * h)
                val dash = if (expanded) 3.dp.toPx() else 1.5.dp.toPx()
                val width = if (expanded) 1.8.dp.toPx() else 1.dp.toPx()
                // The route stops on the street. Link it to the lot without crossing its date label.
                val edge = plot + (door - plot) * (.40f / maxOf(
                    kotlin.math.abs((door.x - plot.x) / w), kotlin.math.abs((door.y - plot.y) / h), .5f))
                drawLine(mapGold, door, edge, width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
                drawCircle(mapGold, width * 1.6f, edge)
            }
            val location = project(camera)
            val r = if (expanded) 9.dp.toPx() else 6.dp.toPx()
            rotate(camera.heading, location) {
                val arrow = Path().apply {
                    moveTo(location.x + r, location.y)
                    lineTo(location.x - r * .75f, location.y - r * .8f)
                    lineTo(location.x - r * .45f, location.y)
                    lineTo(location.x - r * .75f, location.y + r * .8f)
                    close()
                }
                drawPath(arrow, Color(0xFF0C2032), style = Stroke(2.dp.toPx()))
                drawPath(arrow, Color.White)
            }
        }
        if (onPreview != null) {
            Column(Modifier.fillMaxSize()) {
                repeat(weeks) { row ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        repeat(7) { col ->
                            val date = row * 7 + col - offset + 1
                            if (date !in 1..month.lengthOfMonth()) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                Box(Modifier.weight(1f).fillMaxHeight().testTag("street-plot-$date")
                                    .semantics {
                                        selected = date == target
                                        contentDescription = "${month.monthValue}月${date}日"
                                    }.clickable { onPreview(date) }, contentAlignment = Alignment.Center) {
                                    Text(date.toString(), color = if (date == target) Color(0xFF102637) else Color.White,
                                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
