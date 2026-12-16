package com.hulk.manualledger

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth

internal fun streetDestinationCamera(
    month: YearMonth, days: Map<Int, List<CityFloor>>, target: Int,
): StreetCamera {
    val maximum = days.values.maxOfOrNull(CityCalendarModel::total) ?: 0.0
    val height = CityCalendarModel.height(CityCalendarModel.total(days[target].orEmpty()), maximum)
    return StreetCamera.forDay(month, target, height)
}

@Composable
internal fun StreetDestination(
    month: YearMonth, days: Map<Int, List<CityFloor>>, camera: StreetCamera, day: Int,
    onCancel: () -> Unit, onGo: (Int) -> Unit,
) {
    // Previewing a destination must not change the date or transaction under inspection.
    var target by remember(month, day) { mutableIntStateOf(day) }
    val records = days[target].orEmpty()
    val points = remember(month, days, camera, target) {
        StreetJourney(month, camera, streetDestinationCamera(month, days, target)).points
    }
    val accent = Color(0xFFFFDCA1)
    val muted = Color(0xFFBCD1DA)
    val latestCancel by rememberUpdatedState(onCancel)
    Box(Modifier.fillMaxSize().testTag("street-destination"), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().background(Color(0xAB07141F))
            .pointerInput(Unit) { detectTapGestures { latestCancel() } })
        Surface(
            modifier = Modifier.safeDrawingPadding().padding(12.dp).widthIn(max = 480.dp)
                .fillMaxWidth().semantics { paneTitle = "选择目的地" },
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF142738),
            contentColor = Color.White,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${month.year}年${month.monthValue}月", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Rounded.Navigation, null, Modifier.size(15.dp))
                    Text("位置", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.padding(start = 12.dp).size(11.dp).background(accent, RoundedCornerShape(3.dp)))
                    Text("目标", Modifier.padding(start = 4.dp), color = accent,
                        style = MaterialTheme.typography.labelMedium)
                }
                StreetAtlas(month, days, camera, day, target, points, { target = it }, Modifier.fillMaxWidth())
                Column(Modifier.fillMaxWidth().testTag("street-preview")
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 6.dp)) {
                    Text("${month.monthValue}月${target}日", color = accent,
                        style = MaterialTheme.typography.titleMedium)
                    Text(if (records.isEmpty()) "无支出" else
                        "${records.size} 笔支出 · ¥${AmountExpression.format(records.sumOf { it.amountCents })}",
                        style = MaterialTheme.typography.bodyMedium, color = muted)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onCancel, modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .testTag("street-cancel-map")) {
                        Text("取消", color = muted)
                    }
                    Button(onClick = { onGo(target) }, modifier = Modifier.weight(1.4f).heightIn(min = 48.dp)
                        .testTag("street-go"), colors = ButtonDefaults.buttonColors(
                            containerColor = accent, contentColor = Color(0xFF142738))) {
                        Text("前往")
                    }
                }
            }
        }
    }
}
