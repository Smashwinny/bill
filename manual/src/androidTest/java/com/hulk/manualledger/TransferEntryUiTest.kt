package com.hulk.manualledger

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TransferEntryUiTest {
    @get:Rule val compose = createComposeRule()
    private val transfer = ManualTransactionType.TRANSFER
    private val categories = listOf(LedgerCategoryEntity("move", transfer, "账户互转", null, 0, false, 1, 1))
    private val row = ManualTransactionEntity(
        "sample", transfer, 1234, category = "账户互转", categoryId = "move",
        account = "现金", targetAccount = "银行卡", occurredAtMs = 1, note = "测试转账", createdAtMs = 1, updatedAtMs = 1,
    )
    private var saved: NewManualTransaction? = null

    @Test fun entryRequiresTwoDifferentNonBlankAccounts() {
        var submitted = false
        compose.setContent {
            var source by remember { mutableStateOf("现金") }
            var target by remember { mutableStateOf("") }
            MaterialTheme {
                RecordPage(transfer, "12.34", "账户互转", source, "", 1, categories, "move",
                    {}, {}, {}, { source = it }, {}, {}, { submitted = true },
                    targetAccount = target, onTargetAccount = { target = it })
            }
        }
        val save = compose.onNodeWithText("保存到本机")
        val target = compose.onNodeWithTag("transfer-target")
        save.performScrollTo().assertIsNotEnabled()
        target.performScrollTo().performTextReplacement(" 现金 ")
        save.performScrollTo().assertIsNotEnabled()
        target.performScrollTo().performTextReplacement("银行卡")
        val source = compose.onNodeWithTag("entry-account")
        source.performScrollTo().performTextReplacement(" ")
        save.performScrollTo().assertIsNotEnabled()
        source.performScrollTo().performTextReplacement("现金")
        save.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(submitted) }
    }

    private fun edit(sample: ManualTransactionEntity) {
        compose.setContent { MaterialTheme { Column {
            FlowPage(listOf(sample), categories, {}, {}, {}, {}, emptyList(), {}, {},
                { _, input -> saved = input }, { _, _ -> })
        } } }
        compose.onNodeWithText("测试转账").performClick()
    }

    @Test fun editingNotePreservesExistingDestinationAndRejectsAccidentalRemoval() {
        edit(row)
        val target = compose.onNodeWithTag("transfer-target")
        target.performScrollTo().assertTextContains("银行卡")
        compose.captureDaily("transfer")
        target.performTextClearance()
        compose.onNodeWithText("保存修改").assertIsNotEnabled()
        target.performTextReplacement("银行卡")
        compose.onNodeWithText("备注").performScrollTo().performTextReplacement("新备注")
        compose.onNodeWithText("保存修改").performClick()
        compose.runOnIdle {
            assertEquals("现金", saved?.account)
            assertEquals("银行卡", saved?.targetAccount)
            assertEquals("新备注", saved?.note)
        }
    }

    @Test fun legacyTransferAllowsNoteOnlyChangeWithoutInventingAnAccount() {
        edit(row.copy(targetAccount = null))
        val source = compose.onNodeWithTag("edit-account")
        source.performScrollTo().performTextReplacement("其他账户")
        compose.onNodeWithText("保存修改").assertIsNotEnabled()
        source.performTextReplacement("现金")
        compose.onNodeWithText("备注").performScrollTo().performTextReplacement("补充")
        compose.onNodeWithText("保存修改").performClick()
        compose.runOnIdle {
            assertEquals("补充", saved?.note)
            assertNull(saved?.targetAccount)
        }
    }
}
