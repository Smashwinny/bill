package com.hulk.manualledger

import android.opengl.GLSurfaceView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.YearMonth

@Composable
internal fun CityWalk(
    month: YearMonth, days: Map<Int, List<CityFloor>>, scene: CityScene, day: Int,
    categoryNodes: List<LedgerCategoryEntity>, onSelect: (Int) -> Unit, onDismiss: () -> Unit,
) {
    val maximum = remember(days) { days.values.maxOfOrNull(CityCalendarModel::total) ?: 0.0 }
    val records = days[day].orEmpty()
    val start = remember(month, day, days) {
        StreetCamera.forDay(month, day, CityCalendarModel.height(CityCalendarModel.total(records), maximum))
    }
    var focusDay by remember(month, days) { mutableIntStateOf(day) }
    val focus = remember(month, focusDay, days) {
        StreetCamera.forDay(month, focusDay, CityCalendarModel.height(CityCalendarModel.total(days[focusDay].orEmpty()), maximum))
    }
    var camera by remember(focus) { mutableStateOf(focus) }
    var slide by remember { mutableStateOf(false) }
    val travel = key(focus) { animateFloatAsState(camera.x, tween(if (slide) 320 else 0), label = "street-travel") }
    val descent = remember { Animatable(0f) }
    var surfaceView by remember { mutableStateOf<GLSurfaceView?>(null) }
    val latestSelect by rememberUpdatedState(onSelect)
    LaunchedEffect(surfaceView) {
        if (surfaceView != null) descent.animateTo(1f, tween(1550))
    }
    val mesh = remember(scene) { StreetMesh(scene) }
    val renderer = remember { StreetRenderer(mesh, start) }
    val picks = remember { StreetPickGate() }
    fun invalidatePick() = picks.invalidate()
    DisposableEffect(scene, day, surfaceView) {
        onDispose { invalidatePick() }
    }
    var touring by remember(month, days) { mutableStateOf(false) }
    var cruising by remember(month, days) { mutableStateOf<StreetCamera?>(null) }
    var playback by remember(month, days) { mutableStateOf<StreetPlayback?>(null) }
    var previewDay by remember(month, days) { mutableIntStateOf(day) }
    var atlas by remember(month, days) { mutableStateOf(false) }
    var trip by remember(month, days) { mutableStateOf<StreetTrip?>(null) }
    var resumePoint by remember(month, days) { mutableStateOf<StreetCamera?>(null) }
    fun cancelTrip() {
        trip?.let { camera = it.origin }
        trip = null
    }
    val grid = remember(month) { StreetGrid(month) }
    var stick by remember(month, days) { mutableStateOf(Offset.Zero) }
    var look by remember(month, days) { mutableStateOf(StreetLook()) }
    val visible = cruising?.let(look::apply) ?: camera
    fun pauseTour() {
        invalidatePick()
        slide = false
        cruising?.let {
            camera = look.apply(it)
            resumePoint = camera
        }
        cruising = null
        playback?.pause()
        touring = false
    }
    fun stopMotion() {
        pauseTour()
        stick = Offset.Zero
    }
    fun stopTour() {
        stopMotion()
        playback = null
        resumePoint = null
        look = StreetLook()
    }
    var foreground by remember { mutableStateOf(false) }
    LaunchedEffect(touring, playback, foreground) {
        val active = playback ?: return@LaunchedEffect
        while (foreground && touring && playback === active) {
            val now = withFrameNanos { it }
            if (!foreground || !touring || playback !== active) break
            cruising = active.frame(now)
            if (active.finished) stopTour()
        }
    }
    val walking = stick != Offset.Zero
    LaunchedEffect(walking, grid, focus, foreground) {
        if (!foreground || !walking) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (foreground && stick != Offset.Zero) {
            val now = withFrameNanos { it }
            if (!foreground || stick == Offset.Zero) break
            camera = grid.step(camera, stick.y, stick.x, (now - previous) / 1_000_000_000f)
            previous = now
        }
    }
    val anchorY = CalendarProjection.dayCenter(month, 1).y + .5f
    val roadY = (cruising ?: camera).y - anchorY
    val canSlide = visible.y == anchorY + kotlin.math.round(roadY)
    var details by remember(day) { mutableStateOf(false) }
    var picked by remember(days) { mutableStateOf<StreetHit?>(null) }
    LaunchedEffect(trip, foreground) {
        val current = trip ?: return@LaunchedEffect
        while (foreground && trip === current) {
            val now = withFrameNanos { it }
            if (!foreground || trip !== current) break
            camera = current.clock.frame(now)
            if (current.clock.finished) {
                trip = null
                camera = current.destination
                val target = current.targetDay
                if (target == null) {
                    touring = true
                } else {
                    picked = null
                    focusDay = target
                    latestSelect(target)
                }
            }
        }
    }
    val layer = picked?.takeIf { it.day == day }?.layer
    var night by remember { mutableStateOf(false) }
    val light by animateFloatAsState(if (night) 1f else 0f, tween(650), label = "sunset")
    val glass = Color(0xD3192938)
    val accent = Color(0xFFFFDCA1)
    CityDialog(onDismissRequest = {
        invalidatePick()
        when {
            atlas -> atlas = false
            trip != null -> cancelTrip()
            details -> details = false
            else -> onDismiss()
        }
    }) {
        Box(Modifier.fillMaxSize().background(Color(0xFF253C50)).testTag("city-walk")) {
            AndroidView(
                factory = { context ->
                    GLSurfaceView(context).apply {
                        surfaceView = this
                        setEGLContextClientVersion(2)
                        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                        setRenderer(renderer)
                        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { surface ->
                    renderer.input = StreetFrame(
                        mesh, (if (slide) camera.copy(x = travel.value) else visible).arriving(descent.value),
                        light, layer, day,
                    )
                    surface.requestRender()
                },
            )
            Box(Modifier.fillMaxSize().testTag("street-view")
                .semantics {
                    contentDescription = "街景"
                    stateDescription = "${visible.heading.toInt()}° · ${visible.elevation.toInt()}° · ${(visible.x * 100).toInt()},${(visible.y * 100).toInt()}"
                }
                .pointerInput(scene, focus, day) {
                    var pressedFrame: StreetPickFrame? = null
                    fun pick(point: Offset, navigate: Boolean) {
                        if (trip != null || stick != Offset.Zero) return
                        if (touring && !navigate) {
                            pauseTour()
                            return
                        }
                        val frame = pressedFrame ?: return
                        val surface = surfaceView ?: return
                        if (frame.scene !== mesh.scene) return
                        val ticket = picks.begin()
                        val u = point.x / size.width
                        val v = point.y / size.height
                        surface.queueEvent {
                            val hit = frame.pick(u, v)
                            surface.post {
                                if (surface.isAttachedToWindow && surfaceView === surface && picks.isCurrent(ticket)) {
                                    if (navigate && hit != null) {
                                        stopMotion()
                                        previewDay = hit.day
                                        atlas = true
                                    } else if (!navigate) {
                                        picked = if (picked == hit) null else hit
                                        hit?.let { latestSelect(it.day) }
                                    }
                                }
                            }
                        }
                    }
                    detectTapGestures(
                        onPress = { pressedFrame = renderer.drawn },
                        onLongPress = { pick(it, true) },
                        onTap = { pick(it, false) },
                    )
                }
                .pointerInput(start, focus, days) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        invalidatePick()
                        if (trip != null) return@detectTransformGestures
                        val yaw = -pan.x * 105f / size.width
                        val pitch = pan.y * 115f / size.height
                        if (touring) look = look.look(yaw, pitch, zoom)
                        else camera = camera.look(yaw, pitch, zoom)
                    }
                })
            val controls by animateFloatAsState(if (touring || walking || trip != null) 0f else 1f, tween(290), label = "street-controls")
            if (controls > 0f && trip == null) Box(Modifier.fillMaxWidth().height(150.dp).alpha(controls).background(
                Brush.verticalGradient(listOf(Color(0x6614283A), Color.Transparent))))
            if (controls > 0f && trip == null) Row(Modifier.alpha(controls).statusBarsPadding().padding(14.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                StreetAction("返回", "street-exit", action = { invalidatePick(); onDismiss() })
                StreetAction(if (touring) "暂停" else if (playback != null) "继续" else "漫游", "street-tour") {
                    if (touring) pauseTour() else {
                        invalidatePick()
                        slide = false
                        picked = null
                        stick = Offset.Zero
                        if (playback == null) playback = StreetPlayback(StreetRoute(camera, month, days.keys))
                        val resume = resumePoint
                        if (resume != null && resume != camera) trip = StreetTrip(month, camera, resume, null)
                        else touring = true
                    }
                }
                StreetAction(if (night) "日落" else "夜景", "street-light") { night = !night }
            }
            if (controls > 0f && trip == null) Column(Modifier.align(Alignment.BottomCenter).alpha(controls).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fun selectDate(target: Int) {
                    stopMotion()
                    picked = null
                    focusDay = target
                    onSelect(target)
                }
                val nearby = remember(days, day) { nearestExpenseDay(days, day) }
                if (layer != null) Surface(
                    modifier = Modifier.align(Alignment.End).padding(start = 110.dp).testTag("street-transaction").clickable { pauseTour(); details = true },
                    shape = RoundedCornerShape(16.dp), color = glass, contentColor = Color.White,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(ledgerCategoryColor(layer.floor.category), CircleShape))
                        Text(layer.floor.category, Modifier.weight(1f, fill = false), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        Text("¥${AmountExpression.format(layer.floor.amountCents)}",
                            style = MaterialTheme.typography.titleMedium, color = accent)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                    StreetIcon("向左", Icons.AutoMirrored.Rounded.ArrowBack, "street-left", canSlide && (cruising ?: camera).x > -3.52f) { stopMotion(); slide = true; camera = camera.move(-.35f) }
                    StreetIcon("定位到已选日期", Icons.Rounded.MyLocation, "street-reset") { stopMotion(); picked = null; focusDay = day; camera = start }
                    StreetIcon("向右", Icons.AutoMirrored.Rounded.ArrowForward, "street-right", canSlide && (cruising ?: camera).x < 3.52f) { stopMotion(); slide = true; camera = camera.move(.35f) }
                }
                Surface(color = glass, contentColor = Color.White, shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ selectDate(day - 1) }, enabled = day > 1, modifier = Modifier.testTag("street-prev"),
                                colors = ButtonDefaults.textButtonColors(contentColor = accent, disabledContentColor = Color.White.copy(.3f))) { Text("前一天") }
                            Column(Modifier.weight(1f).heightIn(min = 48.dp).testTag("street-summary").clickable(
                                enabled = records.isNotEmpty() || nearby != null,
                                onClickLabel = if (nearby != null) "前往${nearby}日" else "查看支出明细",
                            ) {
                                if (nearby != null) selectDate(nearby) else {
                                    pauseTour()
                                    details = true
                                }
                            }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("已选 · ${month.monthValue}月${day}日", style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFDCE6EF), modifier = Modifier.testTag("street-date"))
                                Text(if (records.isEmpty()) "无支出" else "¥${AmountExpression.format(records.sumOf { it.amountCents })}",
                                    style = if (nearby == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold)
                                if (nearby != null) {
                                    Text("最近支出 · ${nearby}日", style = MaterialTheme.typography.labelMedium, color = accent)
                                }
                            }
                            TextButton({ selectDate(day + 1) }, enabled = day < month.lengthOfMonth(), modifier = Modifier.testTag("street-next"),
                                colors = ButtonDefaults.textButtonColors(contentColor = accent, disabledContentColor = Color.White.copy(.3f))) { Text("后一天") }
                        }
                        if (records.isNotEmpty()) StreetLegend(records, layer?.floor?.category) {
                            pauseTour()
                            details = true
                        }
                    }
                }
            }
            if (!details && !atlas && trip == null) StreetStick(
                Modifier.align(Alignment.BottomStart).navigationBarsPadding()
                    .padding(start = 20.dp, bottom = 145.dp)
            ) { forward, right ->
                if (forward != 0f || right != 0f) {
                    pauseTour()
                    picked = null
                }
                stick = Offset(right, forward)
            }
            if (!details && !atlas && !touring) StreetMap(
                month, days, visible, day,
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 72.dp, end = 16.dp),
                target = if (trip == null) day else trip?.targetDay, points = trip?.points.orEmpty(),
            ) {
                if (trip == null) {
                    stopMotion()
                    previewDay = day
                    atlas = true
                }
            }
            trip?.let { active ->
                Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(26.dp)
                    .background(glass, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(active.targetDay?.let { "前往 ${it} 日" } ?: "返回漫游路线", color = Color.White)
                    TextButton(onClick = ::cancelTrip, modifier = Modifier.testTag("street-cancel-trip")) {
                        Text("取消", color = accent)
                    }
                }
            }
            if (atlas) StreetDestination(month, days, camera, day, initialTarget = previewDay, onCancel = { atlas = false }) { target ->
                atlas = false
                trip = StreetTrip(month, camera, streetDestinationCamera(month, days, target), target)
            }
            StreetImmersion(touring || walking, surfaceView, onForeground = { resumed ->
                foreground = resumed
                if (!resumed) {
                    invalidatePick()
                    trip?.clock?.pause()
                    stick = Offset.Zero
                    if (touring) pauseTour()
                }
            }) {
                stick = Offset.Zero
                pauseTour()
            }
            if (details) {
                StreetDetails(month, day, records, categoryNodes, layer?.floor?.transactionId,
                    onPick = { id ->
                        streetTransaction(day, records, maximum, id)?.let { hit ->
                            stopMotion()
                            focusDay = day
                            camera = start
                            picked = hit
                            details = false
                        }
                    },
                    onClose = { details = false })
            }
        }
    }
}

