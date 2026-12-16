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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    var focusDay by remember { mutableIntStateOf(day) }
    val focus = remember(focusDay, days) {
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
    var touring by remember { mutableStateOf(false) }
    var cruising by remember { mutableStateOf<StreetCamera?>(null) }
    LaunchedEffect(touring, focus) {
        if (!touring) return@LaunchedEffect
        val first = withFrameNanos { it }
        val route = StreetRoute(camera, month, days.keys)
        while (touring) {
            val seconds = (withFrameNanos { it } - first) / 1_000_000_000f
            val next = route.at(seconds)
            cruising = next
            if (seconds >= route.duration) {
                camera = next
                touring = false
            }
        }
    }
    fun stopTour() {
        slide = false
        cruising?.let { camera = it }
        cruising = null
        touring = false
    }
    val anchorY = CalendarProjection.dayCenter(month, 1).y + .5f
    val roadY = (cruising ?: camera).y - anchorY
    val canSlide = kotlin.math.abs(roadY - kotlin.math.round(roadY)) < .001f
    var details by remember(day) { mutableStateOf(false) }
    var picked by remember(days) { mutableStateOf<StreetHit?>(null) }
    val layer = picked?.takeIf { it.day == day }?.layer
    var night by remember { mutableStateOf(false) }
    val light by animateFloatAsState(if (night) 1f else 0f, tween(650), label = "sunset")
    val glass = Color(0xD3192938)
    val accent = Color(0xFFFFDCA1)
    Dialog(onDismissRequest = { if (details) details = false else onDismiss() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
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
                    renderer.mesh = mesh
                    renderer.camera = (cruising ?: camera.copy(x = travel.value)).arriving(descent.value)
                    renderer.dusk = light
                    renderer.highlighted = layer
                    surface.requestRender()
                },
            )
            Box(Modifier.fillMaxSize().testTag("street-view")
                .semantics {
                    contentDescription = "街景"
                    stateDescription = "${camera.heading.toInt()}° · ${camera.elevation.toInt()}° · ${((cruising ?: camera).x * 100).toInt()}"
                }
                .pointerInput(scene) {
                    detectTapGestures { point ->
                        stopTour()
                        val surface = surfaceView ?: return@detectTapGestures
                        val u = point.x / size.width
                        val v = point.y / size.height
                        surface.queueEvent {
                            val hit = renderer.pick(u, v, scene)
                            surface.post {
                                if (surface.isAttachedToWindow) {
                                    picked = if (picked == hit) null else hit
                                    hit?.let { latestSelect(it.day) }
                                }
                            }
                        }
                    }
                }
                .pointerInput(start) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        stopTour()
                        camera = camera.look(-pan.x * 105f / size.width, pan.y * 115f / size.height, zoom)
                    }
                })
            Box(Modifier.fillMaxWidth().height(150.dp).background(
                Brush.verticalGradient(listOf(Color(0x6614283A), Color.Transparent))))
            Row(Modifier.statusBarsPadding().padding(14.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                StreetAction("返回", "street-exit", action = onDismiss)
                StreetAction(if (touring) "暂停" else "漫游", "street-tour") {
                    if (touring) stopTour() else {
                        slide = false
                        picked = null
                        cruising = null
                        touring = true
                    }
                }
                StreetAction(if (night) "日落" else "夜景", "street-light") { night = !night }
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (layer != null) Surface(
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("street-transaction").clickable { stopTour(); details = true },
                    shape = RoundedCornerShape(16.dp), color = glass, contentColor = Color.White,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(ledgerCategoryColor(layer.floor.category), CircleShape))
                        Text(layer.floor.category, style = MaterialTheme.typography.labelLarge)
                        Text("¥${AmountExpression.format(layer.floor.amountCents)}",
                            style = MaterialTheme.typography.titleMedium, color = accent)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StreetIcon("向左", Icons.AutoMirrored.Rounded.ArrowBack, "street-left", canSlide && (cruising ?: camera).x > -3.52f) { stopTour(); slide = true; camera = camera.move(-.35f) }
                    StreetIcon("定位到已选日期", Icons.Rounded.MyLocation, "street-reset") { stopTour(); picked = null; focusDay = day; camera = start }
                    StreetIcon("向右", Icons.AutoMirrored.Rounded.ArrowForward, "street-right", canSlide && (cruising ?: camera).x < 3.52f) { stopTour(); slide = true; camera = camera.move(.35f) }
                }
                Surface(color = glass, contentColor = Color.White, shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ stopTour(); picked = null; focusDay = day - 1; onSelect(day - 1) }, enabled = day > 1, modifier = Modifier.testTag("street-prev"),
                                colors = ButtonDefaults.textButtonColors(contentColor = accent, disabledContentColor = Color.White.copy(.3f))) { Text("前一天") }
                            Column(Modifier.weight(1f).testTag("street-summary").clickable(enabled = records.isNotEmpty()) {
                                stopTour()
                                details = true
                            }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("已选 · ${month.monthValue}月${day}日", style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFDCE6EF), modifier = Modifier.testTag("street-date"))
                                Text(if (records.isEmpty()) "无支出" else "¥${AmountExpression.format(records.sumOf { it.amountCents })}",
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton({ stopTour(); picked = null; focusDay = day + 1; onSelect(day + 1) }, enabled = day < month.lengthOfMonth(), modifier = Modifier.testTag("street-next"),
                                colors = ButtonDefaults.textButtonColors(contentColor = accent, disabledContentColor = Color.White.copy(.3f))) { Text("后一天") }
                        }
                        if (records.isNotEmpty()) Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            records.groupBy { it.category }.entries.sortedByDescending { it.value.size }.forEach { (name, group) ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.size(9.dp).background(ledgerCategoryColor(name), CircleShape))
                                    Text("$name ¥${AmountExpression.format(group.sumOf { it.amountCents })}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
            if (details) {
                StreetDetails(month, day, records, categoryNodes, layer?.floor?.transactionId,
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
    highlighted: String?, onClose: () -> Unit,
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
                    val selected = highlighted == floor.transactionId
                    Surface(color = Color.White.copy(if (selected) .16f else .055f),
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
