package com.hulk.manualledger

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class CategoryLocationUiTest {
    @get:Rule val compose = createComposeRule()
    private fun node(id: String, name: String, parent: String? = null, order: Int = 0) =
        LedgerCategoryEntity(id, ManualTransactionType.EXPENSE, name, parent, order, false, 1, 1)

    private val categories = listOf(
        node("food", "饮食"), node("outside", "外食", "food"),
        node("breakfast", "早餐", "outside", 99),
        node("shop", "购物"), node("other", "早餐", "shop"),
    ) + (1..24).map { node("meal-$it", "餐食$it", "outside", it) }

    @Test fun openingAndClearingSearchRevealTheSelectedSiblingEvenAtTheEnd() {
        var chosen: String? = null
        compose.setContent { MaterialTheme {
            LeafCategoryDialog(ManualTransactionType.EXPENSE, categories, "breakfast", {}, { chosen = it })
        } }
        val current = compose.onNodeWithTag("category-option-breakfast")
        current.assertIsDisplayed().assertIsSelected()
        compose.captureDaily("category")
        compose.onNodeWithTag("category-option-other").assertDoesNotExist()
        compose.onNodeWithTag("category-up").performClick()
        compose.onNodeWithText("第 2 级分类").assertIsDisplayed()
        compose.onNodeWithTag("category-option-outside").assertIsDisplayed()
        compose.onNodeWithText("全部一级").performClick()
        compose.onNodeWithTag("category-up").assertDoesNotExist()
        val search = compose.onNodeWithTag("category-search")
        search.performTextReplacement("早餐")
        compose.onNodeWithText("饮食 › 外食 › 早餐").assertExists()
        compose.onNodeWithText("购物 › 早餐").assertExists()
        search.performTextReplacement("不存在")
        compose.onNodeWithText("没有匹配分类").assertExists()
        compose.onNodeWithTag("category-clear-search").performClick()
        current.assertIsDisplayed().assertIsSelected()
        search.performTextReplacement("早餐")
        search.performTextReplacement("   ")
        current.assertExists().assertIsSelected()
        compose.onNodeWithText("第 3 级分类").assertExists()
        compose.runOnIdle { assertNull(chosen) }
    }

    @Test fun movedLeafTracksItsIdAndRemovedSelectionFallsBackToRoot() {
        var tree by mutableStateOf(categories)
        compose.setContent { MaterialTheme {
            LeafCategoryDialog(ManualTransactionType.EXPENSE, tree, "breakfast", {}, { error("Unexpected selection") })
        } }
        compose.runOnIdle {
            tree = tree.map { if (it.id == "breakfast") it.copy(name = "早茶", parentId = "shop") else it }
        }
        compose.onNodeWithText("当前：购物 › 早茶").assertIsDisplayed()
        compose.onNodeWithTag("category-option-breakfast").assertIsSelected()
        compose.onNodeWithTag("category-option-other").assertIsNotSelected()
        compose.runOnIdle { tree = tree.filterNot { it.id == "breakfast" } }
        compose.onNodeWithText("第 1 级分类").assertIsDisplayed()
        compose.onNodeWithTag("category-option-shop").assertIsNotSelected()
        compose.onNodeWithTag("category-up").assertDoesNotExist()
    }
}
