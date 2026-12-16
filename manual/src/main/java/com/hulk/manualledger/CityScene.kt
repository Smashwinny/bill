package com.hulk.manualledger

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.time.YearMonth
import kotlin.math.*

internal enum class CityFaceKind {
    GROUND,
    SIDEWALK,
    SHADOW,
    BUILDING,
    CORNICE,
    SELECTED_RING,
}

internal data class CityFace(
    val corners: List<ScenePoint>,
    val color: Color,
    val day: Int? = null,
    val kind: CityFaceKind = CityFaceKind.BUILDING,
    val layer: CityLayer? = null,
)

internal class CitySelection(val center: ScenePoint, val faces: List<CityFace>)

internal data class CityScene(
    val ground: List<CityFace>,
    val shadows: List<CityFace>,
    val buildings: List<CityFace>,
    val selections: Map<Int, CitySelection> = emptyMap(),
) {
    /** Apply to the unselected month. Only the overview needs a new list of ground faces. */
    fun withSelection(day: Int?): CityScene {
        val selection = day?.let(selections::get) ?: return this
        return copy(ground = ground + selection.faces)
    }
}

/** Geometry stays in calendar coordinates: roads, gardens, shadows and landmarks rotate as one scene. */
internal fun buildCityScene(month: YearMonth, days: Map<Int, List<CityFloor>>, today: Int?): CityScene {
    val weeks = (month.atDay(1).dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7
    val ground = mutableListOf<CityFace>()
    val selections = mutableMapOf<Int, CitySelection>()
    val shadows = mutableListOf<CityFace>()
    val buildings = mutableListOf<CityFace>()

    // Warm architectural diorama palette for the tabletop plinth & streets.
    val plinthTop = Color(0xFF738892)
    val sidewalk = Color(0xFFF1E1C3)
    val courtyard = Color(0xFFBECFB8)
    val courtyardEmpty = Color(0xFFD4DFCF)
    val selectedPlot = Color(0xFFF3E2B3)
    val streetDash = Color(0xFFF6F7F2)
    val maximumDailyCents = days.values.maxOfOrNull(CityCalendarModel::total) ?: 0.0

    // Normalized directional sun vector (front-right-high) for crisp 3D architectural shading.
    val sunX = 0.78f
    val sunY = -0.42f
    val sunZ = 0.46f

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
            dot >= 0f -> lerp(aoTinted, Color(0xFFFFF4DE), dot * 0.27f)
            else -> lerp(aoTinted, Color(0xFF1D2B38), (-dot) * 0.47f)
        }
    }

    fun quad(
        target: MutableList<CityFace>,
        points: List<ScenePoint>,
        color: Color,
        day: Int? = null,
        kind: CityFaceKind = CityFaceKind.BUILDING,
        layer: CityLayer? = null,
    ) {
        target += CityFace(points, color, day, kind, layer)
    }

    fun plane(
        target: MutableList<CityFace>,
        x0: Float, y0: Float, x1: Float, y1: Float, z: Float,
        color: Color,
        day: Int? = null,
        kind: CityFaceKind = CityFaceKind.GROUND,
    ) = quad(
        target,
        listOf(ScenePoint(x0, y0, z), ScenePoint(x1, y0, z), ScenePoint(x1, y1, z), ScenePoint(x0, y1, z)),
        color, day, kind,
    )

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

        plane(ground, x - .44f, y - .44f, x + .44f, y + .44f, .014f, sidewalk, day, CityFaceKind.SIDEWALK)
        val plotColor = if (floors.isNotEmpty()) courtyard else courtyardEmpty
        plane(ground, x - .39f, y - .39f, x + .39f, y + .38f, CityCalendarModel.GROUND_Z, plotColor, day, CityFaceKind.GROUND)

        if (day != null) {
            val overlay = mutableListOf(ground.last().copy(color = selectedPlot))
            // Crisp architectural selection border frame on the tile plane.
            val ringZ = CityCalendarModel.GROUND_Z + 0.004f
            val rColor = Color(0xFFD08C3E)
            plane(overlay, x - .42f, y - .42f, x + .42f, y - .38f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            plane(overlay, x - .42f, y + .37f, x + .42f, y + .41f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            plane(overlay, x - .42f, y - .38f, x - .38f, y + .37f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            plane(overlay, x + .38f, y - .38f, x + .42f, y + .37f, ringZ, rColor, day, CityFaceKind.SELECTED_RING)
            selections[day] = CitySelection(ScenePoint(x, y), overlay)
        }

        if (day == null || floors.isEmpty()) return@repeat
        val totalHeight = CityCalendarModel.height(CityCalendarModel.total(floors), maximumDailyCents)
        if (totalHeight <= 0f) return@repeat

        val style = CityCalendarModel.style(day, totalHeight)
        val cx = x
        val cy = y - .07f
        val profile = buildingProfile(style)
        val sides = when (style) {
            CityBuildingStyle.HOUSE, CityBuildingStyle.PAVILION, CityBuildingStyle.TERRACE -> 4
            CityBuildingStyle.PAGODA -> 6
            else -> 12
        }
        val angle = if (sides == 4) PI / 4 else 0.0
        fun ring(z: Float, radius: Float) = List(sides) { i ->
            val a = angle + i * 2 * PI / sides
            ScenePoint(cx + radius * cos(a).toFloat(), cy + radius * sin(a).toFloat(), CityCalendarModel.GROUND_Z + z)
        }
        // Project the full silhouette onto the plaza, including the overhang of a crown.
        val footprint = profile.flatMap { (t, r) ->
            val reach = minOf(1.08f, totalHeight * t * .72f)
            ring(0f, r).map { it.copy(x = it.x - reach, y = it.y + reach * .54f, z = .022f) }
        }
        quad(shadows, convexOutline(footprint), Color(0x55203548), null, CityFaceKind.SHADOW)
        val layers = CityCalendarModel.layers(floors, maximumDailyCents)
        val segments = profile.zipWithNext()
        for (layer in layers) {
            if (layer.top <= layer.bottom) continue
            val color = ledgerCategoryColor(layer.floor.category)
            for ((a, b) in segments) {
                val start = a.first * totalHeight
                val end = b.first * totalHeight
                val lower = maxOf(layer.bottom, start)
                val upper = minOf(layer.top, end)
                val ledge = start == end && start > layer.bottom && start <= layer.top
                if (upper <= lower && !ledge) continue
                fun radius(z: Float) = a.second + (b.second - a.second) *
                    ((z - start) / (end - start)).coerceIn(0f, 1f)
                val bottom = ring(lower, if (ledge) a.second else radius(lower))
                val top = ring(upper, if (ledge) b.second else radius(upper))
                for (i in 0 until sides) {
                    val j = (i + 1) % sides
                    val points = listOf(bottom[i], bottom[j], top[j], top[i])
                    quad(buildings, points, shadeFace(color, points), day,
                        if (ledge) CityFaceKind.CORNICE else CityFaceKind.BUILDING, layer)
                }
                if (upper == totalHeight && b.second > .001f) {
                    quad(buildings, top, shadeFace(color, top, true), day, layer = layer)
                }
            }
        }
    }
    return CityScene(ground, shadows, buildings, selections).withSelection(today)
}

private fun convexOutline(points: List<ScenePoint>): List<ScenePoint> {
    val sorted = points.distinct().sortedWith(compareBy<ScenePoint> { it.x }.thenBy { it.y })
    fun hull(sequence: List<ScenePoint>): List<ScenePoint> {
        val edge = mutableListOf<ScenePoint>()
        for (p in sequence) {
            while (edge.size >= 2) {
                val a = edge[edge.lastIndex - 1]
                val b = edge.last()
                if ((b.x - a.x) * (p.y - a.y) > (b.y - a.y) * (p.x - a.x)) break
                edge.removeAt(edge.lastIndex)
            }
            edge.add(p)
        }
        return edge.dropLast(1)
    }
    return hull(sorted) + hull(sorted.asReversed())
}

/** Normalized height/radius pairs; all ornaments are contained in 0..1. */
private fun buildingProfile(style: CityBuildingStyle): List<Pair<Float, Float>> = when (style) {
    CityBuildingStyle.TREE -> listOf(0f to .028f, .14f to .028f, .14f to .15f,
        .55f to .07f, .55f to .12f, 1f to 0f)
    CityBuildingStyle.HOUSE -> listOf(0f to .30f, .70f to .30f, .70f to .36f, 1f to 0f)
    CityBuildingStyle.PAVILION -> listOf(0f to .28f, .65f to .28f, .65f to .36f,
        .83f to .15f, .83f to .23f, 1f to 0f)
    CityBuildingStyle.TERRACE -> listOf(0f to .34f, .45f to .34f, .45f to .27f,
        .78f to .27f, .78f to .19f, 1f to .19f)
    CityBuildingStyle.DOME -> listOf(0f to .25f) + (0..8).map { ring ->
        val t = ring / 8f
        (.72f + .28f * t) to (.25f * sqrt(1f - t * t))
    }
    CityBuildingStyle.PAGODA -> buildList {
        for (tier in 0..4) {
            val t = tier * .17f
            val radius = .28f - tier * .025f
            add(t to radius * .75f)
            add(t + .13f to radius * .75f)
            add(t + .13f to radius)
            add((tier + 1) * .17f to radius * .65f)
        }
        add(.85f to .17f); add(.95f to .02f); add(1f to 0f)
    }
    CityBuildingStyle.PEARL -> buildList {
        // Keep a narrow shaft between two circular observation decks and a distinct antenna.
        fun globe(center: Float, radius: Float) {
            for (i in -7..7) {
                val angle = i * PI / 16
                add((center + radius * sin(angle).toFloat() / CityCalendarModel.MAX_HEIGHT) to
                    maxOf(.047f, radius * cos(angle).toFloat()))
            }
        }
        add(0f to .185f); add(.12f to .072f); add(.16f to .065f)
        globe(.28f, .255f)
        add(.395f to .057f); add(.62f to .048f)
        globe(.72f, .19f)
        add(.805f to .035f); add(.86f to .024f)
        add(.86f to .055f); add(.89f to .052f); add(.90f to .014f); add(1f to .004f)
    }
}
