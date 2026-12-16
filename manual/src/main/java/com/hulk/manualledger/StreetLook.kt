package com.hulk.manualledger

/** Gesture offsets travel with the camera, including while the route turns a corner. */
internal data class StreetLook(
    private val yaw: Float = 0f,
    private val pitch: Float = 0f,
    private val magnification: Float = 1f,
) {
    fun apply(base: StreetCamera): StreetCamera {
        if (yaw == 0f && pitch == 0f && magnification == 1f) return base
        return base.look(yaw, pitch, magnification)
    }

    fun look(dx: Float, dy: Float, zoom: Float): StreetLook {
        val scale = if (zoom.isFinite() && zoom > 0f) zoom else 1f
        return StreetLook(
            yaw = if (dx.isFinite()) (yaw + dx) % 360f else yaw,
            // A tour may start at either limit of the camera's pitch and field of view.
            pitch = if (dy.isFinite()) (pitch + dy).coerceIn(-112f, 112f) else pitch,
            magnification = (magnification * scale).coerceIn(42f / 92f, 92f / 42f),
        )
    }
}
