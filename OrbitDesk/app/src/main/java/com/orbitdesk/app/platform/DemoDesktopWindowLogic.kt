package com.orbitdesk.app.platform

internal enum class DemoWindowAction {
    SNAP_LEFT,
    SNAP_RIGHT,
    MAXIMIZE,
    RESTORE,
    MOVE_LEFT,
    MOVE_RIGHT
}

internal data class DemoWindowFrame(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

internal data class DemoWindowTransition(
    val frame: DemoWindowFrame,
    val restoreFrame: DemoWindowFrame?,
    val changed: Boolean
)

/** Pure geometry for the small set of Windows window shortcuts supported by the local demo. */
internal object DemoDesktopWindowLogic {
    const val SCREEN_WIDTH = 1920f
    const val SCREEN_MARGIN = 40f
    const val WORK_AREA_TOP = 100f
    const val WORK_AREA_BOTTOM = 968f

    fun apply(
        action: DemoWindowAction,
        frame: DemoWindowFrame,
        restoreFrame: DemoWindowFrame?,
        screenCount: Int
    ): DemoWindowTransition {
        val count = screenCount.coerceIn(1, 3)
        val current = clamp(frame, count)
        return when (action) {
            DemoWindowAction.SNAP_LEFT -> snap(current, restoreFrame, count, left = true)
            DemoWindowAction.SNAP_RIGHT -> snap(current, restoreFrame, count, left = false)
            DemoWindowAction.MAXIMIZE -> maximize(current, restoreFrame, count)
            DemoWindowAction.RESTORE -> restore(current, restoreFrame, count)
            DemoWindowAction.MOVE_LEFT -> move(current, restoreFrame, count, delta = -1)
            DemoWindowAction.MOVE_RIGHT -> move(current, restoreFrame, count, delta = 1)
        }
    }

    fun clamp(frame: DemoWindowFrame, screenCount: Int): DemoWindowFrame {
        val count = screenCount.coerceIn(1, 3)
        val maxWidth = SCREEN_WIDTH - SCREEN_MARGIN * 2f
        val maxHeight = WORK_AREA_BOTTOM - WORK_AREA_TOP
        val width = frame.width.coerceIn(1f, maxWidth)
        val height = frame.height.coerceIn(1f, maxHeight)
        val maxLeft = SCREEN_WIDTH * count - SCREEN_MARGIN - width
        val maxTop = WORK_AREA_BOTTOM - height
        return DemoWindowFrame(
            left = frame.left.coerceIn(SCREEN_MARGIN, maxLeft),
            top = frame.top.coerceIn(WORK_AREA_TOP, maxTop),
            width = width,
            height = height
        )
    }

    private fun snap(
        frame: DemoWindowFrame,
        restoreFrame: DemoWindowFrame?,
        screenCount: Int,
        left: Boolean
    ): DemoWindowTransition {
        val screen = screenIndex(frame, screenCount)
        val halfWidth = (SCREEN_WIDTH - SCREEN_MARGIN * 2f) / 2f
        val next = DemoWindowFrame(
            left = SCREEN_WIDTH * screen + SCREEN_MARGIN + if (left) 0f else halfWidth,
            top = WORK_AREA_TOP,
            width = halfWidth,
            height = WORK_AREA_BOTTOM - WORK_AREA_TOP
        )
        return transition(next, restoreFrame ?: frame, screenCount, frame)
    }

    private fun maximize(
        frame: DemoWindowFrame,
        restoreFrame: DemoWindowFrame?,
        screenCount: Int
    ): DemoWindowTransition {
        val screen = screenIndex(frame, screenCount)
        val next = DemoWindowFrame(
            left = SCREEN_WIDTH * screen + SCREEN_MARGIN,
            top = WORK_AREA_TOP,
            width = SCREEN_WIDTH - SCREEN_MARGIN * 2f,
            height = WORK_AREA_BOTTOM - WORK_AREA_TOP
        )
        return transition(next, restoreFrame ?: frame, screenCount, frame)
    }

    private fun restore(
        frame: DemoWindowFrame,
        restoreFrame: DemoWindowFrame?,
        screenCount: Int
    ): DemoWindowTransition {
        val saved = restoreFrame ?: return DemoWindowTransition(frame, null, changed = false)
        return transition(clamp(saved, screenCount), null, screenCount, frame)
    }

    private fun move(
        frame: DemoWindowFrame,
        restoreFrame: DemoWindowFrame?,
        screenCount: Int,
        delta: Int
    ): DemoWindowTransition {
        val sourceScreen = screenIndex(frame, screenCount)
        val targetScreen = (sourceScreen + delta).coerceIn(0, screenCount - 1)
        if (sourceScreen == targetScreen) {
            return DemoWindowTransition(frame, restoreFrame, changed = false)
        }
        val shift = (targetScreen - sourceScreen) * SCREEN_WIDTH
        val next = clamp(frame.copy(left = frame.left + shift), screenCount)
        val nextRestore = restoreFrame?.let {
            clamp(it.copy(left = it.left + shift), screenCount)
        }
        return DemoWindowTransition(next, nextRestore, changed = next != frame)
    }

    private fun transition(
        next: DemoWindowFrame,
        restoreFrame: DemoWindowFrame?,
        screenCount: Int,
        previous: DemoWindowFrame
    ): DemoWindowTransition {
        val clamped = clamp(next, screenCount)
        val clampedRestore = restoreFrame?.let { clamp(it, screenCount) }
        return DemoWindowTransition(clamped, clampedRestore, changed = clamped != previous)
    }

    private fun screenIndex(frame: DemoWindowFrame, screenCount: Int): Int {
        val center = frame.left + frame.width / 2f
        return (center / SCREEN_WIDTH).toInt().coerceIn(0, screenCount.coerceIn(1, 3) - 1)
    }
}
