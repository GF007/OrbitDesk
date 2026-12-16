package com.orbitdesk.app.domain

/** RDP units are desktop pixels. Spatial window bounds never change a display request. */
data class DisplayPlan(val width: Int = 1920, val height: Int = 1080, val screens: Int = 1) {
    val span get() = width * screens
    val valid get() = screens in 1..3 && width in 640..8192 && width % 2 == 0 &&
        height in 480..4096 && span <= 8192 && span.toLong() * height <= 8_294_400L
    val screenLabel get() = when (screens) { 3 -> "三屏"; 2 -> "双屏"; else -> "单屏" }
    val summary get() = "${width} × ${height}  ·  $screenLabel"

    companion object {
        val HD = DisplayPlan(1280, 720)

        // Never infer a monitor count from a wide bitmap. Require the full, contiguous row.
        fun fromServer(data: IntArray): DisplayPlan? {
            if (data.size !in 5..15 || data.size % 5 != 0) return null
            val plan = DisplayPlan(data[2], data[3], data.size / 5)
            if (!plan.valid) return null
            val seen = BooleanArray(plan.screens)
            for (i in data.indices step 5) {
                val x = data[i]
                val slot = x / plan.width
                if (slot !in seen.indices || seen[slot] || x != slot * plan.width || data[i + 1] != 0 ||
                    data[i + 2] != plan.width || data[i + 3] != plan.height ||
                    data[i + 4] != (if (slot == 0) 1 else 0)) return null
                seen[slot] = true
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
    val main: WindowSize? = null, val side: WindowSize? = null,
    val geometry: OfficeGeometry = OfficeGeometry(), val spatial: Boolean = false
) {
    fun encode() = listOf(3, display.width, display.height, display.screens,
        if (separate) 1 else 0, center?.left ?: -1, center?.top ?: -1,
        main?.width ?: 0, main?.height ?: 0, side?.width ?: 0, side?.height ?: 0,
        geometry.style.ordinal, geometry.distanceCm, geometry.widthCm, geometry.wingPercent,
        geometry.liftCm, if (spatial) 1 else 0).joinToString(",")

    companion object {
        fun decode(value: String?): Workspace? {
            if (value == null || value.length > 112) return null
            val v = value.split(',').map { it.toIntOrNull() ?: return null }
            if (!(v.size == 7 && v[0] == 1 || v.size == 11 && v[0] == 2 ||
                    v.size in 16..17 && v[0] == 3) || v[4] !in 0..1) return null
            val plan = DisplayPlan(v[1], v[2], v[3])
            if (!plan.valid || (v[4] == 1 && plan.screens != 2)) return null
            val center = when {
                v[5] == -1 && v[6] == -1 -> null
                v[4] == 0 && v[5] in 0 until plan.span && v[6] in 0 until plan.height -> Pixel(v[5], v[6])
                else -> return null
            }
            fun size(i: Int) = if (i >= v.size) null else WindowSize(v[i], v[i + 1]).takeIf { it.valid }
            val geometry = if (v[0] == 3) OfficeGeometry(
                RowStyle.entries.getOrNull(v[11]) ?: return null, v[12], v[13], v[14], v[15])
            else OfficeGeometry()
            if (!geometry.valid) return null
            val spatial = v.getOrNull(16) ?: 0
            if (spatial !in 0..1 || spatial == 1 && (v[4] == 1 || center != null)) return null
            return Workspace(plan, v[4] == 1, center, size(7), if (v[4] == 1) size(9) else null, geometry,
                spatial == 1)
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
