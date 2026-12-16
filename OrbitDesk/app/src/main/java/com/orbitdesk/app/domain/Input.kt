package com.orbitdesk.app.domain

interface InputTarget {
    fun pointer(flags: Int, horizontal: Int, vertical: Int)
    fun key(scanCode: Int, down: Boolean)
    fun unicode(unit: Int, down: Boolean)
}

class RemoteInput(private val target: InputTarget) {
    private val held = mutableSetOf<Int>()
    private val buttons = mutableSetOf<Int>()
    private var horizontalScroll = 0f
    private var verticalScroll = 0f
    var reverseWheel = false
        set(value) {
            if (field != value) verticalScroll = 0f
            field = value
        }
    private var positioned = false
    var cursor = Pixel(0, 0)
        private set
    var lastClick: Pixel? = null
        private set
    val dragging get() = buttons.isNotEmpty()

    fun key(code: Int, down: Boolean) {
        if (down) held.add(code) else if (!held.remove(code)) return
        target.key(code, down)
    }

    fun text(value: String) {
        value.forEach { unit ->
            target.unicode(unit.code, true)
            target.unicode(unit.code, false)
        }
    }

    fun shortcut(vararg keys: Int) {
        val extra = keys.filterNot { it in held }.distinct()
        extra.forEach { key(it, true) }
        extra.asReversed().forEach { key(it, false) }
    }

    fun move(point: Pixel) {
        positioned = true
        cursor = point
        target.pointer(MOVE, point.left, point.top)
    }

    fun track(point: Pixel) {
        if (!positioned || point != cursor) move(point)
    }

    fun press(button: Int, point: Pixel) {
        if (!buttons.add(button)) return
        positioned = true
        cursor = point
        lastClick = point
        target.pointer(button or DOWN, point.left, point.top)
    }

    fun release(button: Int, point: Pixel = cursor) {
        if (!buttons.remove(button)) return
        if (cursor != point) move(point)
        target.pointer(button, point.left, point.top)
    }

    fun syncButtons(mask: Int, point: Pixel) {
        for (button in POINTER_BUTTONS) {
            if (mask and button == 0) release(button, point)
        }
        for (button in POINTER_BUTTONS) {
            if (mask and button != 0) press(button, point)
        }
    }

    fun dragBetween(start: Pixel, end: Pixel) {
        if (dragging || (kotlin.math.abs(start.left - end.left) < 4 && kotlin.math.abs(start.top - end.top) < 4)) return
        move(start)
        press(LEFT, start)
        try {
            move(end)
        } finally {
            release(LEFT)
        }
    }

    /** 横轴正值向右并发送 RDP +120，纵轴正值向下并发送 RDP -120。 */
    fun scroll(horizontal: Float, vertical: Float, point: Pixel) {
        val hasHorizontal = horizontal.isFinite() && horizontal != 0f
        val hasVertical = vertical.isFinite() && vertical != 0f
        if (!hasHorizontal && !hasVertical) return

        track(point)
        if (hasHorizontal) {
            horizontalScroll = emitScroll(horizontalScroll + horizontal, HWHEEL, false, point)
        }
        if (hasVertical) {
            verticalScroll = emitScroll(verticalScroll + vertical, WHEEL, !reverseWheel, point)
        }
    }

    /** 兼容旧纵轴输入：正值下滚并发送 RDP -120，负值上滚并发送 RDP +120。 */
    fun scroll(delta: Float, point: Pixel) {
        if (!delta.isFinite() || delta == 0f) return
        move(point)
        target.pointer(WHEEL or wheelRotation((delta < 0f) != reverseWheel), point.left, point.top)
    }

    fun releaseAll() {
        buttons.toList().forEach { release(it) }
        held.toList().asReversed().forEach { key(it, false) }
        horizontalScroll = 0f
        verticalScroll = 0f
        positioned = false
    }

    private fun emitScroll(total: Float, axis: Int, invert: Boolean, point: Pixel): Float {
        if (!total.isFinite()) return 0f
        val turns = total.toInt()
        val limitedTurns = turns.coerceIn(-MAX_WHEEL_STEPS, MAX_WHEEL_STEPS)
        if (limitedTurns != 0) {
            val protocolPositive = (limitedTurns > 0) != invert
            repeat(kotlin.math.abs(limitedTurns)) {
                target.pointer(axis or wheelRotation(protocolPositive), point.left, point.top)
            }
        }
        return if (turns == limitedTurns) total - turns else total % 1f
    }

    private fun wheelRotation(positive: Boolean): Int {
        return if (positive) WHEEL_DELTA else WHEEL_NEGATIVE_ROTATION
    }

    companion object {
        const val MOVE = 0x0800
        const val DOWN = 0x8000
        const val LEFT = 0x1000
        const val RIGHT = 0x2000
        const val MIDDLE = 0x4000
        private val POINTER_BUTTONS = intArrayOf(LEFT, RIGHT, MIDDLE)
        const val WHEEL = 0x0200
        const val HWHEEL = 0x0400
        const val WHEEL_NEGATIVE = 0x0100
        const val WHEEL_DELTA = 120
        const val WHEEL_NEGATIVE_ROTATION = 0x188
        const val MAX_WHEEL_STEPS = 32
    }
}
