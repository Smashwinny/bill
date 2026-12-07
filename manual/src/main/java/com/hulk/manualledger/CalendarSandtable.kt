package com.hulk.manualledger

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.*

internal data class ScenePoint(val x: Float, val y: Float, val z: Float = 0f)
internal data class ProjectedPoint(val x: Float, val y: Float, val depth: Float)

internal class CalendarProjection(
    val width: Float,
    val height: Float,
    yaw: Float,
    pitch: Float,
    zoom: Float,
    private val panX: Float = 0f,
    private val panY: Float = 0f,
    private val verticalCenterFraction: Float = 0.58f,
    private val baseScaleBoost: Float = 1.0f,
) {
    private val yawRadians = Math.toRadians(yaw.toDouble())
    private val pitchRadians = Math.toRadians(pitch.toDouble())
    private val scale = min(width / 11.8f, height / 10.6f) * zoom * baseScaleBoost

    fun project(p: ScenePoint): ProjectedPoint {
        val x = p.x * cos(yawRadians) - p.y * sin(yawRadians)
        val y = p.x * sin(yawRadians) + p.y * cos(yawRadians)
        val depth = y * cos(pitchRadians) + p.z * sin(pitchRadians)
        val perspective = 22.0 / (22.0 - depth).coerceAtLeast(4.0)
        return ProjectedPoint(
            (width / 2 + panX + x * scale * perspective).toFloat(),
            (height * verticalCenterFraction + panY + (y * sin(pitchRadians) - p.z * cos(pitchRadians)) * scale * perspective).toFloat(),
            depth.toFloat(),
        )
    }

    companion object {
        const val MIN_ZOOM = 0.50f
        const val MAX_ZOOM = 2.60f
        const val MIN_PITCH = 16f
        const val MAX_PITCH = 84f

        fun dayCenter(month: YearMonth, day: Int): ScenePoint {
            val offset = month.atDay(1).dayOfWeek.value - 1
            val rows = (offset + month.lengthOfMonth() + 6) / 7
            val slot = offset + day - 1
            return ScenePoint(slot % 7 - 3f, slot / 7 - (rows - 1) / 2f)
        }

        fun contains(polygon: List<ProjectedPoint>, x: Float, y: Float): Boolean {
            var inside = false
            var j = polygon.lastIndex
            for (i in polygon.indices) {
                val a = polygon[i]; val b = polygon[j]
                if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) inside = !inside
                j = i
            }
            return inside
        }
    }
}

internal data class SandtableCameraState(
    val yaw: Float = CityCameraPreset.ISOMETRIC.yaw,
    val pitch: Float = CityCameraPreset.ISOMETRIC.pitch,
    val zoom: Float = CityCameraPreset.ISOMETRIC.zoom,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val preset: CityCameraPreset? = CityCameraPreset.ISOMETRIC,
) {
    fun withPreset(preset: CityCameraPreset): SandtableCameraState = SandtableCameraState(
        yaw = preset.yaw,
        pitch = preset.pitch,
        zoom = preset.zoom,
        panX = 0f,
        panY = 0f,
        preset = preset,
    )
}

