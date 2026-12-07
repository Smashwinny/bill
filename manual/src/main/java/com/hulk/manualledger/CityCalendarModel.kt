package com.hulk.manualledger

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

internal enum class CityBuildingStyle { TREE, HOUSE, PAVILION, TERRACE, DOME, PAGODA, PEARL }

/** Per-transaction architectural form so every floor has distinct silhouette and facade rhythm. */
internal enum class CityFloorForm {
    MICRO_SLAB,
    PODIUM,
    TERRACE,
    CANTILEVER,
    RIBBON_GLASS,
    BAY_WINDOW,
    COLONNADE,
    CROWN,
}

internal enum class CityCameraPreset(
    val label: String,
    val yaw: Float,
    val pitch: Float,
    val zoom: Float,
) {
    ISOMETRIC("等轴", yaw = -22f, pitch = 52f, zoom = 1.0f),
    PANORAMA("全景", yaw = -30f, pitch = 38f, zoom = 0.82f),
    TOP_DOWN("俯视", yaw = 0f, pitch = 78f, zoom = 0.96f),
    FRONT("正视", yaw = 0f, pitch = 24f, zoom = 0.90f),
}

internal data class CityFloor(val transactionId: String, val category: String, val amountCents: Long)

internal object CityCalendarModel {
    fun floors(
        rows: List<ManualTransactionEntity>,
        month: YearMonth,
        resolveCategory: (ManualTransactionEntity) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<Int, List<CityFloor>> =
        LedgerBrowsing.filter(rows, month, null, zone)
            .filter { it.type == ManualTransactionType.EXPENSE }
            .sortedWith(compareBy<ManualTransactionEntity> { it.occurredAtMs }.thenBy { it.id })
            .groupBy { Instant.ofEpochMilli(it.occurredAtMs).atZone(zone).dayOfMonth }
            .mapValues { (_, records) -> records.map { CityFloor(it.id, resolveCategory(it), it.amountCents) } }

    // One linear scale for the whole month; no per-day normalization or minimum floor height.
    const val MAX_HEIGHT = 2.5f
    const val GROUND_Z = .02f
    const val MICRO_FLOOR_THRESHOLD = 0.055f

    fun total(floors: List<CityFloor>): Double = floors.sumOf { it.amountCents.coerceAtLeast(0).toDouble() }
    fun height(amountCents: Double, maximumDailyCents: Double): Float =
        if (maximumDailyCents > 0) (MAX_HEIGHT * amountCents / maximumDailyCents).toFloat() else 0f

    fun layers(floors: List<CityFloor>, maximumDailyCents: Double): List<CityLayer> {
        var amount = 0.0
        return floors.map { floor ->
            val bottom = height(amount, maximumDailyCents)
            amount += floor.amountCents.coerceAtLeast(0)
            CityLayer(floor, bottom, height(amount, maximumDailyCents))
        }
    }

    // Silhouettes follow monetary height, with stable date-based variants at the same scale.
    fun style(day: Int, height: Float): CityBuildingStyle = when {
        height <= .38f -> CityBuildingStyle.TREE
        height <= .8f -> if (day % 2 == 0) CityBuildingStyle.HOUSE else CityBuildingStyle.PAVILION
        height <= 1.25f -> if (day % 2 == 0) CityBuildingStyle.TERRACE else CityBuildingStyle.DOME
        height <= 1.9f -> CityBuildingStyle.PAGODA
        else -> CityBuildingStyle.PEARL
    }

    /**
     * Selects a distinct architectural floor archetype based on floor height, vertical position,
     * and transaction category so stacked expenses form expressive, varied architecture.
     */
    fun floorForm(
        layer: CityLayer,
        index: Int,
        totalFloors: Int,
        style: CityBuildingStyle,
    ): CityFloorForm {
        val h = layer.top - layer.bottom
        if (h < MICRO_FLOOR_THRESHOLD) return CityFloorForm.MICRO_SLAB
        if (index == totalFloors - 1 && totalFloors > 1 && h >= 0.09f) return CityFloorForm.CROWN
        if (index == 0 && totalFloors > 1 && h >= 0.14f) return CityFloorForm.PODIUM
        val cat = layer.floor.category
        val alt = index % 2 == 0
        return when {
            listOf("饮食", "食品", "餐饮", "早餐", "午餐", "晚餐").any(cat::contains) ->
                if (alt) CityFloorForm.TERRACE else CityFloorForm.COLONNADE
            listOf("交通", "行车", "出行").any(cat::contains) ->
                if (alt) CityFloorForm.RIBBON_GLASS else CityFloorForm.CANTILEVER
            listOf("购物", "服饰", "衣服").any(cat::contains) ->
                if (alt) CityFloorForm.CANTILEVER else CityFloorForm.RIBBON_GLASS
            listOf("居家", "住房", "房租").any(cat::contains) ->
                if (alt) CityFloorForm.BAY_WINDOW else CityFloorForm.TERRACE
            listOf("娱乐", "休闲", "旅游", "旅行", "酒店").any(cat::contains) ->
                if (alt) CityFloorForm.COLONNADE else CityFloorForm.CANTILEVER
            listOf("医疗", "健康", "教育", "学习", "书", "培训").any(cat::contains) ->
                if (alt) CityFloorForm.BAY_WINDOW else CityFloorForm.RIBBON_GLASS
            listOf("礼", "人情", "社交").any(cat::contains) ->
                if (alt) CityFloorForm.TERRACE else CityFloorForm.BAY_WINDOW
            else -> {
                val pool = listOf(
                    CityFloorForm.BAY_WINDOW,
                    CityFloorForm.TERRACE,
                    CityFloorForm.CANTILEVER,
                    CityFloorForm.RIBBON_GLASS,
                    CityFloorForm.COLONNADE,
                )
                pool[abs(cat.hashCode() + index * 3 + style.ordinal) % pool.size]
            }
        }
    }

    fun marker(month: YearMonth, day: Int): ScenePoint {
        val center = CalendarProjection.dayCenter(month, day)
        return center.copy(x = center.x + .24f, y = center.y + .25f, z = .025f)
    }
}

internal data class CityLayer(val floor: CityFloor, val bottom: Float, val top: Float)
