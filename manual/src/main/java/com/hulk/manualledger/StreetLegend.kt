package com.hulk.manualledger

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private data class StreetCategory(val name: String, val amount: String)

@Composable
internal fun StreetLegend(records: List<CityFloor>, selected: String?, onOpen: () -> Unit) {
    if (records.isEmpty()) return
    val entries = remember(records) {
        records.groupBy { it.category }.entries.sortedByDescending { it.value.size }.map { (name, rows) ->
            StreetCategory(name, "¥" + AmountExpression.format(rows.sumOf { it.amountCents }))
        }
    }
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(MaterialTheme.typography.labelMedium)
    val accent = Color(0xFFFFDCA1)
    val gap = 12.dp
    val dot = 8.dp
    val indent = 4.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().testTag("street-legend").padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val available = constraints.maxWidth
        val gapPx = with(density) { gap.roundToPx() }
        val bulletPx = with(density) { dot.roundToPx() + indent.roundToPx() }
        fun width(text: String, bold: Boolean = false) = measurer.measure(
            text, style = if (bold) style.copy(fontWeight = FontWeight.SemiBold) else style,
            softWrap = false, maxLines = 1,
        ).size.width
        val sizes = entries.map { bulletPx + width("${it.name} ${it.amount}") }
        val priority = entries.indices.sortedByDescending { entries[it].name == selected }
        // Reserve the real overflow label before adding an item. Keep the visible subset in frequency order.
        val visible = mutableListOf<Int>()
        var used = 0
        for (index in priority) {
            val remaining = entries.size - visible.size - 1
            val reserve = if (remaining > 0) gapPx + width("+$remaining 类", true) else 0
            val candidate = used + sizes[index] + if (visible.isEmpty()) 0 else gapPx
            if (candidate + reserve > available) break
            visible += index
            used = candidate
        }
        if (sizes.sum() + gapPx * (entries.size - 1) <= available) {
            visible.clear()
            visible.addAll(entries.indices)
        }
        val compact = visible.isEmpty()
        if (compact) visible += priority.first()
        val hidden = entries.size - visible.size
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (index in visible.sorted()) {
                val item = entries[index]
                val active = item.name == selected
                val tag = Modifier.testTag("street-legend-${item.name}")
                Row(
                    (if (compact) tag.weight(1f) else tag).clickable(onClick = onOpen).heightIn(min = 32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(indent),
                ) {
                    Box(Modifier.size(dot).background(ledgerCategoryColor(item.name), CircleShape))
                    val ink = if (active) accent else Color.White
                    if (compact) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.amount, color = ink, style = style)
                        }
                    } else {
                        Text("${item.name} ${item.amount}", color = ink, style = style, maxLines = 1)
                    }
                }
            }
            if (hidden > 0) {
                Box(Modifier.testTag("street-legend-overflow").clickable(onClick = onOpen).heightIn(min = 36.dp),
                    contentAlignment = Alignment.Center) {
                    Text("+$hidden 类", color = accent, style = style, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
