package com.hulk.manualledger

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertNotEquals
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class CalendarPresentationTest {
    @get:Rule val compose = createComposeRule()
    @Test fun cityCalendarRotatesAndSelectsGroundDatesWithFlatFallback() {
        val names = listOf("饮食", "交通", "购物", "居家")
        val rows = (1..28).flatMap { day ->
            val count = listOf(1,2,3,4,5,7,8,10,12,16,0,2)[(day-1)%12]
            (0 until count).map { index ->
            val name = names[(index + day) % names.size]
            ManualTransactionEntity("$day-$index", ManualTransactionType.EXPENSE, ((day * (index + 3)) % 19 + 1) * 100L,
                category = name, account = "测试", targetAccount = null,
                occurredAtMs = LocalDate.of(2026, 2, day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                note = null, createdAtMs = 1, updatedAtMs = 1)
        } }
        var selected: LocalDate? = null
        compose.setContent { LedgerTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            SpendingCalendar(YearMonth.of(2026, 2), rows, { it.category }, onDay = { selected = it })
        } } }
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun capture(name: String) {
            File(context.cacheDir, name).outputStream().use {
                compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNodeWithText("一日一栋 · 彩色一层一笔").assertDoesNotExist()
        capture("calendar-3d.png")
        val scene = compose.onNodeWithTag("calendar-sandtable")
        val original = scene.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        scene.performTouchInput { swipe(center, center + Offset(120f, -100f), 600) }
        assertNotEquals(original, scene.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        capture("sandtable-rotated.png")
        compose.onNodeWithTag("reset-sandtable").performClick()
        assertEquals(original, scene.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        val bounds = scene.fetchSemanticsNode().boundsInRoot
        val point = CalendarProjection(bounds.width, bounds.height, -22f, 52f, 1f)
            .project(CityCalendarModel.marker(YearMonth.of(2026, 2), 27))
        scene.performTouchInput { click(Offset(point.x,point.y)) }
        compose.runOnIdle { assertEquals(null, selected) }
        compose.onNodeWithTag("day-category-title").performScrollTo().assertTextEquals("2月27日 · 当天分类")
        capture("city-day-categories.png")
        compose.onNodeWithTag("open-city-day").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 2, 27), selected) }
        compose.onNodeWithTag("calendar-perspective").performScrollTo().performClick()
        compose.onNodeWithText("平面").assertIsDisplayed()
        capture("calendar-flat.png")
        compose.onNodeWithTag("calendar-day-28").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("calendar-day-29").assertDoesNotExist()
    }

    private fun captureStreet(name: String) {
            compose.waitForIdle()
            android.os.SystemClock.sleep(650)
            val context = ApplicationProvider.getApplicationContext<Context>()
            val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(context.cacheDir, "walk-$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }

    @Test fun streetWalkMovesLooksAndReturnsToTheSelectedDate() {
        val month = YearMonth.of(2026, 2)
        val names = listOf("饮食", "交通", "购物", "居家", "医疗")
        val days = (1..28).filter { it != 15 }.associateWith { day ->
            List(1 + day % 6) { i ->
                CityFloor("$day-$i", names[(i + day) % names.size], 100L * (1 + (day * 31 + i * 7) % 53))
            }
        }
        var date by androidx.compose.runtime.mutableStateOf(14)
        compose.setContent { LedgerTheme {
            CalendarSandtable(month, days, { date = it.dayOfMonth }, date)
        } }
        captureStreet("overview")
        compose.onNodeWithTag("enter-street").performClick()
        val view = compose.onNodeWithTag("street-view")
        fun pose() = view.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        val initial = pose()
        android.os.SystemClock.sleep(1700)
        captureStreet("arrival")
        val pad = compose.onNodeWithTag("street-stick")
        compose.mainClock.autoAdvance = false
        try {
            pad.performTouchInput { down(Offset(center.x, height * .1f)) }
            compose.mainClock.advanceTimeBy(432)
            pad.performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertNotEquals(initial, pose())
        captureStreet("move")
        view.performTouchInput { swipe(center, center + Offset(240f, -60f), 500) }
        captureStreet("turn")
        val turned = pose()
        view.performTouchInput { longClick(Offset(width * .78f, height * .47f)) }
        compose.waitUntil(4000) { compose.onAllNodesWithTag("street-preview").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("street-preview").assertTextContains("2月21日")
        compose.runOnIdle { assertEquals(14, date) }
        captureStreet("direct")
        compose.onNodeWithTag("street-cancel-map").performClick()
        assertEquals(turned, pose())
        view.performTouchInput { click(Offset(width * .78f, height * .47f)) }
        compose.waitUntil(4000) { date != 14 }
        compose.runOnIdle { assertEquals(21, date) }
        assertEquals(turned, pose())
        compose.onNodeWithTag("street-transaction").assertIsDisplayed()
        captureStreet("picked")
        compose.onNodeWithTag("street-transaction").performClick()
        compose.onNodeWithTag("street-details").assertIsDisplayed()
        compose.onNodeWithTag("street-close-details").performClick()
        assertEquals(turned, pose())
        compose.runOnIdle { date = 14 }
        compose.onNodeWithTag("street-reset").performClick()
        assertEquals(initial, pose())
        compose.onNodeWithTag("street-light").performClick()
        captureStreet("night")
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("street-tour").performClick()
            compose.mainClock.advanceTimeBy(2600)
            compose.onNodeWithTag("street-summary").assertDoesNotExist()
            captureStreet("cinema")
            view.performTouchInput { click(center) }
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("继续").assertIsDisplayed()
            compose.onNodeWithTag("street-light").performClick()
            compose.mainClock.advanceTimeBy(850)
            compose.onNodeWithTag("street-tour").performClick()
            compose.mainClock.advanceTimeBy(1500)
            captureStreet("daylight")
            compose.onNodeWithTag("street-pause").performClick()
            compose.mainClock.advanceTimeByFrame()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertNotEquals(initial, pose())
        captureStreet("tour")
        compose.onNodeWithTag("street-next").performClick()
        compose.onNodeWithTag("street-date", useUnmergedTree = true).assertTextEquals("已选 · 2月15日")
        compose.onNodeWithText("最近支出 · 14日").assertIsDisplayed()
        captureStreet("empty")
        compose.onNodeWithTag("street-exit").performClick()
        compose.runOnIdle { assertEquals(15, date) }
        compose.onNodeWithTag("fullscreen-sandtable").performClick()
        compose.onNodeWithTag("fullscreen-street").performClick()
        compose.onNodeWithTag("street-prev").performClick()
        compose.onNodeWithTag("street-exit").performClick()
        compose.onNodeWithTag("fullscreen-city-dialog").assertIsDisplayed()
        compose.onNodeWithTag("exit-fullscreen-sandtable").performClick()
        compose.runOnIdle { assertEquals(14, date) }
    }

    @Test fun takeControlAndWalkWhileExploring() {
        val month = YearMonth.of(2026, 2)
        val days = (1..28).associateWith { listOf(CityFloor("t$it", "饮食", it * 100L)) }
        var selected by androidx.compose.runtime.mutableStateOf(10)
        compose.setContent { LedgerTheme { CalendarSandtable(month, days, { selected = it.dayOfMonth }, selected) } }
        compose.onNodeWithTag("enter-street").performClick()
        val view = compose.onNodeWithTag("street-view")
        val stick = compose.onNodeWithTag("street-stick")
        fun pose() = view.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        val original = pose()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("street-tour").performClick()
            compose.mainClock.advanceTimeBy(1700)
            val beforeLook = pose()
            view.performTouchInput { swipe(center, center + Offset(width * .5f, 0f), 350) }
            compose.mainClock.advanceTimeBy(240)
            assertNotEquals(beforeLook.substringBefore("°"), pose().substringBefore("°"))
            compose.onNodeWithTag("street-pause").assertIsDisplayed()
            captureStreet("look")
            val beforeWalk = pose()
            stick.performTouchInput { down(Offset(center.x, height * .12f)) }
            compose.mainClock.advanceTimeBy(1600)
            assertNotEquals(beforeWalk.substringAfterLast("·"), pose().substringAfterLast("·"))
            captureStreet("walk")
            stick.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(500)
            val stopped = pose()
            compose.mainClock.advanceTimeBy(800)
            assertEquals(stopped, pose())
            compose.onNodeWithText("继续").assertIsDisplayed()
            captureStreet("stopped")
            compose.onNodeWithTag("street-map").performClick()
            compose.mainClock.advanceTimeBy(200)
            compose.onNodeWithTag("street-plot-22").performClick()
            compose.mainClock.advanceTimeBy(200)
            captureStreet("map")
            compose.runOnIdle { assertEquals(10, selected) }
            compose.onNodeWithTag("street-go").performClick()
            compose.mainClock.advanceTimeBy(1350)
            captureStreet("guide")
            compose.onNodeWithTag("street-cancel-trip").performClick()
            compose.mainClock.advanceTimeBy(400)
            assertEquals(stopped, pose())
            compose.runOnIdle { assertEquals(10, selected) }
            compose.onNodeWithTag("street-map").performClick()
            compose.mainClock.advanceTimeBy(200)
            compose.onNodeWithTag("street-plot-22").performClick()
            compose.mainClock.advanceTimeBy(200)
            compose.onNodeWithTag("street-go").performClick()
            compose.mainClock.advanceTimeBy(11000)
            compose.runOnIdle { assertEquals(22, selected) }
            compose.onNodeWithTag("street-tour").performClick()
            compose.mainClock.advanceTimeBy(550)
            compose.onNodeWithText("返回漫游路线").assertIsDisplayed()
            captureStreet("return")
            compose.mainClock.advanceTimeBy(11000)
            compose.onNodeWithTag("street-pause").performClick()
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithTag("street-reset").performClick()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertNotEquals(original, pose())
        compose.runOnIdle { assertEquals(22, selected) }
    }

    @Test fun sparseShortcutAndThinExpenseSelection() {
        val records = listOf(CityFloor("large", "住房", 500000), CityFloor("a", "购物", 1),
            CityFloor("b", "购物", 1)) + List(6) { CityFloor("c$it", "长分类名称$it", 100) }
        var date by androidx.compose.runtime.mutableStateOf(12)
        compose.setContent { LedgerTheme {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1.3f)
            ) {
                CalendarSandtable(YearMonth.of(2026, 2), mapOf(2 to records, 22 to records),
                    { date = it.dayOfMonth }, date)
            }
        } }
        compose.onNodeWithTag("enter-street").performClick()
        compose.onNodeWithTag("street-summary").performClick()
        compose.runOnIdle { assertEquals(2, date) }
        compose.onNodeWithTag("street-legend-overflow").performClick()
        compose.onNodeWithTag("street-floor-b").performScrollTo().performClick()
        compose.onNodeWithTag("street-transaction").assertIsDisplayed()
        captureStreet("small")
        compose.onNodeWithTag("street-next").performClick()
        compose.onNodeWithTag("street-transaction").assertDoesNotExist()
    }

    @Test fun emptyAndSparseMonthsKeepPlotsAndSelectedAmountsHonest() {
        val month = YearMonth.of(2026, 8)
        var days by androidx.compose.runtime.mutableStateOf<Map<Int,List<CityFloor>>>(emptyMap())
        var selected by androidx.compose.runtime.mutableStateOf(1)
        compose.setContent { LedgerTheme {
            CalendarSandtable(month, days, { selected = it.dayOfMonth }, selected)
        } }
        compose.onNodeWithTag("enter-street").performClick()
        compose.onNodeWithText("无支出").assertIsDisplayed()
        compose.onNodeWithTag("street-prev").assertIsNotEnabled()
        captureStreet("vacant")
        compose.onNodeWithTag("street-exit").performClick()
        compose.runOnIdle { days = mapOf(1 to listOf(CityFloor("one", "住房", 80000))) }
        compose.onNodeWithTag("enter-street").performClick()
        compose.onNodeWithText("¥800.00").assertIsDisplayed()
        captureStreet("single")
        compose.onNodeWithTag("street-exit").performClick()
        compose.runOnIdle {
            days = days + (2..13).associateWith { day ->
                listOf(CityFloor("$day", if (day % 2 == 0) "交通" else "饮食", 4500L * day))
            }
            selected = 13
        }
        compose.onNodeWithTag("enter-street").performClick()
        captureStreet("partial")
        compose.onNodeWithTag("street-exit").performClick()
        compose.onNodeWithTag("fullscreen-sandtable").performClick()
        captureStreet("full")
    }

    @Test fun selectedDayShowsNamesCountsAndAmountsWithoutMixingOtherDaysOrIncome() {
        fun row(id: String, day: Int, category: String, amount: Long) = ManualTransactionEntity(
            id, ManualTransactionType.EXPENSE, amount, category = category, account = "模拟", targetAccount = null,
            occurredAtMs = LocalDate.of(2026, 2, day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            note = null, createdAtMs = 1, updatedAtMs = 1)
        val rows = listOf(row("a", 1, "饮食", 100).copy(note = "长备注".repeat(12), originalCurrency = "USD", originalAmount = "0.14"), row("b", 1, "饮食", 200), row("c", 1, "交通", 500),
            row("d", 2, "购物", 3000), row("income", 3, "工资", 9000).copy(type = ManualTransactionType.INCOME),
            row("trash", 1, "已删除分类", 400).copy(deletedAtMs = 2))
        var opened: LocalDate? = null
        compose.setContent { LedgerTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            SpendingCalendar(YearMonth.of(2026, 2), rows, { it.category }) { opened = it }
        } } }
        compose.onNodeWithTag("city-date-strip").performScrollTo()
        compose.onNodeWithTag("city-date-1").performClick()
        compose.onNodeWithTag("enter-street").performScrollTo().performClick()
        compose.onNodeWithTag("street-summary").performClick()
        compose.onNodeWithTag("street-details").assertIsDisplayed()
        compose.onNodeWithText("¥1.00").assertIsDisplayed()
        compose.onNodeWithText("¥2.00").assertIsDisplayed()
        compose.onNodeWithText("长备注".repeat(12)).assertIsDisplayed()
        compose.onNodeWithText("00:00 · USD 0.14").assertIsDisplayed()
        captureStreet("details")
        compose.onNodeWithTag("street-close-details").performClick()
        compose.onNodeWithTag("street-exit").performClick()
        compose.onNodeWithTag("day-category-panel").performScrollTo()
        compose.onNodeWithText("3 笔支出 · ¥8.00").assertIsDisplayed()
        compose.onNodeWithTag("day-category-饮食").assert(hasAnyDescendant(hasText("2 笔")))
        compose.onNodeWithTag("day-category-饮食").assert(hasAnyDescendant(hasText("¥3.00")))
        compose.onNodeWithTag("day-category-交通").assert(hasAnyDescendant(hasText("¥5.00")))
        compose.onNodeWithTag("day-category-购物").assertDoesNotExist()
        compose.onNodeWithTag("day-category-已删除分类").assertDoesNotExist()
        compose.onNodeWithTag("open-city-day").performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 2, 1), opened) }
        compose.onNodeWithTag("city-date-strip").performScrollTo()
        compose.onNodeWithTag("city-date-3").performClick()
        compose.onNodeWithTag("day-category-panel").performScrollTo()
        compose.onNodeWithText("当天没有支出").assertIsDisplayed()
        compose.onNodeWithTag("day-category-工资").assertDoesNotExist()
    }
}
