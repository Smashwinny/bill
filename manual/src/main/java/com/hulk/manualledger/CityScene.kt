package com.hulk.manualledger

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.time.YearMonth
import kotlin.math.*

internal enum class CityFaceKind {
    GROUND,
    SHADOW,
    BUILDING,
    CORNICE,
    WINDOW,
    ACCENT,
    SELECTED_RING,
}

internal data class CityFace(
    val corners: List<ScenePoint>,
    val color: Color,
    val day: Int? = null,
    val kind: CityFaceKind = CityFaceKind.BUILDING,
    val stroke: Color? = null,
)

internal data class CityScene(
    val ground: List<CityFace>,
    val shadows: List<CityFace>,
    val buildings: List<CityFace>,
)

/** Geometry stays in calendar coordinates: roads, gardens, shadows and landmarks rotate as one scene. */
internal fun buildCityScene(month: YearMonth, days: Map<Int, List<CityFloor>>, today: Int?): CityScene {
    val weeks = (month.atDay(1).dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7
    val ground = mutableListOf<CityFace>()
    val shadows = mutableListOf<CityFace>()
    val buildings = mutableListOf<CityFace>()

    // Warm architectural diorama palette for the tabletop plinth & streets.
    val plinthTop = Color(0xFFB5C2B8)
    val sidewalk = Color(0xFFECE6D8)
    val courtyard = Color(0xFFDFE8D6)
    val courtyardEmpty = Color(0xFFE7EDE0)
    val selectedPlot = Color(0xFFF3E2B3)
    val streetDash = Color(0xFFF6F7F2)
    val corniceLight = Color(0xFFF4EFE4)
    val warmWindow = Color(0xFFFFE5A3)
    val coolGlass = Color(0xFFCDE6F5)
    val gardenGreen = Color(0xFF6B9E78)

    val maximumDailyCents = days.values.maxOfOrNull(CityCalendarModel::total) ?: 0.0

    // Normalized directional sun vector (front-right-high) for crisp 3D architectural shading.
    val sunX = 0.48f
    val sunY = -0.58f
    val sunZ = 0.66f

    fun shadeFace(baseColor: Color, corners: List<ScenePoint>, isRoof: Boolean = false): Color {
        if (corners.size < 3) return baseColor
        val a = corners[0]
        val b = corners[1]
        val c = corners[2]
        val ux = b.x - a.x; val uy = b.y - a.y; val uz = b.z - a.z
        val vx = c.x - a.x; val vy = c.y - a.y; val vz = c.z - a.z
        val nx = uy * vz - uz * vy
        val ny = uz * vx - ux * vz
        val nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        val dot = ((nx * sunX + ny * sunY + nz * sunZ) / len).coerceIn(-1f, 1f)
        val avgZ = corners.sumOf { it.z.toDouble() }.toFloat() / corners.size
        val ao = ((avgZ - CityCalendarModel.GROUND_Z) / 0.35f).coerceIn(0f, 1f)
        val aoTinted = lerp(lerp(baseColor, Color(0xFF1A252C), 0.10f), baseColor, ao)
        return when {
            isRoof || nz / len > 0.75f -> lerp(aoTinted, Color(0xFFFFFCF3), 0.24f)
            dot >= 0f -> lerp(aoTinted, Color(0xFFFFF4DE), dot * 0.20f)
            else -> lerp(aoTinted, Color(0xFF1D2B38), (-dot) * 0.34f)
        }
    }

    fun strokeFor(color: Color, alpha: Float = 0.24f): Color =
        lerp(color, Color(0xFF1A242B), 0.55f).copy(alpha = alpha)

    fun quad(
        target: MutableList<CityFace>,
        points: List<ScenePoint>,
        color: Color,
        day: Int? = null,
        kind: CityFaceKind = CityFaceKind.BUILDING,
        stroke: Color? = null,
    ) {
        target += CityFace(points, color, day, kind, stroke)
    }

    fun plane(
        target: MutableList<CityFace>,
        x0: Float, y0: Float, x1: Float, y1: Float, z: Float,
        color: Color,
        day: Int? = null,
        kind: CityFaceKind = CityFaceKind.GROUND,
        stroke: Color? = null,
    ) = quad(
        target,
        listOf(ScenePoint(x0, y0, z), ScenePoint(x1, y0, z), ScenePoint(x1, y1, z), ScenePoint(x0, y1, z)),
        color, day, kind, stroke,
    )

    fun prism(
        target: MutableList<CityFace>,
        x: Float, y: Float, z0: Float, z1: Float,
        rx0: Float, ry0: Float, rx1: Float, ry1: Float,
        sides: Int,
        color: Color,
        day: Int?,
        kind: CityFaceKind = CityFaceKind.BUILDING,
        includeTop: Boolean = true,
        addStroke: Boolean = true,
        angleOffset: Double = if (sides == 4) PI / 4 else if (sides == 8) PI / 8 else 0.0,
    ) {
        if (z1 <= z0) return
        val bottom = (0 until sides).map { i ->
            val a = angleOffset + i * 2 * PI / sides
            ScenePoint(x + rx0 * cos(a).toFloat(), y + ry0 * sin(a).toFloat(), z0)
        }
        val top = (0 until sides).map { i ->
            val a = angleOffset + i * 2 * PI / sides
            ScenePoint(x + rx1 * cos(a).toFloat(), y + ry1 * sin(a).toFloat(), z1)
        }
        val edgeStroke = if (addStroke) strokeFor(color, if (kind == CityFaceKind.CORNICE) 0.16f else 0.22f) else null
        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val pts = listOf(bottom[i], bottom[j], top[j], top[i])
            target += CityFace(pts, shadeFace(color, pts), day, kind, edgeStroke)
        }
        if (includeTop && (rx1 > 0.002f || ry1 > 0.002f)) {
            target += CityFace(top, shadeFace(color, top, isRoof = true), day, kind, edgeStroke)
        }
    }

    fun regularPrism(
        target: MutableList<CityFace>,
        x: Float, y: Float, z0: Float, z1: Float,
        r0: Float, r1: Float, sides: Int, color: Color, day: Int?,
        kind: CityFaceKind = CityFaceKind.BUILDING,
        includeTop: Boolean = true,
        addStroke: Boolean = true,
    ) = prism(target, x, y, z0, z1, r0, r0, r1, r1, sides, color, day, kind, includeTop, addStroke)

    /** Adds glowing architectural window quads slightly proud of the 4-sided box facades. */
    fun addBoxWindows(
        target: MutableList<CityFace>,
        cx: Float, cy: Float,
        halfW: Float, halfD: Float,
        wz0: Float, wz1: Float,
        cols: Int,
        windowColor: Color,
        day: Int?,
        ribbon: Boolean = false,
    ) {
        if (wz1 <= wz0 || halfW < 0.05f || halfD < 0.05f) return
        val eps = 0.004f
        val frameStroke = Color(0xFF28353E).copy(alpha = 0.22f)

        fun emitFacade(
            p0x: Float, p0y: Float,
            p1x: Float, p1y: Float,
            nx: Float, ny: Float,
            shade: Float,
        ) {
            val col = lerp(windowColor, Color(0xFF2B3B48), shade)
            if (ribbon) {
                val margin = 0.08f
                val ax = p0x + (p1x - p0x) * margin + nx * eps
                val ay = p0y + (p1y - p0y) * margin + ny * eps
                val bx = p0x + (p1x - p0x) * (1f - margin) + nx * eps
                val by = p0y + (p1y - p0y) * (1f - margin) + ny * eps
                quad(
                    target,
                    listOf(ScenePoint(ax, ay, wz0), ScenePoint(bx, by, wz0), ScenePoint(bx, by, wz1), ScenePoint(ax, ay, wz1)),
                    col, day, CityFaceKind.WINDOW, frameStroke,
                )
            } else {
                val count = cols.coerceIn(1, 3)
                val gap = 0.14f
                val usable = 1f - gap * (count + 1)
                val seg = (usable / count).coerceAtLeast(0.10f)
                for (c in 0 until count) {
                    val t0 = gap + c * (seg + gap)
                    val t1 = (t0 + seg).coerceAtMost(1f - gap)
                    val ax = p0x + (p1x - p0x) * t0 + nx * eps
                    val ay = p0y + (p1y - p0y) * t0 + ny * eps
                    val bx = p0x + (p1x - p0x) * t1 + nx * eps
                    val by = p0y + (p1y - p0y) * t1 + ny * eps
                    quad(
                        target,
                        listOf(ScenePoint(ax, ay, wz0), ScenePoint(bx, by, wz0), ScenePoint(bx, by, wz1), ScenePoint(ax, ay, wz1)),
                        col, day, CityFaceKind.WINDOW, frameStroke,
                    )
                }
            }
        }

        // Front (+Y), Right (+X), Back (-Y), Left (-X)
        emitFacade(cx - halfW, cy + halfD, cx + halfW, cy + halfD, 0f, 1f, 0.16f)
        emitFacade(cx + halfW, cy - halfD, cx + halfW, cy + halfD, 1f, 0f, 0.04f)
        emitFacade(cx + halfW, cy - halfD, cx - halfW, cy - halfD, 0f, -1f, 0.02f)
        emitFacade(cx - halfW, cy + halfD, cx - halfW, cy - halfD, -1f, 0f, 0.24f)
    }

    // --- 1. Diorama Tabletop Plinth & Streets ---
    val x0 = -3.65f; val x1 = 3.65f; val y0 = -weeks / 2f - .16f; val y1 = weeks / 2f + .16f
    quad(ground, listOf(ScenePoint(x0, y0, -.26f), ScenePoint(x1, y0, -.26f), ScenePoint(x1, y0, 0f), ScenePoint(x0, y0, 0f)), Color(0xFF9EAB9B), kind = CityFaceKind.GROUND)
    quad(ground, listOf(ScenePoint(x1, y0, -.26f), ScenePoint(x1, y1, -.26f), ScenePoint(x1, y1, 0f), ScenePoint(x1, y0, 0f)), Color(0xFF839386), kind = CityFaceKind.GROUND)
    quad(ground, listOf(ScenePoint(x1, y1, -.26f), ScenePoint(x0, y1, -.26f), ScenePoint(x0, y1, 0f), ScenePoint(x1, y1, 0f)), Color(0xFFAAB7A4), kind = CityFaceKind.GROUND)
    quad(ground, listOf(ScenePoint(x0, y1, -.26f), ScenePoint(x0, y0, -.26f), ScenePoint(x0, y0, 0f), ScenePoint(x0, y1, 0f)), Color(0xFF7D8E82), kind = CityFaceKind.GROUND)
    plane(ground, x0, y0, x1, y1, 0f, plinthTop, kind = CityFaceKind.GROUND)

    // Crisp lane dashes between blocks
    for (col in 0..7) {
        val x = col - 3.5f
        for (step in 0 until weeks * 4) {
            val y = -weeks / 2f + step * .25f
            plane(ground, x - .010f, y + .05f, x + .010f, y + .15f, .005f, streetDash, kind = CityFaceKind.GROUND)
        }
    }
    for (row in 0..weeks) {
        val y = row - weeks / 2f
        for (step in 0 until 28) {
            val x = -3.5f + step * .25f
            plane(ground, x + .05f, y - .010f, x + .15f, y + .010f, .005f, streetDash, kind = CityFaceKind.GROUND)
        }
    }

    // --- 2. Calendar Tiles & Architectural Buildings ---
    val offset = month.atDay(1).dayOfWeek.value - 1
    repeat(weeks * 7) { slot ->
        val day = (slot - offset + 1).takeIf { it in 1..month.lengthOfMonth() }
        val x = slot % 7 - 3f
        val y = slot / 7 - (weeks - 1) / 2f
        val floors = if (day != null) days[day].orEmpty() else emptyList()
        val isSelected = day != null && day == today

        plane(ground, x - .44f, y - .44f, x + .44f, y + .44f, .014f, sidewalk, day, CityFaceKind.GROUND)
        val plotColor = when {
            isSelected -> selectedPlot
            floors.isNotEmpty() -> courtyard
            else -> courtyardEmpty
        }
        plane(ground, x - .39f, y - .39f, x + .39f, y + .38f, CityCalendarModel.GROUND_Z, plotColor, day, CityFaceKind.GROUND)

        if (isSelected) {
            // Crisp architectural selection border frame on the tile plane.
            val ringZ = CityCalendarModel.GROUND_Z + 0.004f
            val rColor = Color(0xFFD08C3E)
            plane(ground, x - .42f, y - .42f, x + .42f, y - .38f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            plane(ground, x - .42f, y + .37f, x + .42f, y + .41f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            plane(ground, x - .42f, y - .38f, x - .38f, y + .37f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            plane(ground, x + .38f, y - .38f, x + .42f, y + .37f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
        }

        if (day == null || floors.isEmpty()) return@repeat
        val totalHeight = CityCalendarModel.height(CityCalendarModel.total(floors), maximumDailyCents)
        if (totalHeight <= 0f) return@repeat

        val style = CityCalendarModel.style(day, totalHeight)
        val cx = x
        val cy = y - .07f
        val layers = CityCalendarModel.layers(floors, maximumDailyCents)

        // Directional cast ground shadow grounded at plot elevation.
        val shadowReach = (totalHeight * 0.24f).coerceIn(0.06f, 0.36f)
        val shadowBaseR = baseFootprintRadius(style, 0f) * 0.72f
        val shZ = CityCalendarModel.GROUND_Z + 0.002f
        val sdx = -shadowReach * 0.85f
        val sdy = shadowReach * 0.68f
        quad(
            shadows,
            listOf(
                ScenePoint(cx - shadowBaseR, cy + shadowBaseR * 0.7f, shZ),
                ScenePoint(cx + shadowBaseR * 0.7f, cy - shadowBaseR, shZ),
                ScenePoint(cx + shadowBaseR * 0.7f + sdx, cy - shadowBaseR + sdy, shZ),
                ScenePoint(cx - shadowBaseR + sdx, cy + shadowBaseR * 0.7f + sdy, shZ),
            ),
            Color(0xFF283A35).copy(alpha = 0.16f),
            day = null,
            kind = CityFaceKind.SHADOW,
        )

        // Emit each transaction as a distinct architectural floor strictly within [layer.bottom, layer.top].
        val totalFloors = layers.size
        layers.forEachIndexed { index, layer ->
            val z0 = CityCalendarModel.GROUND_Z + layer.bottom
            val z1 = CityCalendarModel.GROUND_Z + layer.top
            val h = z1 - z0
            if (h <= 0f) return@forEachIndexed

            val color = ledgerCategoryColor(layer.floor.category)
            val corniceColor = lerp(color, corniceLight, 0.62f)
            val tBottom = (layer.bottom / totalHeight).coerceIn(0f, 1f)
            val tTop = (layer.top / totalHeight).coerceIn(0f, 1f)
            val rBottom = baseFootprintRadius(style, tBottom)
            val rTop = baseFootprintRadius(style, tTop)
            val rMid = (rBottom + rTop) * 0.5f

            val form = CityCalendarModel.floorForm(layer, index, totalFloors, style)

            // Single tall transaction (e.g., big rent day) gets a multi-part landmark silhouette within [z0, z1].
            if (totalFloors == 1 && h >= 0.24f) {
                emitSingleFloorLandmark(
                    target = buildings,
                    cx = cx, cy = cy, z0 = z0, z1 = z1,
                    rBase = rBottom, style = style, form = form,
                    color = color, corniceColor = corniceColor,
                    warmWindow = warmWindow, coolGlass = coolGlass,
                    gardenGreen = gardenGreen, day = day,
                    prism = ::regularPrism,
                    boxWindows = ::addBoxWindows,
                )
                return@forEachIndexed
            }

            when (form) {
                CityFloorForm.MICRO_SLAB -> {
                    val sides = if (style == CityBuildingStyle.PAGODA) 6 else 4
                    regularPrism(buildings, cx, cy, z0, z1, rBottom, rTop, sides, color, day, addStroke = h >= 0.015f)
                }

                CityFloorForm.PODIUM -> {
                    val plinthTopZ = z0 + h * 0.20f
                    val bodyTopZ = z0 + h * 0.86f
                    val baseStone = lerp(color, Color(0xFFD8D0C2), 0.35f)
                    regularPrism(buildings, cx, cy, z0, plinthTopZ, rBottom * 1.12f, rBottom * 1.10f, 4, baseStone, day, CityFaceKind.CORNICE)
                    regularPrism(buildings, cx, cy, plinthTopZ, bodyTopZ, rBottom * 1.04f, rBottom * 1.02f, 4, color, day)
                    if (h >= 0.10f) {
                        val half = rBottom * 1.03f * 0.707f
                        addBoxWindows(buildings, cx, cy, half, half, plinthTopZ + h * 0.08f, bodyTopZ - h * 0.08f, cols = 2, windowColor = warmWindow, day = day)
                    }
                    regularPrism(buildings, cx, cy, bodyTopZ, z1, rBottom * 1.09f, rBottom * 1.09f, 4, corniceColor, day, CityFaceKind.CORNICE)
                }

                CityFloorForm.TERRACE -> {
                    val lowerTopZ = z0 + h * 0.54f
                    val deckTopZ = z0 + h * 0.63f
                    regularPrism(buildings, cx, cy, z0, lowerTopZ, rBottom * 1.03f, rBottom * 1.02f, 4, color, day)
                    if (h >= 0.11f) {
                        val half = rBottom * 1.02f * 0.707f
                        addBoxWindows(buildings, cx, cy, half, half, z0 + h * 0.12f, lowerTopZ - h * 0.10f, cols = 2, windowColor = warmWindow, day = day)
                    }
                    regularPrism(buildings, cx, cy, lowerTopZ, deckTopZ, rBottom * 1.08f, rBottom * 1.08f, 4, corniceColor, day, CityFaceKind.CORNICE)
                    // Lush rooftop terrace planter accent + stepped-back upper volume
                    regularPrism(buildings, cx, cy, deckTopZ, z1, rMid * 0.78f, rTop * 0.76f, 4, lerp(color, Color.White, 0.06f), day)
                    if (h >= 0.10f) {
                        val planterZ1 = (deckTopZ + h * 0.12f).coerceAtMost(z1)
                        val offsetP = rBottom * 0.52f
                        regularPrism(buildings, cx + offsetP, cy + offsetP, deckTopZ, planterZ1, 0.045f, 0.04f, 4, gardenGreen, day, CityFaceKind.ACCENT, addStroke = false)
                    }
                }

                CityFloorForm.CANTILEVER -> {
                    val coreTopZ = z0 + h * 0.32f
                    val boxTopZ = z0 + h * 0.90f
                    val dir = if ((day + index) % 2 == 0) 1f else -1f
                    val ox = 0.045f * dir
                    val oy = 0.030f * (if (index % 3 == 0) -1f else 1f)
                    regularPrism(buildings, cx, cy, z0, coreTopZ, rBottom * 0.76f, rBottom * 0.76f, 4, lerp(color, Color(0xFF22303A), 0.14f), day)
                    regularPrism(buildings, cx + ox, cy + oy, coreTopZ, boxTopZ, rMid * 1.06f, rMid * 1.06f, 4, color, day)
                    if (h >= 0.10f) {
                        val half = rMid * 1.06f * 0.707f
                        addBoxWindows(buildings, cx + ox, cy + oy, half, half, coreTopZ + h * 0.10f, boxTopZ - h * 0.10f, cols = 2, windowColor = coolGlass, day = day, ribbon = true)
                    }
                    regularPrism(buildings, cx + ox, cy + oy, boxTopZ, z1, rMid * 1.09f, rMid * 1.09f, 4, corniceColor, day, CityFaceKind.CORNICE)
                }

                CityFloorForm.RIBBON_GLASS -> {
                    val spandrel1 = z0 + h * 0.22f
                    val glassTop = z0 + h * 0.78f
                    val sides = if (style == CityBuildingStyle.DOME || style == CityBuildingStyle.PEARL) 8 else 4
                    regularPrism(buildings, cx, cy, z0, spandrel1, rBottom * 0.98f, rBottom * 0.98f, sides, color, day)
                    val glassColor = lerp(color, coolGlass, 0.52f)
                    regularPrism(buildings, cx, cy, spandrel1, glassTop, rMid * 0.92f, rMid * 0.92f, sides, glassColor, day, CityFaceKind.WINDOW)
                    regularPrism(buildings, cx, cy, glassTop, z1, rTop * 1.00f, rTop * 1.00f, sides, corniceColor, day, CityFaceKind.CORNICE)
                }

                CityFloorForm.BAY_WINDOW -> {
                    val bodyTop = z0 + h * 0.87f
                    regularPrism(buildings, cx, cy, z0, bodyTop, rBottom * 0.96f, rTop * 0.96f, 4, color, day)
                    // Projecting architectural bay window on the front-right facade
                    if (h >= 0.09f) {
                        val half = rMid * 0.96f * 0.707f
                        val bayZ0 = z0 + h * 0.16f
                        val bayZ1 = bodyTop - h * 0.10f
                        prism(buildings, cx + half * 0.85f, cy, bayZ0, bayZ1, 0.045f, half * 0.42f, 0.045f, half * 0.42f, 4, lerp(color, Color.White, 0.10f), day, angleOffset = 0.0)
                        addBoxWindows(buildings, cx, cy, half, half, bayZ0, bayZ1, cols = if (h >= 0.18f) 3 else 2, windowColor = warmWindow, day = day)
                    }
                    regularPrism(buildings, cx, cy, bodyTop, z1, rTop * 1.03f, rTop * 1.03f, 4, corniceColor, day, CityFaceKind.CORNICE)
                }

                CityFloorForm.COLONNADE -> {
                    val galleryTop = z0 + h * 0.84f
                    // Warm recessed gallery core
                    val coreColor = lerp(color, warmWindow, 0.34f)
                    regularPrism(buildings, cx, cy, z0, galleryTop, rMid * 0.74f, rMid * 0.74f, 4, coreColor, day, CityFaceKind.WINDOW)
                    // 4 crisp structural corner columns
                    val colOffset = rMid * 0.64f
                    val colR = (rMid * 0.13f).coerceIn(0.024f, 0.045f)
                    val pierColor = lerp(color, corniceLight, 0.30f)
                    for (sx in listOf(-1f, 1f)) {
                        for (sy in listOf(-1f, 1f)) {
                            regularPrism(buildings, cx + sx * colOffset, cy + sy * colOffset, z0, galleryTop, colR, colR, 4, pierColor, day)
                        }
                    }
                    regularPrism(buildings, cx, cy, galleryTop, z1, rTop * 1.04f, rTop * 1.04f, 4, corniceColor, day, CityFaceKind.CORNICE)
                }

                CityFloorForm.CROWN -> {
                    emitArchitecturalCrown(
                        target = buildings,
                        cx = cx, cy = cy, z0 = z0, z1 = z1,
                        rBase = rBottom, style = style,
                        color = color, corniceColor = corniceColor,
                        warmWindow = warmWindow, gardenGreen = gardenGreen,
                        day = day,
                        prism = ::regularPrism,
                    )
                }
            }
        }
    }

    return CityScene(ground, shadows, buildings)
}

/** Smooth architectural taper from podium to skyline crown; even low-spend days keep a crisp pavilion footprint. */
private fun baseFootprintRadius(style: CityBuildingStyle, normalizedZ: Float): Float {
    val t = normalizedZ.coerceIn(0f, 1f)
    return when (style) {
        CityBuildingStyle.TREE -> 0.25f - 0.04f * t
        CityBuildingStyle.HOUSE -> 0.30f - 0.05f * t
        CityBuildingStyle.PAVILION -> 0.31f - 0.06f * t
        CityBuildingStyle.TERRACE -> 0.34f - 0.11f * t
        CityBuildingStyle.DOME -> 0.31f - 0.07f * t
        CityBuildingStyle.PAGODA -> 0.33f - 0.11f * t
        CityBuildingStyle.PEARL -> 0.34f - 0.13f * t
    }
}

private fun emitArchitecturalCrown(
    target: MutableList<CityFace>,
    cx: Float, cy: Float, z0: Float, z1: Float,
    rBase: Float, style: CityBuildingStyle,
    color: Color, corniceColor: Color,
    warmWindow: Color, gardenGreen: Color,
    day: Int?,
    prism: (MutableList<CityFace>, Float, Float, Float, Float, Float, Float, Int, Color, Int?, CityFaceKind, Boolean, Boolean) -> Unit,
) {
    val h = z1 - z0
    when (style) {
        CityBuildingStyle.PAGODA, CityBuildingStyle.PAVILION -> {
            val eavesZ = z0 + h * 0.45f
            val atticZ = z0 + h * 0.78f
            val sides = if (style == CityBuildingStyle.PAGODA) 6 else 4
            prism(target, cx, cy, z0, eavesZ, rBase * 0.96f, rBase * 1.12f, sides, color, day, CityFaceKind.BUILDING, true, true)
            prism(target, cx, cy, eavesZ, atticZ, rBase * 0.72f, rBase * 0.56f, sides, lerp(color, warmWindow, 0.25f), day, CityFaceKind.WINDOW, true, true)
            prism(target, cx, cy, atticZ, z1, rBase * 0.28f, 0.01f, sides, corniceColor, day, CityFaceKind.CORNICE, false, true)
        }
        CityBuildingStyle.DOME, CityBuildingStyle.PEARL -> {
            val drumZ = z0 + h * 0.38f
            val domeZ = z0 + h * 0.84f
            prism(target, cx, cy, z0, drumZ, rBase * 0.92f, rBase * 0.92f, 8, lerp(color, warmWindow, 0.22f), day, CityFaceKind.WINDOW, true, true)
            prism(target, cx, cy, drumZ, domeZ, rBase * 0.88f, rBase * 0.34f, 8, color, day, CityFaceKind.BUILDING, true, true)
            prism(target, cx, cy, domeZ, z1, rBase * 0.16f, 0.008f, 8, corniceColor, day, CityFaceKind.CORNICE, false, true)
        }
        else -> {
            val parapetZ = z0 + h * 0.55f
            val lanternZ = z0 + h * 0.90f
            prism(target, cx, cy, z0, parapetZ, rBase * 0.98f, rBase * 0.98f, 4, color, day, CityFaceKind.BUILDING, true, true)
            prism(target, cx, cy, parapetZ, lanternZ, rBase * 0.64f, rBase * 0.58f, 4, lerp(color, warmWindow, 0.38f), day, CityFaceKind.WINDOW, true, true)
            prism(target, cx, cy, lanternZ, z1, rBase * 0.68f, rBase * 0.45f, 4, corniceColor, day, CityFaceKind.CORNICE, true, true)
            if (h >= 0.12f) {
                val pZ1 = (parapetZ + h * 0.14f).coerceAtMost(z1)
                prism(target, cx - rBase * 0.48f, cy + rBase * 0.48f, parapetZ, pZ1, 0.042f, 0.038f, 4, gardenGreen, day, CityFaceKind.ACCENT, true, false)
            }
        }
    }
}

/** Gives even a single high-spend transaction (e.g. monthly rent) a complete architectural tower with podium, shaft, and crown. */
private fun emitSingleFloorLandmark(
    target: MutableList<CityFace>,
    cx: Float, cy: Float, z0: Float, z1: Float,
    rBase: Float, style: CityBuildingStyle, form: CityFloorForm,
    color: Color, corniceColor: Color,
    warmWindow: Color, coolGlass: Color, gardenGreen: Color,
    day: Int?,
    prism: (MutableList<CityFace>, Float, Float, Float, Float, Float, Float, Int, Color, Int?, CityFaceKind, Boolean, Boolean) -> Unit,
    boxWindows: (MutableList<CityFace>, Float, Float, Float, Float, Float, Float, Int, Color, Int?, Boolean) -> Unit,
) {
    val h = z1 - z0
    val podiumTop = z0 + h * 0.22f
    val midTop = z0 + h * 0.56f
    val upperTop = z0 + h * 0.80f

    // 1. Podium base
    val baseStone = lerp(color, Color(0xFFDCD5C7), 0.30f)
    prism(target, cx, cy, z0, podiumTop, rBase * 1.08f, rBase * 1.04f, 4, baseStone, day, CityFaceKind.CORNICE, true, true)

    // 2. Lower shaft with architectural windows
    val sides = if (style == CityBuildingStyle.DOME || style == CityBuildingStyle.PEARL) 8 else if (style == CityBuildingStyle.PAGODA) 6 else 4
    prism(target, cx, cy, podiumTop, midTop, rBase * 0.96f, rBase * 0.92f, sides, color, day, CityFaceKind.BUILDING, true, true)
    if (sides == 4) {
        val half = rBase * 0.94f * 0.707f
        val isRibbon = form == CityFloorForm.RIBBON_GLASS || form == CityFloorForm.CANTILEVER
        boxWindows(target, cx, cy, half, half, podiumTop + h * 0.06f, midTop - h * 0.06f, 2, if (isRibbon) coolGlass else warmWindow, day, isRibbon)
    }

    // 3. Stepped setback terrace / sky-gallery band
    val setbackColor = if (form == CityFloorForm.RIBBON_GLASS) lerp(color, coolGlass, 0.45f) else color
    prism(target, cx, cy, midTop, upperTop, rBase * 0.80f, rBase * 0.76f, sides, setbackColor, day, if (form == CityFloorForm.RIBBON_GLASS) CityFaceKind.WINDOW else CityFaceKind.BUILDING, true, true)
    if (sides == 4) {
        val half = rBase * 0.78f * 0.707f
        boxWindows(target, cx, cy, half, half, midTop + h * 0.05f, upperTop - h * 0.05f, 2, warmWindow, day, false)
    }

    // 4. Architectural crown strictly capped at z1
    emitArchitecturalCrown(
        target = target, cx = cx, cy = cy, z0 = upperTop, z1 = z1,
        rBase = rBase * 0.76f, style = style,
        color = color, corniceColor = corniceColor,
        warmWindow = warmWindow, gardenGreen = gardenGreen,
        day = day, prism = prism,
    )
}