@Composable
internal fun CalendarSandtable(
    month: YearMonth,
    days: Map<Int, List<CityFloor>>,
    onDay: (LocalDate) -> Unit,
    selectedDay: Int? = null,
) {
    var cameraState by remember { mutableStateOf(SandtableCameraState()) }
    var animateCamera by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }

    val today = LocalDate.now().takeIf { YearMonth.from(it) == month }?.dayOfMonth
    val activeDay = selectedDay ?: today
    val scene = remember(month, days, activeDay) { buildCityScene(month, days, activeDay) }
    val maxDayEntry = remember(days) { days.maxByOrNull { (_, floors) -> floors.sumOf { it.amountCents } } }
    val maxDailyCents = maxDayEntry?.value?.sumOf { it.amountCents } ?: 0L

    // Gentle rising growth animation when switching months.
    val growth = remember(month) { Animatable(0.18f) }
    LaunchedEffect(month) {
        growth.animateTo(1f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
    }

    // Subtle breathing window warmth & selected-day beacon shimmer.
    val shimmerTransition = rememberInfiniteTransition(label = "city-shimmer")
    val shimmer by shimmerTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "window-shimmer",
    )

    fun applyPreset(preset: CityCameraPreset) {
        animateCamera = true
        cameraState = cameraState.withPreset(preset)
    }

    fun resetCamera() {
        animateCamera = false
        cameraState = SandtableCameraState()
    }

    fun zoomBy(factor: Float) {
        animateCamera = true
        cameraState = cameraState.copy(
            zoom = (cameraState.zoom * factor).coerceIn(CalendarProjection.MIN_ZOOM, CalendarProjection.MAX_ZOOM),
            preset = null,
        )
    }

    Column(Modifier.fillMaxWidth()) {
        SandtableCanvasSurface(
            month = month,
            days = days,
            scene = scene,
            activeDay = activeDay,
            maxDailyCents = maxDailyCents,
            cameraState = cameraState,
            animateCamera = animateCamera,
            growth = growth.value,
            shimmer = shimmer,
            canvasHeight = 360.dp,
            isFullscreen = false,
            onCameraGesture = { updated ->
                animateCamera = false
                cameraState = updated
            },
            onDoubleTap = {
                applyPreset(
                    if (cameraState.preset == CityCameraPreset.PANORAMA) CityCameraPreset.ISOMETRIC
                    else CityCameraPreset.PANORAMA,
                )
            },
            onSelectDay = onDay,
            onReset = ::resetCamera,
            onToggleFullscreen = { fullscreen = true },
        )

        // Compact camera preset & zoom bar outside the canvas so it never obscures tiles or buildings.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CityCameraPreset.entries.forEach { preset ->
                    CompactPresetPill(
                        label = preset.label,
                        selected = cameraState.preset == preset,
                        modifier = Modifier.testTag("city-preset-${preset.name.lowercase()}"),
                        onClick = { applyPreset(preset) },
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 6.dp),
            ) {
                SmallZoomChip("−", "缩小", Modifier.testTag("city-zoom-out")) { zoomBy(0.84f) }
                SmallZoomChip("+", "放大", Modifier.testTag("city-zoom-in")) { zoomBy(1.19f) }
            }
        }
    }

    if (fullscreen) {
        FullscreenCityDialog(
            month = month,
            days = days,
            scene = scene,
            activeDay = activeDay,
            maxDailyCents = maxDailyCents,
            cameraState = cameraState,
            animateCamera = animateCamera,
            growth = growth.value,
            shimmer = shimmer,
            onCameraGesture = { updated ->
                animateCamera = false
                cameraState = updated
            },
            onApplyPreset = ::applyPreset,
            onZoomBy = ::zoomBy,
            onReset = ::resetCamera,
            onSelectDay = onDay,
            onDismiss = { fullscreen = false },
        )
    }
}