@Composable
private fun StreetAction(label: String, tag: String, enabled: Boolean = true, action: () -> Unit) {
    FilledTonalButton(onClick = action, enabled = enabled, modifier = Modifier.testTag(tag),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xD3192938),
            contentColor = Color.White, disabledContainerColor = Color(0x77192938), disabledContentColor = Color(0x99FFFFFF))) {
        Text(label)
    }
}

@Composable
private fun StreetIcon(label: String, image: ImageVector, tag: String, enabled: Boolean = true, action: () -> Unit) {
    IconButton(onClick = action, enabled = enabled,
        modifier = Modifier.testTag(tag).background(Color(0xB6192938), CircleShape)) {
        Icon(image, label, tint = Color.White.copy(alpha = if (enabled) 1f else .35f))
    }
}

@Composable
private fun BoxScope.StreetDetails(
    month: YearMonth, day: Int, floors: List<CityFloor>, categories: List<LedgerCategoryEntity>,
    highlighted: String?, onPick: (String) -> Unit, onClose: () -> Unit,
) {
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.32f)).clickable(onClick = onClose))
    Surface(
        color = Color(0xF4142433), contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.57f)
            .testTag("street-details"),
    ) {
        Column(Modifier.navigationBarsPadding().padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${month.year}年${month.monthValue}月${day}日 · 支出", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onClose, modifier = Modifier.testTag("street-close-details")) {
                    Text("收起", color = Color(0xFFFFDCA1))
                }
            }
            val state = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = floors.indexOfFirst { it.transactionId == highlighted }.coerceAtLeast(0))
            LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(floors, key = { it.transactionId }) { floor ->
                    val row = floor.record
                    val path = row?.let { CategoryTree.path(it.categoryId, categories).ifBlank { it.category } } ?: floor.category
                    val isSelected = highlighted == floor.transactionId
                    Surface(color = Color.White.copy(if (isSelected) .16f else .055f),
                        modifier = Modifier.testTag("street-floor-${floor.transactionId}")
                            .semantics { selected = isSelected }
                            .clickable(onClickLabel = "定位楼层") { onPick(floor.transactionId) },
                        contentColor = Color.White, shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(10.dp).background(ledgerCategoryColor(floor.category), CircleShape))
                                Text(path, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("¥${AmountExpression.format(floor.amountCents)}", fontWeight = FontWeight.SemiBold)
                            }
                            if (row != null) {
                                val original = if (row.originalCurrency != null && row.originalAmount != null)
                                    " · ${row.originalCurrency} ${row.originalAmount}" else ""
                                Text(clock.format(Instant.ofEpochMilli(row.occurredAtMs)) + original,
                                    style = MaterialTheme.typography.labelMedium, color = Color(0xFFC6D7E0))
                                row.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        }
    }
}
