package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test

class StreetCategoriesTest {
    @Test fun allCategoriesRemainInFrequencyOrderRegardlessOfAmountOrInputOrder() {
        val floors = listOf(
            CityFloor("1", "住房", 500_000),
            CityFloor("2", "餐饮", 500),
            CityFloor("3", "购物", 100),
            CityFloor("4", "餐饮", 500),
            CityFloor("5", "医疗", 300),
            CityFloor("6", "餐饮", 500),
            CityFloor("7", "交通", 200),
            CityFloor("8", "娱乐", 400),
        )
        val categories = cityCategories(floors)
        assertEquals(LedgerBrowsing.CategoryFrequency("餐饮", 3, 1500), categories.first())
        assertEquals(listOf("交通", "住房", "医疗", "娱乐", "购物"), categories.drop(1).map { it.name })
        assertEquals(categories, cityCategories(floors.reversed()))
        assertEquals(floors.size, categories.sumOf { it.count })
        assertEquals(floors.sumOf { it.amountCents }, categories.sumOf { it.amountCents })
        assertTrue(cityCategories(emptyList()).isEmpty())
    }
}
