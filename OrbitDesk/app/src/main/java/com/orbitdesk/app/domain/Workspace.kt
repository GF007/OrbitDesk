package com.orbitdesk.app.domain

/** RDP units are desktop pixels. Spatial window bounds never change a display request. */
data class DisplayPlan(val width: Int = 1920, val height: Int = 1080, val screens: Int = 1) {
    val span get() = width * screens
    val valid get() = screens in 1..2 && width in 640..8192 && width % 2 == 0 &&
        height in 480..4096 && span <= 8192 && span.toLong() * height <= 8_294_400L
    val summary get() = "${width} × ${height}" + if (screens == 2) "  ·  双屏" else "  ·  单屏"

    companion object {
        val HD = DisplayPlan(1280, 720)

        // Require a primary at (0,0) and an adjacent right monitor of equal size.
        // A wide bitmap alone is insufficient evidence of two Windows monitors.
        fun fromServer(data: IntArray): DisplayPlan? {
            if (data.size != 5 && data.size != 10) return null
            val primary = if (data[4] == 1) 0 else if (data.size == 10 && data[9] == 1) 5 else return null
            if (data[primary] != 0 || data[primary + 1] != 0) return null
            val plan = DisplayPlan(data[primary + 2], data[primary + 3], data.size / 5)
            if (!plan.valid) return null
            if (plan.screens == 2) {
                val other = 5 - primary
                if (data[other] != plan.width || data[other + 1] != 0 ||
                    data[other + 2] != plan.width || data[other + 3] != plan.height || data[other + 4] != 0)
                    return null
            }
            return plan
        }
    }
}

data class WindowSize(val width: Int, val height: Int) {
    val valid get() = width in 904..2400 && height in 560..1600
}

data class Workspace(
    val display: DisplayPlan, val separate: Boolean = false, val center: Pixel? = null,
    val main: WindowSize? = null, val side: WindowSize? = null
) {
    fun encode() = listOf(2, display.width, display.height, display.screens,
        if (separate) 1 else 0, center?.left ?: -1, center?.top ?: -1,
        main?.width ?: 0, main?.height ?: 0, side?.width ?: 0, side?.height ?: 0).joinToString(",")

    companion object {
        fun decode(value: String?): Workspace? {
            if (value == null || value.length > 80) return null
            val v = value.split(',').map { it.toIntOrNull() ?: return null }
            if (!(v.size == 7 && v[0] == 1 || v.size == 11 && v[0] == 2) || v[4] !in 0..1) return null
            val plan = DisplayPlan(v[1], v[2], v[3])
            if (!plan.valid || (v[4] == 1 && plan.screens != 2)) return null
            val center = when {
                v[5] == -1 && v[6] == -1 -> null
                v[4] == 0 && v[5] in 0 until plan.span && v[6] in 0 until plan.height -> Pixel(v[5], v[6])
                else -> return null
            }
            fun size(i: Int) = if (i >= v.size) null else WindowSize(v[i], v[i + 1]).takeIf { it.valid }
            return Workspace(plan, v[4] == 1, center, size(7), if (v[4] == 1) size(9) else null)
        }
    }
}

enum class DesktopAction(val label: String, vararg val codes: Int) {
    OVERVIEW("任务视图", 0x15b, 0x0f),
    NEW("新建桌面", 0x15b, 0x1d, 0x20),
    PREVIOUS("上一桌面", 0x15b, 0x1d, 0x14b),
    NEXT("下一桌面", 0x15b, 0x1d, 0x14d)
}

/** A delayed loss of focus from one surface must never release the other surface's keys. */
class InputOwner(private val release: () -> Unit) {
    private var current: Any? = null
    fun owns(surface: Any) = current === surface
    fun take(surface: Any) {
        if (owns(surface)) return
        clear()
        current = surface
    }
    fun drop(surface: Any) {
        if (owns(surface)) clear()
    }
    fun clear() {
        if (current != null) release()
        current = null
    }
}
