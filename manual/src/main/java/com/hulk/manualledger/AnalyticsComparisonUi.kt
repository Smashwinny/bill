package com.hulk.manualledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

private enum class AnalyticsTab(val label: String) {
    COMPARE("对比"),
    CATEGORY("分类"),
    RHYTHM("节奏"),
    BUDGET("预算"),
}

private val SpendRiseColor = Color(0xFFC04848)
private val SpendRiseBg = Color(0xFFFCEAEA)
private val SpendSaveColor = Color(0xFF287D5A)
private val SpendSaveBg = Color(0xFFE6F4EE)

@Composable
internal fun MultiDimensionAnalysisPage(
    month: YearMonth,
    allRows: List<ManualTransactionEntity>,
    categoryNodes: List<LedgerCategoryEntity>,
    monthlyBudgetCents: Long,
    onBudgetChange: (String) -> Unit,
    onDay: (LocalDate) -> Unit,
    onMonthChange: (YearMonth) -> Unit,
    resolveCategory: (ManualTransactionEntity) -> String,
) {
    val zone = ZoneId.systemDefault()
    val snapshot = remember(month, allRows, categoryNodes) {
        AnalyticsComparisonModel.build(
            month = month,
            allRows = allRows,
            categoryNodes = categoryNodes,
            resolveCategory = resolveCategory,
            zone = zone,
        )
    }
    var activeTab by remember { mutableStateOf(AnalyticsTab.COMPARE) }
    var expandedCategory by remember(month) { mutableStateOf<String?>(null) }
    var budgetText by remember(monthlyBudgetCents) {
        mutableStateOf(
            if (monthlyBudgetCents > 0L) "%d.%02d".format(Locale.US, monthlyBudgetCents / 100L, monthlyBudgetCents % 100L)
            else "",
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().testTag("analytics-list"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
    ) {
        item(key = "hero") {
            AnalyticsHeroCard(snapshot = snapshot)
        }

        item(key = "tabs") {
            AnalyticsTabBar(activeTab = activeTab, onSelect = { activeTab = it })
        }

        when (activeTab) {
            AnalyticsTab.COMPARE -> {
                item(key = "mom-yoy") {
                    PeriodDeltaSection(snapshot = snapshot)
                }
                item(key = "cumulative-pace") {
                    CumulativePaceCard(
                        snapshot = snapshot,
                        monthlyBudgetCents = monthlyBudgetCents,
                    )
                }
                item(key = "six-month-trend") {
                    SixMonthTrendCard(
                        snapshot = snapshot,
                        onMonthSelect = onMonthChange,
                    )
                }
            }

            AnalyticsTab.CATEGORY -> {
                item(key = "category-highlights") {
                    CategoryMoversCard(snapshot = snapshot)
                }
                item(key = "category-donut") {
                    CategoryDonutCard(snapshot = snapshot)
                }
                item(key = "category-header") {
                    Column(Modifier.padding(top = 2.dp)) {
                        Text("分类环比对比", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "实色为本月，浅色为上月；点击分类可展开二级细分",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                if (snapshot.categoryComparisons.isEmpty()) {
                    item(key = "category-empty") {
                        AnalyticsEmptyCard("本月及上月均暂无支出数据")
                    }
                } else {
                    val maxCatCents = snapshot.categoryComparisons
                        .maxOfOrNull { maxOf(it.currentCents, it.previousCents) }
                        ?.coerceAtLeast(1L) ?: 1L
                    items(snapshot.categoryComparisons, key = { "cat-${it.category}" }) { item ->
                        CategoryComparisonRowCard(
                            item = item,
                            maxCents = maxCatCents,
                            expanded = expandedCategory == item.category,
                            onToggle = {
                                expandedCategory = if (expandedCategory == item.category) null else item.category
                            },
                        )
                    }
                }
            }

            AnalyticsTab.RHYTHM -> {
                item(key = "weekday-weekend") {
                    WeekdayWeekendCard(comparison = snapshot.weekdayWeekend)
                }
                item(key = "spending-tiers") {
                    SpendingTierCard(
                        tiers = snapshot.tierDistributions,
                        totalCount = snapshot.expenseCount,
                    )
                }
                item(key = "consistency") {
                    ConsistencyCard(
                        consistency = snapshot.consistency,
                        onDay = onDay,
                    )
                }
                item(key = "daily-bar") {
                    DailyComparisonBarCard(
                        month = snapshot.month,
                        daily = snapshot.dailySpending,
                        dailyAvgCents = snapshot.consistency.dailyAvgCents,
                        onDay = onDay,
                    )
                }
            }

            AnalyticsTab.BUDGET -> {
                item(key = "budget-panel") {
                    BudgetComparisonCard(
                        snapshot = snapshot,
                        monthlyBudgetCents = monthlyBudgetCents,
                        budgetText = budgetText,
                        onBudgetTextChange = { budgetText = it.take(14) },
                        onSaveBudget = { onBudgetChange(budgetText) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyticsHeroCard(snapshot: AnalyticsComparisonModel.Snapshot) {
    val mom = snapshot.momSamePeriod
    val yoy = snapshot.yoy
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${snapshot.month.year}年${snapshot.month.monthValue}月总览",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    "${snapshot.expenseCount} 笔支出 · ${snapshot.incomeCount} 笔收入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeroMetricColumn("支出", formatMoney(snapshot.expenseCents), Modifier.weight(1f), emphasize = true)
                HeroMetricColumn("收入", formatMoney(snapshot.incomeCents), Modifier.weight(1f))
                HeroMetricColumn("结余", formatMoney(snapshot.netCents), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DeltaPill(
                    prefix = if (mom.isSamePeriodPartial) "同期环比" else "环比",
                    deltaPercent = mom.expenseDeltaPercent,
                    hasBaseline = mom.hasBaseline,
                    noDataLabel = "上月无支出",
                    modifier = Modifier.weight(1f),
                )
                DeltaPill(
                    prefix = if (yoy.isSamePeriodPartial) "同期同比" else "同比",
                    deltaPercent = yoy.expenseDeltaPercent,
                    hasBaseline = yoy.hasBaseline,
                    noDataLabel = "去年无支出",
                    modifier = Modifier.weight(1f),
                )
            }
            if (snapshot.foreignCurrencyCounts.isNotEmpty()) {
                val summary = snapshot.foreignCurrencyCounts.entries.joinToString("、") { "${it.key} ${it.value} 笔" }
                Text(
                    "含外币折算：$summary（均按记账汇率折合 CNY）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroMetricColumn(label: String, value: String, modifier: Modifier = Modifier, emphasize: Boolean = false) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DeltaPill(
    prefix: String,
    deltaPercent: Double?,
    hasBaseline: Boolean,
    noDataLabel: String,
    modifier: Modifier = Modifier,
) {
    val (bg, fg, label) = when {
        !hasBaseline || deltaPercent == null -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.secondary,
            "$prefix · $noDataLabel",
        )
        deltaPercent > 0.0 -> Triple(
            SpendRiseBg,
            SpendRiseColor,
            "$prefix +${formatPercent(deltaPercent)}",
        )
        deltaPercent < 0.0 -> Triple(
            SpendSaveBg,
            SpendSaveColor,
            "$prefix ${formatPercent(deltaPercent)}",
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.secondary,
            "$prefix 持平 0%",
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bg,
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun AnalyticsTabBar(activeTab: AnalyticsTab, onSelect: (AnalyticsTab) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AnalyticsTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("analytics-tab-${tab.name.lowercase(Locale.US)}")
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(tab) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                ) {
                    Text(
                        text = tab.label,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodDeltaSection(snapshot: AnalyticsComparisonModel.Snapshot) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PeriodComparisonCard(
                title = if (snapshot.momSamePeriod.isSamePeriodPartial) "环比 · 前${snapshot.momSamePeriod.comparedDays}天同期" else "环比 · 较上月",
                delta = snapshot.momSamePeriod,
                noDataHint = "暂无上月对比数据",
                modifier = Modifier.weight(1f),
            )
            PeriodComparisonCard(
                title = if (snapshot.yoy.isSamePeriodPartial) "同比 · 去年前${snapshot.yoy.comparedDays}天" else "同比 · 较去年同期",
                delta = snapshot.yoy,
                noDataHint = "暂无去年同期数据",
                modifier = Modifier.weight(1f),
            )
        }
        // Context row: linear projection vs 6-month historical average
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (snapshot.isCurrentMonth) "按当前速度预计全月" else "本月实际支出",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        formatMoney(snapshot.projectedExpenseCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                    if (snapshot.isCurrentMonth) {
                        Text(
                            "基于前 ${snapshot.elapsedDays} 天线性推算（大额单笔会放大估算）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                Box(Modifier.width(1.dp).height(44.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Column(Modifier.weight(1f)) {
                    Text(
                        "近 6 月月均参考",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        if (snapshot.sixMonthAverageExpenseCents > 0L) formatMoney(snapshot.sixMonthAverageExpenseCents) else "暂无",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                    val avgDiff = AnalyticsComparisonModel.percentDelta(snapshot.expenseCents, snapshot.sixMonthAverageExpenseCents)
                    Text(
                        if (avgDiff != null) "本月目前为均值的 ${100 + avgDiff.toInt()}%" else "记录更多月份后自动生成",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodComparisonCard(
    title: String,
    delta: AnalyticsComparisonModel.PeriodDelta,
    noDataHint: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            if (!delta.hasBaseline) {
                Text(
                    noDataHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "基准月 ${delta.baselineMonth.year}/${delta.baselineMonth.monthValue}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                )
            } else {
                val tint = when {
                    delta.expenseDeltaCents > 0L -> SpendRiseColor
                    delta.expenseDeltaCents < 0L -> SpendSaveColor
                    else -> MaterialTheme.colorScheme.secondary
                }
                Text(
                    formatSignedMoney(delta.expenseDeltaCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    delta.expenseDeltaPercent?.let {
                        if (it > 0) "增幅 +${formatPercent(it)}" else if (it < 0) "降幅 ${formatPercent(it)}" else "与基准持平"
                    } ?: "基准支出为 ¥0.00",
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    "日均 ${formatSignedMoney(delta.dailyAvgDeltaCents)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "笔数 ${formatSignedCount(delta.txCountDelta)} 笔（基准 ${delta.baselineTxCount} 笔）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun CumulativePaceCard(
    snapshot: AnalyticsComparisonModel.Snapshot,
    monthlyBudgetCents: Long,
) {
    val pace = snapshot.cumulativePace
    val primaryColor = MaterialTheme.colorScheme.primary
    val prevColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
    val budgetColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("月度累计支出节奏", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("本月 vs 上月", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Spacer(Modifier.height(4.dp))
            val summaryText = when {
                pace.elapsedDays <= 0 -> "所选月份尚未开始"
                !pace.hasPreviousData -> "截至第 ${pace.elapsedDays} 天累计支出 ${formatMoney(pace.currentToDateCents)}（上月暂无数据可对比）"
                pace.paceDeltaCents > 0L -> {
                    val pct = pace.paceDeltaPercent?.let { "快 ${formatPercent(abs(it))}" } ?: "高于上月"
                    "截至第 ${pace.elapsedDays} 天累计 ${formatMoney(pace.currentToDateCents)}，比上月同期$pct（多 ${formatMoney(pace.paceDeltaCents)}）"
                }
                pace.paceDeltaCents < 0L -> {
                    val pct = pace.paceDeltaPercent?.let { "慢 ${formatPercent(abs(it))}" } ?: "低于上月"
                    "截至第 ${pace.elapsedDays} 天累计 ${formatMoney(pace.currentToDateCents)}，比上月同期$pct（省 ${formatMoney(-pace.paceDeltaCents)}）"
                }
                else -> "截至第 ${pace.elapsedDays} 天累计 ${formatMoney(pace.currentToDateCents)}，与上月同期持平"
            }
            Text(
                summaryText,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    !pace.hasPreviousData || pace.elapsedDays <= 0 -> MaterialTheme.colorScheme.secondary
                    pace.paceDeltaCents > 0L -> SpendRiseColor
                    pace.paceDeltaCents < 0L -> SpendSaveColor
                    else -> MaterialTheme.colorScheme.secondary
                },
            )
            Spacer(Modifier.height(12.dp))

            val maxVal = maxOf(
                pace.points.maxOfOrNull { maxOf(it.currentCumulativeCents ?: 0L, it.previousCumulativeCents ?: 0L) } ?: 0L,
                if (monthlyBudgetCents > 0L) monthlyBudgetCents else 0L,
            ).coerceAtLeast(100L)

            if (pace.currentToDateCents == 0L && !pace.hasPreviousData) {
                Text(
                    "暂无累计曲线数据，记账后自动生成",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            } else {
                Canvas(modifier = Modifier.fillMaxWidth().height(165.dp)) {
                    val leftPad = 6.dp.toPx()
                    val rightPad = 6.dp.toPx()
                    val topPad = 10.dp.toPx()
                    val bottomPad = 14.dp.toPx()
                    val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val totalPoints = pace.points.size.coerceAtLeast(2)

                    fun xFor(index: Int): Float = leftPad + chartW * index.toFloat() / (totalPoints - 1).toFloat()
                    fun yFor(cents: Long): Float = topPad + chartH * (1f - (cents.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f))

                    // Horizontal guide lines
                    for (step in 0..2) {
                        val y = topPad + chartH * step / 2f
                        drawLine(gridColor, Offset(leftPad, y), Offset(leftPad + chartW, y), strokeWidth = 0.8.dp.toPx())
                    }

                    // Budget diagonal pace line
                    if (monthlyBudgetCents > 0L) {
                        drawLine(
                            color = budgetColor.copy(alpha = 0.7f),
                            start = Offset(xFor(0), yFor(0L)),
                            end = Offset(xFor(totalPoints - 1), yFor(monthlyBudgetCents)),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                        )
                    }

                    // Previous month dashed curve
                    val prevPath = Path()
                    var prevStarted = false
                    pace.points.forEachIndexed { idx, pt ->
                        val v = pt.previousCumulativeCents ?: return@forEachIndexed
                        val x = xFor(idx)
                        val y = yFor(v)
                        if (!prevStarted) {
                            prevPath.moveTo(x, y)
                            prevStarted = true
                        } else {
                            prevPath.lineTo(x, y)
                        }
                    }
                    if (prevStarted) {
                        drawPath(
                            path = prevPath,
                            color = prevColor,
                            style = Stroke(
                                width = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                            ),
                        )
                    }

                    // Current month solid curve + gradient fill
                    val curPoints = pace.points.mapIndexedNotNull { idx, pt ->
                        pt.currentCumulativeCents?.let { idx to it }
                    }
                    if (curPoints.isNotEmpty()) {
                        val curPath = Path()
                        val fillPath = Path()
                        curPoints.forEachIndexed { i, (idx, cents) ->
                            val x = xFor(idx)
                            val y = yFor(cents)
                            if (i == 0) {
                                curPath.moveTo(x, y)
                                fillPath.moveTo(x, topPad + chartH)
                                fillPath.lineTo(x, y)
                            } else {
                                curPath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        val lastPair = curPoints.last()
                        val lastX = xFor(lastPair.first)
                        val lastY = yFor(lastPair.second)
                        fillPath.lineTo(lastX, topPad + chartH)
                        fillPath.close()

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(primaryColor.copy(alpha = 0.22f), Color.Transparent),
                                startY = topPad,
                                endY = topPad + chartH,
                            ),
                        )
                        drawPath(
                            path = curPath,
                            color = primaryColor,
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        drawCircle(primaryColor, radius = 4.5.dp.toPx(), center = Offset(lastX, lastY))
                        drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(lastX, lastY))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("1日", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    Text("${pace.points.size / 2}日", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    Text("${pace.points.size}日", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendDot("本月累计", primaryColor)
                    LegendDot("上月累计（虚线）", prevColor)
                    if (monthlyBudgetCents > 0L) LegendDot("预算节奏", budgetColor)
                }
            }
        }
    }
}

@Composable
private fun SixMonthTrendCard(
    snapshot: AnalyticsComparisonModel.Snapshot,
    onMonthSelect: (YearMonth) -> Unit,
) {
    val trend = snapshot.sixMonthTrend
    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = primaryColor.copy(alpha = 0.28f)
    val avgLineColor = MaterialTheme.colorScheme.tertiary
    val baselineColor = MaterialTheme.colorScheme.outlineVariant
    val maxExpense = trend.maxOfOrNull { it.expenseCents }?.coerceAtLeast(100L) ?: 100L

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("近 6 个月支出对比", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (snapshot.sixMonthAverageExpenseCents > 0L) {
                    Text(
                        "月均 ${formatCompactMoney(snapshot.sixMonthAverageExpenseCents)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            Text(
                "点击任意月份柱子可切换查看该月分析",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )

            // Compact amount labels row above bars
            Row(modifier = Modifier.fillMaxWidth()) {
                trend.forEach { pt ->
                    Text(
                        text = if (pt.expenseCents > 0L) formatCompactMoney(pt.expenseCents) else "—",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        fontSize = 10.sp,
                        fontWeight = if (pt.isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isSelected) primaryColor else MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .pointerInput(trend, onMonthSelect) {
                        detectTapGestures { offset ->
                            if (trend.isNotEmpty()) {
                                val slot = size.width / trend.size.toFloat()
                                val idx = (offset.x / slot).toInt().coerceIn(0, trend.lastIndex)
                                onMonthSelect(trend[idx].month)
                            }
                        }
                    },
            ) {
                val topPad = 6.dp.toPx()
                val bottomY = size.height - 4.dp.toPx()
                val availH = (bottomY - topPad).coerceAtLeast(1f)
                val slot = size.width / trend.size.coerceAtLeast(1)

                drawLine(baselineColor, Offset(0f, bottomY), Offset(size.width, bottomY), strokeWidth = 1.dp.toPx())

                trend.forEachIndexed { idx, pt ->
                    val ratio = (pt.expenseCents.toFloat() / maxExpense.toFloat()).coerceIn(0f, 1f)
                    val barH = if (pt.expenseCents > 0L) (availH * ratio).coerceAtLeast(4.dp.toPx()) else 2.dp.toPx()
                    val barW = slot * 0.48f
                    val left = idx * slot + (slot - barW) / 2f
                    drawRoundRect(
                        color = if (pt.isSelected) primaryColor else if (pt.expenseCents > 0L) mutedColor else baselineColor.copy(alpha = 0.5f),
                        topLeft = Offset(left, bottomY - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                }

                if (snapshot.sixMonthAverageExpenseCents > 0L) {
                    val avgY = bottomY - availH * (snapshot.sixMonthAverageExpenseCents.toFloat() / maxExpense.toFloat()).coerceIn(0f, 1f)
                    drawLine(
                        color = avgLineColor,
                        start = Offset(0f, avgY),
                        end = Offset(size.width, avgY),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                trend.forEach { pt ->
                    Text(
                        text = "${pt.month.monthValue}月",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (pt.isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isSelected) primaryColor else MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryMoversCard(snapshot: AnalyticsComparisonModel.Snapshot) {
    if (snapshot.topRiser == null && snapshot.topSaver == null) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        snapshot.topRiser?.let { riser ->
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = SpendRiseBg,
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("涨幅最大", style = MaterialTheme.typography.labelSmall, color = SpendRiseColor)
                    Text(
                        riser.category,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        formatSignedMoney(riser.deltaCents),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = SpendRiseColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        snapshot.topSaver?.let { saver ->
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = SpendSaveBg,
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("节省最多", style = MaterialTheme.typography.labelSmall, color = SpendSaveColor)
                    Text(
                        saver.category,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        formatSignedMoney(saver.deltaCents),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = SpendSaveColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryDonutCard(snapshot: AnalyticsComparisonModel.Snapshot) {
    val positive = snapshot.categoryComparisons.filter { it.currentCents > 0L }
    val top = positive.take(5)
    val remainder = positive.drop(5).sumOf { it.currentCents }
    val slices = top.map { it.category to it.currentCents } +
        if (remainder > 0L) listOf("其他分类" to remainder) else emptyList()
    val total = slices.sumOf { it.second }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("一级分类构成", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            if (total <= 0L) {
                Text("本月暂无支出，记账后自动生成占比环图", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.size(136.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            var start = -90f
                            slices.forEach { (name, amount) ->
                                val sweep = amount.toFloat() * 360f / total.toFloat()
                                drawArc(
                                    color = ledgerCategoryColor(name),
                                    startAngle = start,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    style = Stroke(width = 22.dp.toPx()),
                                )
                                start += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("本月支出", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            Text(
                                formatCompactMoney(total),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        slices.forEach { (name, amount) ->
                            val pct = (amount * 100L / total).toInt()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(9.dp).background(ledgerCategoryColor(name), CircleShape))
                                    Text(
                                        name,
                                        modifier = Modifier.padding(start = 6.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    "$pct%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryComparisonRowCard(
    item: AnalyticsComparisonModel.CategoryComparison,
    maxCents: Long,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val catColor = ledgerCategoryColor(item.category)
    val (badgeText, badgeBg, badgeFg) = when (item.status) {
        AnalyticsComparisonModel.CategoryDeltaStatus.NEW -> Triple("本月新增", SpendRiseBg, SpendRiseColor)
        AnalyticsComparisonModel.CategoryDeltaStatus.GONE -> Triple("本月归零", SpendSaveBg, SpendSaveColor)
        AnalyticsComparisonModel.CategoryDeltaStatus.RISEN -> {
            val pct = item.deltaPercent?.let { " +${formatPercent(it)}" }.orEmpty()
            Triple("${formatSignedMoney(item.deltaCents)}$pct", SpendRiseBg, SpendRiseColor)
        }
        AnalyticsComparisonModel.CategoryDeltaStatus.FALLEN -> {
            val pct = item.deltaPercent?.let { " ${formatPercent(it)}" }.orEmpty()
            Triple("${formatSignedMoney(item.deltaCents)}$pct", SpendSaveBg, SpendSaveColor)
        }
        AnalyticsComparisonModel.CategoryDeltaStatus.FLAT -> Triple(
            "持平",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.secondary,
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(enabled = item.subCategories.isNotEmpty(), onClick = onToggle),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(Modifier.size(10.dp).background(catColor, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        item.category,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.currentShare > 0f) {
                        Text(
                            " · ${(item.currentShare * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                    Text(
                        badgeText,
                        color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            // Current month bar
            val curFrac = (item.currentCents.toFloat() / maxCents.toFloat()).coerceIn(0f, 1f)
            val prevFrac = (item.previousCents.toFloat() / maxCents.toFloat()).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("本月", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.width(30.dp))
                Box(
                    modifier = Modifier.weight(1f).height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    if (curFrac > 0f) {
                        Box(
                            modifier = Modifier.fillMaxHeight()
                                .fillMaxWidth(curFrac.coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(4.dp))
                                .background(catColor),
                        )
                    }
                }
                Text(
                    formatMoney(item.currentCents),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(80.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("上月", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.width(30.dp))
                Box(
                    modifier = Modifier.weight(1f).height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                ) {
                    if (prevFrac > 0f) {
                        Box(
                            modifier = Modifier.fillMaxHeight()
                                .fillMaxWidth(prevFrac.coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(3.dp))
                                .background(catColor.copy(alpha = 0.35f)),
                        )
                    }
                }
                Text(
                    formatMoney(item.previousCents),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(80.dp),
                )
            }
            if (expanded && item.subCategories.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(6.dp))
                item.subCategories.forEach { sub ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${sub.leafName}（${sub.count} 笔）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${formatMoney(sub.amountCents)} · ${(sub.shareOfParent * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekdayWeekendCard(comparison: AnalyticsComparisonModel.WeekdayWeekendComparison) {
    val total = comparison.weekdayTotalCents + comparison.weekendTotalCents
    val weekdayRatio = if (total > 0L) comparison.weekdayTotalCents.toFloat() / total.toFloat() else 0.5f

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("工作日 vs 周末", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                comparison.weekendToWeekdayDailyRatio?.let { ratio ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = if (ratio >= 1.0) "周末日均 ${"%.2f".format(Locale.US, ratio)}×" else "工作日日均更高",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            // Split proportion bar
            Row(
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
            ) {
                if (total <= 0L) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                } else {
                    if (weekdayRatio > 0f) {
                        Box(Modifier.fillMaxHeight().weight(weekdayRatio).background(MaterialTheme.colorScheme.primary))
                    }
                    if (1f - weekdayRatio > 0f) {
                        Box(Modifier.fillMaxHeight().weight(1f - weekdayRatio).background(MaterialTheme.colorScheme.tertiary))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RhythmSplitColumn(
                    title = "工作日（${100 - comparison.weekendSharePercent}%）",
                    accent = MaterialTheme.colorScheme.primary,
                    total = formatMoney(comparison.weekdayTotalCents),
                    dailyAvg = "日均 ${formatMoney(comparison.weekdayDailyAvgCents)}",
                    ticket = "${comparison.weekdayTxCount} 笔 · 笔均 ${formatMoney(comparison.weekdayAvgTicketCents)}",
                    modifier = Modifier.weight(1f),
                )
                RhythmSplitColumn(
                    title = "周末（${comparison.weekendSharePercent}%）",
                    accent = MaterialTheme.colorScheme.tertiary,
                    total = formatMoney(comparison.weekendTotalCents),
                    dailyAvg = "日均 ${formatMoney(comparison.weekendDailyAvgCents)}",
                    ticket = "${comparison.weekendTxCount} 笔 · 笔均 ${formatMoney(comparison.weekendAvgTicketCents)}",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RhythmSplitColumn(
    title: String,
    accent: Color,
    total: String,
    dailyAvg: String,
    ticket: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Text(
                total,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(dailyAvg, style = MaterialTheme.typography.labelSmall, color = accent, modifier = Modifier.padding(top = 2.dp))
            Text(ticket, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun SpendingTierCard(
    tiers: List<AnalyticsComparisonModel.TierDistribution>,
    totalCount: Int,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("金额分层 · 笔数 vs 金额占比", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("共 $totalCount 笔", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendDot("笔数占比", MaterialTheme.colorScheme.primary)
                LegendDot("金额占比", MaterialTheme.colorScheme.tertiary)
            }
            Spacer(Modifier.height(10.dp))
            tiers.forEachIndexed { idx, dist ->
                if (idx > 0) Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${dist.tier.label} ${dist.tier.rangeLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val prevDelta = dist.previousAmountShare?.let { prev ->
                        val diffPts = ((dist.amountShare - prev) * 100).toInt()
                        if (diffPts > 0) " · 较上月 +$diffPts%" else if (diffPts < 0) " · 较上月 $diffPts%" else ""
                    }.orEmpty()
                    Text(
                        "${dist.count} 笔 · ${formatMoney(dist.amountCents)}$prevDelta",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                DualShareBar(
                    label = "笔数",
                    fraction = dist.countShare,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(3.dp))
                DualShareBar(
                    label = "金额",
                    fraction = dist.amountShare,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

@Composable
private fun DualShareBar(label: String, fraction: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.width(30.dp))
        Box(
            modifier = Modifier.weight(1f).height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier.fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .clip(RoundedCornerShape(4.dp))
                        .background(color),
                )
            }
        }
        Text(
            "${(fraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
        )
    }
}

@Composable
private fun ConsistencyCard(
    consistency: AnalyticsComparisonModel.ConsistencyMetrics,
    onDay: (LocalDate) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("消费稳定性与极值", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStatTile(
                    label = "零消费天数",
                    value = "${consistency.zeroSpendDays} 天",
                    sub = "有支出 ${consistency.spendDays} / ${consistency.elapsedDays} 天",
                    modifier = Modifier.weight(1f),
                )
                MiniStatTile(
                    label = "有支出日中位数",
                    value = formatMoney(consistency.activeDayMedianCents),
                    sub = "日均 ${formatMoney(consistency.dailyAvgCents)}",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val high = consistency.highestDay
                MiniStatTile(
                    label = "最高消费日",
                    value = high?.let { formatMoney(it.second) } ?: "暂无",
                    sub = high?.let { "${it.first.monthValue}月${it.first.dayOfMonth}日 · 点此查看" } ?: "无支出记录",
                    modifier = Modifier.weight(1f).let { base ->
                        if (high != null) base.clickable { onDay(high.first) } else base
                    },
                )
                MiniStatTile(
                    label = "消费高峰时段",
                    value = consistency.peakTime?.label ?: "暂无",
                    sub = consistency.largestExpense?.let { "最大单笔 ${formatMoney(AnalyticsComparisonModel.effectiveCnyCents(it))}" } ?: "无支出记录",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MiniStatTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun DailyComparisonBarCard(
    month: YearMonth,
    daily: List<LedgerInsights.DailySpend>,
    dailyAvgCents: Long,
    onDay: (LocalDate) -> Unit,
) {
    val maximum = maxOf(daily.maxOfOrNull { it.amountCents } ?: 0L, dailyAvgCents).coerceAtLeast(1L)
    val weekdayColor = MaterialTheme.colorScheme.primary
    val weekendColor = MaterialTheme.colorScheme.tertiary
    val avgColor = MaterialTheme.colorScheme.secondary
    val baseColor = MaterialTheme.colorScheme.outlineVariant

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("每日支出分布", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("日均 ${formatCompactMoney(dailyAvgCents)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Spacer(Modifier.height(10.dp))
            Canvas(
                modifier = Modifier.fillMaxWidth().height(145.dp).pointerInput(month, daily, onDay) {
                    detectTapGestures { offset ->
                        if (daily.isNotEmpty()) {
                            val index = (offset.x / (size.width / daily.size)).toInt().coerceIn(0, daily.lastIndex)
                            onDay(month.atDay(daily[index].dayOfMonth))
                        }
                    }
                },
            ) {
                val baseline = size.height - 8.dp.toPx()
                drawLine(baseColor, Offset(0f, baseline), Offset(size.width, baseline), strokeWidth = 1.dp.toPx())
                val slot = size.width / daily.size.coerceAtLeast(1)
                daily.forEachIndexed { index, day ->
                    val dow = month.atDay(day.dayOfMonth).dayOfWeek
                    val isWeekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY
                    val height = (baseline - 8.dp.toPx()) * day.amountCents.toFloat() / maximum.toFloat()
                    if (day.amountCents > 0L) {
                        drawRoundRect(
                            color = if (isWeekend) weekendColor else weekdayColor,
                            topLeft = Offset(index * slot + slot * 0.16f, baseline - height.coerceAtLeast(2.dp.toPx())),
                            size = Size(slot * 0.68f, height.coerceAtLeast(2.dp.toPx())),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                }
                if (dailyAvgCents > 0L) {
                    val avgY = baseline - (baseline - 8.dp.toPx()) * dailyAvgCents.toFloat() / maximum.toFloat()
                    drawLine(
                        color = avgColor.copy(alpha = 0.7f),
                        start = Offset(0f, avgY),
                        end = Offset(size.width, avgY),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LegendDot("工作日", weekdayColor)
                    LegendDot("周末", weekendColor)
                }
                Text("点击柱子查看当日流水", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
private fun BudgetComparisonCard(
    snapshot: AnalyticsComparisonModel.Snapshot,
    monthlyBudgetCents: Long,
    budgetText: String,
    onBudgetTextChange: (String) -> Unit,
    onSaveBudget: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("月度预算控制", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = budgetText,
                    onValueChange = onBudgetTextChange,
                    label = { Text("月预算金额") },
                    prefix = { Text("¥ ") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = budgetText.isBlank() || ManualLedgerRepository.parseCents(budgetText) != null,
                    onClick = onSaveBudget,
                ) { Text("保存") }
            }
            if (monthlyBudgetCents <= 0L) {
                Text(
                    "设置月预算后，这里会实时追踪预算进度、剩余日均可用额度，以及近 6 个月预算达标情况。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            } else {
                val used = (snapshot.expenseCents.toFloat() / monthlyBudgetCents.toFloat()).coerceIn(0f, 1f)
                val over = snapshot.expenseCents > monthlyBudgetCents
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (!over) "剩余 ${formatMoney(monthlyBudgetCents - snapshot.expenseCents)}"
                        else "已超支 ${formatMoney(snapshot.expenseCents - monthlyBudgetCents)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (over) SpendRiseColor else SpendSaveColor,
                    )
                    Text("${(snapshot.expenseCents * 100L / monthlyBudgetCents)}%", style = MaterialTheme.typography.labelLarge)
                }
                LinearProgressIndicator(
                    progress = { used },
                    color = if (over) SpendRiseColor else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                val remainingDays = (snapshot.totalDaysInMonth - snapshot.elapsedDays).coerceAtLeast(0)
                if (snapshot.isCurrentMonth && remainingDays > 0 && !over) {
                    val dailyRemaining = (monthlyBudgetCents - snapshot.expenseCents) / remainingDays
                    Text(
                        "本月剩余 $remainingDays 天，日均还可支出 ${formatMoney(dailyRemaining)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                val activeMonths = snapshot.sixMonthTrend.filter { it.expenseCents > 0L }
                if (activeMonths.isNotEmpty()) {
                    val withinBudget = activeMonths.count { it.expenseCents <= monthlyBudgetCents }
                    Text(
                        "按当前预算标准，近 6 月有支出月份中 $withinBudget / ${activeMonths.size} 个月未超支",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyticsEmptyCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(20.dp),
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
    }
}

internal fun formatMoney(cents: Long): String {
    val negative = cents < 0L
    val absCents = abs(cents)
    val yuan = absCents / 100L
    val fen = absCents % 100L
    val formatted = "%,d.%02d".format(Locale.US, yuan, fen)
    return if (negative) "-¥$formatted" else "¥$formatted"
}

internal fun formatSignedMoney(cents: Long): String = when {
    cents > 0L -> "+${formatMoney(cents)}"
    cents < 0L -> formatMoney(cents)
    else -> "¥0.00"
}

internal fun formatCompactMoney(cents: Long): String {
    val absCents = abs(cents)
    val sign = if (cents < 0L) "-" else ""
    return when {
        absCents >= 1_000_000L -> "${sign}¥${"%.1f".format(Locale.US, absCents / 1_000_000.0)}万"
        absCents >= 100_000L -> "${sign}¥${absCents / 100L}"
        absCents % 100L == 0L -> "${sign}¥${absCents / 100L}"
        else -> "${sign}¥${"%.1f".format(Locale.US, absCents / 100.0)}"
    }
}

internal fun formatPercent(value: Double): String = "${"%.1f".format(Locale.US, value)}%"

internal fun formatSignedCount(delta: Int): String = if (delta > 0) "+$delta" else delta.toString()
