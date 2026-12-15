package com.orbitdesk.app.domain

class PrecisionLens(view: Viewport, target: Pixel, density: Float) {
    private val margin = minOf(16f * density, view.visibleWidth / 12, view.visibleHeight / 12)
    val side = minOf(300f * density, view.visibleWidth * .42f, view.visibleHeight - 2 * margin)
    val zoom = maxOf(view.scale * 6, 3.5f * density)
    val span = side / zoom
    val sourceLeft = (target.left + .5f - span / 2).coerceIn(view.firstColumn.toFloat(), view.firstColumn + view.width - span)
    val sourceTop = (target.top + .5f - span / 2).coerceIn(0f, view.height - span)
    private val maxColumn = view.firstColumn + view.width - 1
    private val maxRow = view.height - 1
    private val gap = span * view.scale / 2 + 24 * density
    private val center = (target.left + .5f - view.startColumn) * view.scale
    val left = view.visibleLeft + (if (center < view.visibleWidth / 2) center + gap else center - gap - side)
        .coerceIn(margin, maxOf(margin, view.visibleWidth - margin - side))
    val top = view.visibleTop + ((target.top + .5f - view.startRow) * view.scale - side / 2)
        .coerceIn(margin, maxOf(margin, view.visibleHeight - margin - side))

    fun position(horizontal: Float, vertical: Float): Pixel? {
        if (!(horizontal >= left && horizontal < left + side && vertical >= top && vertical < top + side)) return null
        return Pixel((sourceLeft + (horizontal - left) / zoom).toInt().coerceAtMost(maxColumn),
            (sourceTop + (vertical - top) / zoom).toInt().coerceAtMost(maxRow))
    }
}

fun RemoteInput.preciseClick(point: Pixel) {
    move(point)
    press(RemoteInput.LEFT, point)
    release(RemoteInput.LEFT, point)
}
