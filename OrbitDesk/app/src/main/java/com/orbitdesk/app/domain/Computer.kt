package com.orbitdesk.app.domain

data class Computer(
    val host: String = "",
    val port: String = "3389",
    val user: String = "",
    val display: DisplayPlan = DisplayPlan(),
    val desktopScale: Int = 0
) {
    companion object {
        // Zero requests no client DPI override. Windows selects its own session scale.
        val scales = listOf(0, 100, 125, 150, 175, 200)
    }
    val width get() = display.width
    val height get() = display.height
    val address get() = if (':' in host) "[$host]:$port" else "$host:$port"
    val id get() = address.lowercase() + "/" + user.lowercase()
    val domain get() = user.substringBefore('\\', "")
    val login get() = user.substringAfter('\\')

    fun clean() = copy(
        host = host.trim().removeSurrounding("[", "]"),
        port = port.trim().toIntOrNull()?.toString() ?: port.trim(),
        user = user.trim()
    )

    fun problem(): String? = when {
        host.isEmpty() -> "请填写电脑名称或 IP 地址"
        host.length > 253 || !host.matches(Regex("""[\p{L}\p{N}_.:-]+""")) ->
            "地址只需主机名或 IP，端口请单独填写"
        ':' in host && (host.count { it == ':' } !in 2..7 || !host.matches(Regex("[0-9a-fA-F:.]+"))) ->
            "请检查 IPv6 地址，端口请单独填写"
        host.matches(Regex("""[0-9.]+""")) && (host.split('.').size != 4 ||
            host.split('.').any { it.toIntOrNull() !in 0..255 }) -> "请检查 IPv4 地址"
        port.toIntOrNull() !in 1..65535 -> "端口应在 1 到 65535 之间"
        login.isBlank() -> "请填写 Windows 用户名"
        !display.valid -> "请检查每屏尺寸，桌面总像素不能超过 4K"
        desktopScale !in scales -> "请选择有效的 Windows 缩放比例"
        user.length > 256 || user.count { it == '\\' } > 1 ||
            user.startsWith('\\') || user.any { it.isISOControl() } -> "请检查用户名或域名"
        else -> null
    }
}

data class Pixel(val left: Int, val top: Int)

class Viewport(
    val width: Int, val height: Int, viewWidth: Float, viewHeight: Float,
    readingCenter: Pixel? = null, val firstColumn: Int = 0
) {
    val scale = minOf(viewWidth / width, viewHeight / height) * if (readingCenter == null) 1f else 2f
    private val localLeft = origin(viewWidth, width, readingCenter?.left?.minus(firstColumn))
    val left = localLeft - firstColumn * scale
    val top = origin(viewHeight, height, readingCenter?.top)
    val visibleWidth = minOf(viewWidth, width * scale)
    val visibleHeight = minOf(viewHeight, height * scale)
    val visibleLeft = maxOf(0f, localLeft)
    val visibleTop = maxOf(0f, top)
    val startColumn get() = firstColumn + if (scale > 0) maxOf(0f, -localLeft / scale) else 0f
    val startRow get() = if (scale > 0) maxOf(0f, -top / scale) else 0f

    private fun origin(length: Float, pixels: Int, focus: Int?): Float {
        val space = length - pixels * scale
        if (space >= 0 || focus == null) return space / 2
        return (length / 2 - (focus + .5f) * scale).coerceIn(space, 0f)
    }

    fun mapCenter(xFraction: Float, yFraction: Float) = Pixel(
        firstColumn + (width * xFraction).toInt().coerceIn(0, width - 1),
        (height * yFraction).toInt().coerceIn(0, height - 1)
    )

    fun position(horizontal: Float, vertical: Float, dragging: Boolean): Pixel? {
        if (scale <= 0 || !horizontal.isFinite() || !vertical.isFinite()) return null
        val column = (horizontal - localLeft) / scale
        val row = (vertical - top) / scale
        if (!dragging && (column < 0 || row < 0 || column >= width || row >= height)) return null
        return Pixel(firstColumn + column.toInt().coerceIn(0, width - 1), row.toInt().coerceIn(0, height - 1))
    }
}

enum class PinState { FIRST, TRUSTED, CHANGED, INVALID }

fun comparePin(known: String?, presented: String): PinState = when {
    presented.isBlank() -> PinState.INVALID
    known.isNullOrBlank() -> PinState.FIRST
    known == presented -> PinState.TRUSTED
    else -> PinState.CHANGED
}
