package com.orbitdesk.app.domain

import kotlin.math.*

enum class RowStyle(val label: String) { FLAT("平直"), GENTLE("微弧"), WRAP("环绕") }

data class PanelPose(val x: Float, val y: Float, val z: Float, val yaw: Float, val pitch: Float, val width: Float)

/** Camera-local meters, looking down -Z. Angles are radians. The monitor at (0,0)
 * in the RDP session remains the first panel, including in a three-screen arc. */
data class OfficeGeometry(
    val style: RowStyle = RowStyle.GENTLE,
    val distanceCm: Int = 155,
    val widthCm: Int = 106,
    val wingPercent: Int = 100,
    val liftCm: Int = 0
) {
    val valid get() = distanceCm in 110..230 && widthCm in 75..130 &&
        wingPercent in 70..115 && liftCm in -25..25

    fun setHeight(cm: Int) = copy(liftCm = if (abs(cm) <= 2) 0 else cm.coerceIn(-25, 25))

    fun panel(count: Int, index: Int): PanelPose {
        require(valid && count in 1..3 && index in 0 until count)
        val d = distanceCm / 100f
        val w = widthCm / 100f
        val direction = (index * 2 - (count - 1)).compareTo(0).toFloat()
        if (direction == 0f) return PanelPose(0f, 0f, -d, 0f, 0f, w)
        val innerX = if (count == 3) w / 2f + .012f else .006f
        val half = if (count == 3) w * wingPercent / 200f else w / 2f
        val y = if (count == 3) liftCm / 100f else 0f
        val angle = when (style) {
            RowStyle.FLAT -> 0f
            RowStyle.GENTLE -> PI.toFloat() / 15f
            // Keep the inner edge next to the center screen while aiming the
            // panel's normal at the head. Recompute when either wing is resized.
            RowStyle.WRAP -> atan2(innerX, d) + asin(half / hypot(innerX, d))
        }
        val x = innerX + half * cos(angle)
        val z = -d + half * sin(angle)
        val pitch = if (style == RowStyle.WRAP) atan2(y, hypot(x, z)) else 0f
        return PanelPose(direction * x, y, z, -direction * angle, pitch, half * 2f)
    }
}
