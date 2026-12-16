package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test

class RecentCategoriesTest {
    private val expense = ManualTransactionType.EXPENSE
    private val income = ManualTransactionType.INCOME
    private fun node(id: String, name: String = id, parent: String? = null) =
        LedgerCategoryEntity(id, expense, name, parent, 0, false, 1L, 1L)

    private fun row(id: String?, created: Long, occurred: Long = created) = ManualTransactionEntity(
        "$id-$created-$occurred", expense, 100L, category = "旧分类", categoryId = id,
        account = "现金", targetAccount = null, occurredAtMs = occurred, note = null,
        createdAtMs = created, updatedAtMs = created,
    )

    @Test fun sameNamesStaySeparateAndFollowTheCurrentTree() {
        val a = node("a", "早餐", "home")
        val b = node("b", "早餐", "work")
        val roots = listOf(node("home", "生活"), node("work", "工作"))
        val rows = listOf(row("a", 2), row("b", 1), row("a", 4))
        assertEquals(listOf(a, b), recentCategories(expense, roots + a + b, rows))
        val moved = a.copy(parentId = "work", name = "工作餐")
        assertEquals(listOf(moved, b), recentCategories(expense, roots + moved + b, rows))
    }

    @Test fun skipsTrashWrongTypeMissingIdsAndParents() {
        val leaf = node("valid", parent = "parent")
        val categories = listOf(node("parent"), leaf, node("salary").copy(type = income))
        val rows = listOf(row("parent", 2), row("missing", 3), row(null, 4), row("salary", 5),
            row("valid", 6).copy(type = income), row("valid", 7).copy(deletedAtMs = 8))
        assertTrue(recentCategories(expense, categories, rows).isEmpty())
        assertEquals(listOf(leaf), recentCategories(expense, categories, rows + row("valid", 1)))
    }

    @Test fun backdatedEntryWinsThenOccurrenceBreaksTiesBeforeSixItemLimit() {
        val categories = (1..8).map { node(it.toString()) }
        val rows = (1..8).map { row(it.toString(), it.toLong()) } +
            listOf(row("1", 9, 1), row("2", 8, 90), row("3", 10, 10).copy(deletedAtMs = 11))
        val expected = listOf("1", "2", "8", "7", "6", "5")
        assertEquals(expected, recentCategories(expense, categories, rows).map { it.id })
        assertEquals(expected, recentCategories(expense, categories, rows.reversed()).map { it.id })
    }
}
