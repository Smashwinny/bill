package com.hulk.manualledger

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class FlowSearchUiTest {
    @get:Rule val compose = createComposeRule()

    private val date = LocalDate.of(2026, 2, 3)
    private fun category(id: String, name: String, parent: String?) =
        LedgerCategoryEntity(id, ManualTransactionType.EXPENSE, name, parent, 0, false, 1, 1)
    private val categories = listOf(
        category("travel", "出行", null),
        category("public", "公共交通", "travel"),
        category("subway", "地铁", "public"),
    )
    private val ride = ManualTransactionEntity(
        "ride", ManualTransactionType.EXPENSE, 8765, category = "地铁", categoryId = "subway",
        account = "测试账户", targetAccount = null, note = "车票样本",
        occurredAtMs = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        createdAtMs = 1, updatedAtMs = 1, originalCurrency = "USD", originalAmount = "12.34",
    )
    private val refund = ride.copy(id = "other", type = ManualTransactionType.INCOME,
        categoryId = null, category = "其他", note = "地铁退款", originalCurrency = null, originalAmount = null)
    private val trash = ride.copy(id = "trash", deletedAtMs = 2, note = "回收样本")

    private fun show(rows: List<ManualTransactionEntity>, initial: LocalDate? = null) {
        compose.setContent {
            var day by remember { mutableStateOf(initial) }
            MaterialTheme { Column {
                FlowPage(rows, categories, {}, {}, {}, {}, listOf(trash), {}, {}, { _, _ -> }, { _, _ -> },
                    filterDay = day, filterMonth = day?.let { YearMonth.from(it) },
                    onSearchAll = { day = null })
            } }
        }
    }

    @Test fun searchAllPreservesQueryAndTypeAndClearRestoresResults() {
        show(listOf(ride, refund, trash), date.plusMonths(1))
        compose.onNodeWithTag("flow-empty-range").assertExists()
        compose.onNodeWithTag("flow-type-EXPENSE").performClick()
        compose.onNodeWithTag("flow-search").performTextReplacement("地铁")
        compose.onNodeWithTag("flow-search-all").performClick()
        compose.captureDaily("scope")
        compose.onNodeWithTag("flow-search").assertTextContains("地铁")
        compose.onNodeWithTag("flow-type-EXPENSE").assertIsSelected()
        compose.onNodeWithText("车票样本").assertExists()
        compose.onNodeWithText("地铁退款").assertDoesNotExist()
        compose.onNodeWithText("回收样本").assertDoesNotExist()
        compose.onNodeWithTag("flow-search").performTextReplacement("不存在")
        compose.onNodeWithTag("flow-no-match").assertExists()
        compose.onNodeWithTag("flow-search-all").assertDoesNotExist()
        compose.onNodeWithTag("flow-reset-filters").performClick()
        compose.onNodeWithTag("flow-type-EXPENSE").assertIsNotSelected()
        compose.onNodeWithTag("flow-list").performScrollToNode(hasText("地铁退款"))
    }

    @Test fun findsCurrentCategoryPathOriginalCurrencyAndBothAmounts() {
        show(listOf(ride, refund))
        for (term in listOf("出行 › 公共交通 › 地铁", "usd", "美元", "USD 12.34", "12.34美元", "12.34", "87.65")) {
            compose.onNodeWithTag("flow-search").performTextReplacement(term)
            compose.onNodeWithText("车票样本").assertExists()
        }
        compose.onNodeWithTag("flow-search").performTextReplacement("EUR 12.34")
        compose.onNodeWithTag("flow-no-match").assertExists()
        compose.onNodeWithText("回收站（1）").performClick()
        compose.onNodeWithText("回收样本").assertExists()
        compose.onNodeWithText("‹ 返回全部流水").performClick()
        compose.onNodeWithTag("flow-search").assertTextContains("EUR 12.34")
    }

    @Test fun deletedRowsDoNotTurnAnEmptyLedgerIntoAnEmptySearch() {
        show(listOf(trash), date)
        compose.onNodeWithTag("flow-empty-ledger").assertExists()
        compose.onNodeWithTag("flow-empty-range").assertDoesNotExist()
        compose.onNodeWithTag("flow-search-all").assertDoesNotExist()
    }
}