@Composable
private fun CompactPresetPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(
            0.5.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SmallZoomChip(
    symbol: String,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .size(30.dp)
            .semantics { contentDescription = description }
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SandtableCanvasSurface(
    month: YearMonth,
    days: Map<Int, List<CityFloor>>,
    scene: CityScene,
    activeDay: Int?,
    maxDailyCents: Long,
    cameraState: SandtableCameraState,
    animateCamera: Boolean,
    growth: Float,
    shimmer: Float,
    canvasHeight: Dp?,
    isFullscreen: Boolean,
    onCameraGesture: (SandtableCameraState) -> Unit,
    onDoubleTap: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onReset: () -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val hitFaces = remember { java.util.concurrent.atomic.AtomicReference<List<Pair<List<ProjectedPoint>, Int>>>(emptyList()) }
    val latestOnDay by rememberUpdatedState(onSelectDay)
    val latestCamera by rememberUpdatedState(cameraState)
    val latestOnGesture by rememberUpdatedState(onCameraGesture)
    val latestOnDoubleTap by rememberUpdatedState(onDoubleTap)

    val displayYaw by animateFloatAsState(
        targetValue = cameraState.yaw,
        animationSpec = if (animateCamera) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "cam-yaw",
    )
    val displayPitch by animateFloatAsState(
        targetValue = cameraState.pitch,
        animationSpec = if (animateCamera) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "cam-pitch",
    )
    val displayZoom by animateFloatAsState(
        targetValue = cameraState.zoom,
        animationSpec = if (animateCamera) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "cam-zoom",
    )
    val displayPanX by animateFloatAsState(
        targetValue = cameraState.panX,
        animationSpec = if (animateCamera) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "cam-panx",
    )
    val displayPanY by animateFloatAsState(
        targetValue = cameraState.panY,
        animationSpec = if (animateCamera) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "cam-pany",
    )

    val primary = MaterialTheme.colorScheme.primary
    val weeks = (month.atDay(1).dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7
    val selectedFloors = activeDay?.let { days[it] }.orEmpty()
    val selectedTotal = selectedFloors.sumOf { it.amountCents }

    val boxModifier = if (canvasHeight != null) {
        Modifier.fillMaxWidth().height(canvasHeight)
    } else {
        Modifier.fillMaxSize()
    }

    Box(
        modifier = boxModifier
            .clip(RoundedCornerShape(if (isFullscreen) 0.dp else 18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFEAF2EF), Color(0xFFF5F6EE), Color(0xFFDEE7DC)),
                ),
            ),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isFullscreen) Modifier.testTag("calendar-sandtable") else Modifier.testTag("fullscreen-sandtable-canvas"))
                .semantics {
                    contentDescription = "$month 消费日历"
                    stateDescription = "旋转 ${cameraState.yaw.toInt()} 度，俯角 ${cameraState.pitch.toInt()} 度"
                    customActions = (1..month.lengthOfMonth()).map { day ->
                        val records = days[day].orEmpty()
                        CustomAccessibilityAction(
                            "${day}日，${records.size} 笔，支出 ${AmountExpression.format(records.sumOf { it.amountCents })} 元，查看当天分类",
                        ) {
                            latestOnDay(month.atDay(day))
                            true
                        }
                    }
                }
                .pointerInput(month) {
                    detectTapGestures(
                        onTap = { p ->
                            hitFaces.get()
                                .lastOrNull { CalendarProjection.contains(it.first, p.x, p.y) }
                                ?.second
                                ?.let { latestOnDay(month.atDay(it)) }
                        },
                        onDoubleTap = { latestOnDoubleTap() },
                    )
                }
                .pointerInput(month) {
                    // Clean gesture separation: 1-finger drag rotates yaw/pitch without parent LazyColumn stealing vertical drags;
                    // 2-finger pinch simultaneously zooms and pans across the skyline.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.filter { it.pressed }
                            if (activePointers.isEmpty()) break
                            val pan = event.calculatePan()
                            val zoomChange = event.calculateZoom()
                            val centroidSize = event.calculateCentroidSize(useCurrent = false)
                            val moved = pan.getDistance() > 0.5f || abs(zoomChange - 1f) > 0.005f
                            if (moved) {
                                val cur = latestCamera
                                val maxPanX = size.width * 0.45f
                                val maxPanY = size.height * 0.38f
                                val updated = if (activePointers.size >= 2 && centroidSize > 0f) {
                                    cur.copy(
                                        zoom = (cur.zoom * zoomChange).coerceIn(CalendarProjection.MIN_ZOOM, CalendarProjection.MAX_ZOOM),
                                        panX = (cur.panX + pan.x).coerceIn(-maxPanX, maxPanX),
                                        panY = (cur.panY + pan.y).coerceIn(-maxPanY, maxPanY),
                                        preset = null,
                                    )
                                } else {
                                    cur.copy(
                                        yaw = ((cur.yaw + pan.x / size.width * 180f) % 360f),
                                        pitch = (cur.pitch - pan.y / size.height * 105f).coerceIn(CalendarProjection.MIN_PITCH, CalendarProjection.MAX_PITCH),
                                        preset = null,
                                    )
                                }
                                latestOnGesture(updated)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            val camera = CalendarProjection(
                width = size.width,
                height = size.height,
                yaw = displayYaw,
                pitch = displayPitch,
                zoom = displayZoom,
                panX = displayPanX,
                panY = displayPanY,
                verticalCenterFraction = if (isFullscreen) 0.48f else 0.58f,
                baseScaleBoost = if (isFullscreen) 1.38f else 1.0f,
            )

            // Soft sunlit atmosphere glow in the upper-right sky
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF8DF).copy(alpha = 0.65f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.14f),
                    radius = size.width * 0.42f,
                ),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.82f, size.height * 0.14f),
            )

            // Tabletop drop shadow
            val shadowCenterY = size.height * (if (isFullscreen) 0.60f else 0.76f) + displayPanY * 0.6f
            drawOval(
                Brush.radialGradient(
                    listOf(Color(0xFF56705D).copy(alpha = .24f), Color.Transparent),
                    center = Offset(size.width * .5f + displayPanX * 0.6f, shadowCenterY),
                    radius = size.width * .46f,
                ),
                Offset(size.width * .04f + displayPanX * 0.6f, shadowCenterY - size.height * 0.10f),
                Size(size.width * .92f, size.height * .20f),
            )

            fun path(points: List<ProjectedPoint>) = Path().apply {
                moveTo(points[0].x, points[0].y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }

            fun scalePoint(p: ScenePoint): ScenePoint =
                if (growth >= 0.999f || p.z <= CityCalendarModel.GROUND_Z) p
                else p.copy(z = CityCalendarModel.GROUND_Z + (p.z - CityCalendarModel.GROUND_Z) * growth)

            fun projectFace(face: CityFace, applyGrowth: Boolean): Triple<CityFace, List<ProjectedPoint>, Float> {
                val points = face.corners.map { camera.project(if (applyGrowth) scalePoint(it) else it) }
                val avgDepth = points.sumOf { it.depth.toDouble() }.toFloat() / points.size
                return Triple(face, points, avgDepth)
            }

            val groundProjected = scene.ground.map { projectFace(it, applyGrowth = false) }
            val shadowsProjected = scene.shadows.map { projectFace(it, applyGrowth = false) }
            val buildingsProjected = scene.buildings.map { projectFace(it, applyGrowth = true) }.sortedBy { it.third }

            // 1. Ground tabletop, streets, plots & animated selection ring
            groundProjected.forEach { (face, points) ->
                val fill = if (face.kind == CityFaceKind.SELECTED_RING) {
                    lerp(primary, Color(0xFFE5A446), 0.35f + 0.30f * shimmer).copy(alpha = 0.72f + 0.25f * shimmer)
                } else {
                    face.color
                }
                drawPath(path(points), fill)
            }

            // 2. Soft cast ground shadows beneath buildings
            shadowsProjected.forEach { (face, points) ->
                drawPath(path(points), face.color.copy(alpha = face.color.alpha * growth))
            }

            // 3. Date numbers printed crisply on the tile plane below the buildings
            val labels = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 78f
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }
            (1..month.lengthOfMonth()).forEach { day ->
                val anchor = CityCalendarModel.marker(month, day)
                val corners = listOf(
                    anchor.copy(x = anchor.x - .14f, y = anchor.y - .12f),
                    anchor.copy(x = anchor.x + .14f, y = anchor.y - .12f),
                    anchor.copy(x = anchor.x + .14f, y = anchor.y + .12f),
                    anchor.copy(x = anchor.x - .14f, y = anchor.y + .12f),
                ).map(camera::project)
                val matrix = android.graphics.Matrix()
                matrix.setPolyToPoly(
                    floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f), 0,
                    corners.flatMap { listOf(it.x, it.y) }.toFloatArray(), 0, 4,
                )
                labels.color = (if (day == activeDay) primary else Color(0xFF314740)).toArgb()
                drawContext.canvas.nativeCanvas.apply {
                    save()
                    concat(matrix)
                    drawText(day.toString(), 50f, 50f - (labels.ascent() + labels.descent()) / 2, labels)
                    restore()
                }
            }

            // 4. Buildings with architectural shading, glowing windows, and crisp ink edge strokes
            val edgeStrokeWidth = 0.75.dp.toPx()
            buildingsProjected.forEach { (face, points) ->
                val p = path(points)
                val fillColor = when (face.kind) {
                    CityFaceKind.WINDOW -> lerp(face.color, Color(0xFFFFF5CE), 0.14f * shimmer)
                    else -> face.color
                }
                drawPath(p, fillColor)
                face.stroke?.let { strokeColor ->
                    drawPath(p, strokeColor, style = Stroke(width = edgeStrokeWidth))
                }
            }

            // 5. Floating selection beacon above the selected day so it is always easy to spot
            if (activeDay != null && activeDay in 1..month.lengthOfMonth()) {
                val center = CalendarProjection.dayCenter(month, activeDay)
                val dayHeight = if (maxDailyCents > 0L) {
                    CityCalendarModel.height(selectedTotal.toDouble(), maxDailyCents.toDouble()) * growth
                } else 0f
                val bob = 0.05f * shimmer
                val beaconBase = camera.project(
                    ScenePoint(center.x, center.y - 0.07f, CityCalendarModel.GROUND_Z + dayHeight + 0.16f + bob),
                )
                val r = 4.5.dp.toPx()
                val diamond = Path().apply {
                    moveTo(beaconBase.x, beaconBase.y - r * 1.3f)
                    lineTo(beaconBase.x + r, beaconBase.y)
                    lineTo(beaconBase.x, beaconBase.y + r * 1.3f)
                    lineTo(beaconBase.x - r, beaconBase.y)
                    close()
                }
                drawPath(diamond, primary.copy(alpha = 0.90f))
                drawPath(diamond, Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.dp.toPx()))
            }

            // 6. Weekday headers positioned cleanly just outside the front plinth edge (+Y) so tall row-0 towers never overlap them
            labels.textSize = 9.5.sp.toPx()
            labels.color = Color(0xFF425950).toArgb()
            listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { i, text ->
                val p = camera.project(ScenePoint(i - 3f, weeks / 2f + .44f, 0f))
                drawContext.canvas.nativeCanvas.drawText(text, p.x, p.y, labels)
            }

            val hits = (groundProjected + buildingsProjected).mapNotNull { (face, points) ->
                face.day?.let { points to it }
            }
            hitFaces.set(hits)
        }

        // Single non-overlapping top HUD row: compact day/peak readout on left, Fullscreen + Reset on right
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 6.dp),
                ) {
                    Column(Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) {
                        Text(
                            text = if (activeDay != null) {
                                "${month.monthValue}月${activeDay}日 · ${selectedFloors.size}笔 · ¥${AmountExpression.format(selectedTotal)}"
                            } else {
                                "${month.monthValue}月消费天际线"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (maxDailyCents > 0L) {
                            Text(
                                text = "峰值 ¥${AmountExpression.format(maxDailyCents)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        modifier = Modifier
                            .testTag("fullscreen-sandtable")
                            .clickable(onClick = onToggleFullscreen),
                    ) {
                        Text(
                            "全屏",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .testTag("reset-sandtable")
                            .clickable(onClick = onReset),
                    ) {
                        Text(
                            "复位",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenCityDialog(
    month: YearMonth,
    days: Map<Int, List<CityFloor>>,
    scene: CityScene,
    activeDay: Int?,
    maxDailyCents: Long,
    cameraState: SandtableCameraState,
    animateCamera: Boolean,
    growth: Float,
    shimmer: Float,
    onCameraGesture: (SandtableCameraState) -> Unit,
    onApplyPreset: (CityCameraPreset) -> Unit,
    onZoomBy: (Float) -> Unit,
    onReset: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val monthTotal = remember(days) { days.values.sumOf { floors -> floors.sumOf { it.amountCents } } }
    val selectedFloors = activeDay?.let { days[it] }.orEmpty()
    val selectedTotal = selectedFloors.sumOf { it.amountCents }
    val topCategories = remember(selectedFloors) {
        selectedFloors.groupBy { it.category }
            .entries
            .sortedByDescending { (_, list) -> list.sumOf { it.amountCents } }
            .take(4)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("fullscreen-city-dialog"),
            color = Color(0xFFEAF2EF),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Full-bleed interactive 3D city canvas
                SandtableCanvasSurface(
                    month = month,
                    days = days,
                    scene = scene,
                    activeDay = activeDay,
                    maxDailyCents = maxDailyCents,
                    cameraState = cameraState,
                    animateCamera = animateCamera,
                    growth = growth,
                    shimmer = shimmer,
                    canvasHeight = null,
                    isFullscreen = true,
                    onCameraGesture = onCameraGesture,
                    onDoubleTap = {
                        onApplyPreset(
                            if (cameraState.preset == CityCameraPreset.PANORAMA) CityCameraPreset.ISOMETRIC
                            else CityCameraPreset.PANORAMA,
                        )
                    },
                    onSelectDay = onSelectDay,
                    onReset = onReset,
                    onToggleFullscreen = onDismiss,
                )

                // Top floating bar
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${month.year}年${month.monthValue}月 · 消费天际线",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "本月总支出 ¥${AmountExpression.format(monthTotal)} · 峰值 ¥${AmountExpression.format(maxDailyCents)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("exit-fullscreen-sandtable"),
                        ) {
                            Text("退出全屏", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Bottom floating control dock: camera presets + selected day card
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Camera preset & zoom strip (compact pills so all 4 presets + −/+ + 复位 fit without clipping)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CityCameraPreset.entries.forEach { preset ->
                                    CompactPresetPill(
                                        label = preset.label,
                                        selected = cameraState.preset == preset,
                                        onClick = { onApplyPreset(preset) },
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 6.dp),
                            ) {
                                SmallZoomChip("−", "缩小") { onZoomBy(0.84f) }
                                SmallZoomChip("+", "放大") { onZoomBy(1.19f) }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.clickable(onClick = onReset),
                                ) {
                                    Text(
                                        "复位",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Selected day detail card
                    if (activeDay != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${month.monthValue}月${activeDay}日 · ${selectedFloors.size} 笔支出",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            if (selectedFloors.isEmpty()) "当天没有支出"
                                            else "合计 ¥${AmountExpression.format(selectedTotal)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onSelectDay(month.atDay(activeDay))
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text("查看当天", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (topCategories.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp)
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        topCategories.forEach { (cat, list) ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = ledgerCategoryColor(cat).copy(alpha = 0.14f),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .size(7.dp)
                                                            .background(ledgerCategoryColor(cat), CircleShape),
                                                    )
                                                    Text(
                                                        "$cat ¥${AmountExpression.format(list.sumOf { it.amountCents })}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
