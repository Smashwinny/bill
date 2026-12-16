package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test

class FlowCategoryIndexTest {
    private val type = ManualTransactionType.EXPENSE
    private fun node(id: String, name: String, parent: String? = null) =
        LedgerCategoryEntity(id, type, name, parent, 0, false, 1L, 1L)
    private val row = ManualTransactionEntity("bill", type, 1000L, category = "旧名", categoryId = "a",
        account = "现金", targetAccount = null, occurredAtMs = 1, note = null, createdAtMs = 1, updatedAtMs = 1)

    @Test fun matchingAndDisplayUseTheSameCurrentPathWithoutMutatingTheSnapshot() {
        val roots = listOf(node("home", "生活"), node("work", "工作"))
        val a = node("a", "交通", "home")
        val b = node("b", "交通", "work")
        val rows = listOf(row, row.copy(id = "other", categoryId = "b"))
        val index = FlowCategories(roots + a + b)
        assertEquals(listOf(row), searchFlows(rows, index, null, "生活 › 交通"))
        assertEquals("生活 › 交通", index.display(row).category)
        val moved = FlowCategories(roots + a.copy(name = "差旅", parentId = "work") + b)
        assertEquals(listOf(row), searchFlows(rows, moved, type, "工作 › 差旅"))
        assertTrue(searchFlows(rows, moved, type, "旧名").isEmpty())
        assertEquals("工作 › 差旅", moved.display(row).category)
        assertEquals("旧名", row.category)
    }

    @Test fun unknownAndLegacyIdsFallBackToOriginalName() {
        val index = FlowCategories(emptyList())
        val rows = listOf(row, row.copy(id = "legacy", categoryId = null))
        assertEquals(rows, searchFlows(rows, index, null, "旧名"))
        rows.forEach { assertSame(it, index.display(it)) }
    }
}
