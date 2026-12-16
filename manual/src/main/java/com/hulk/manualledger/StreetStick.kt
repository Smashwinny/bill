package com.hulk.manualledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun StreetStick(
    modifier: Modifier = Modifier,
    onInput: (forward: Float, right: Float) -> Unit,
) {
    val input by rememberUpdatedState(onInput)
    var direction by remember { mutableStateOf(Offset.Zero) }
    fun release() {
        direction = Offset.Zero
        input(0f, 0f)
    }
    DisposableEffect(Unit) { onDispose { release() } }
    Canvas(
        modifier.size(100.dp).testTag("street-stick")
            .semantics { contentDescription = "行走摇杆" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val diameter = minOf(size.width, size.height).toFloat()
                    // Grabbing the thumb starts at rest. Pressing the outer arrows moves immediately.
                    val origin = if ((down.position - center).getDistance() <= diameter * .18f) down.position else center
                    val range = diameter * .32f
                    fun update(position: Offset) {
                        val delta = position - origin
                        val distance = delta.getDistance()
                        val t = ((distance / range - .10f) / .90f).coerceIn(0f, 1f)
                        val speed = t * t * (3f - 2f * t)
                        direction = if (speed > 0f) delta * (speed / distance) else Offset.Zero
                        input(-direction.y, direction.x)
                    }
                    try {
                        down.consume()
                        update(down.position)
                        while (true) {
                            val pointer = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!pointer.pressed || pointer.isConsumed) break
                            update(pointer.position)
                            pointer.consume()
                        }
                    } finally {
                        release()
                    }
                }
            },
    ) {
        val r = size.minDimension / 2f
        val ink = Color.White
        val highlight = Color(0xFFFFDCA1)
        drawCircle(Brush.radialGradient(listOf(Color(0xA4102433), Color(0x83132636)), center, r), r)
        drawCircle(ink.copy(.32f), r - .75.dp.toPx(), style = Stroke(1.dp.toPx()))
        drawCircle(ink.copy(.14f), r * .56f, style = Stroke(.8.dp.toPx()))
        val intensity = listOf(-direction.y, direction.x, direction.y, -direction.x)
        repeat(4) { index ->
            rotate(90f * index, center) {
                val color = if (intensity[index] > .18f) highlight else ink.copy(.8f)
                val tip = center + Offset(0f, -.84f * r)
                for (sign in listOf(-1, 1)) {
                    drawLine(color, tip, tip + Offset(sign * .10f * r, .09f * r), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
        val knob = center + direction * (r * .64f)
        drawCircle(Color.Black.copy(.20f), r * .34f, knob + Offset(0f, 2.dp.toPx()))
        drawCircle(if (direction == Offset.Zero) Color(0xFFE6F1F0) else highlight, r * .32f, knob)
        drawCircle(ink.copy(.8f), r * .31f, knob, style = Stroke(1.dp.toPx()))
        drawCircle(Color(0x66425865), r * .07f, knob)
    }
}
