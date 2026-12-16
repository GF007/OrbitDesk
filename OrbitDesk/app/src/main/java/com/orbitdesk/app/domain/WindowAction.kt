package com.orbitdesk.app.domain

private const val WIN_LEFT = 0x15b
private const val SHIFT_LEFT = 0x2a
private const val ALT_LEFT = 0x38
private const val TAB = 0x0f
private const val LEFT_ARROW = 0x14b
private const val RIGHT_ARROW = 0x14d
private const val UP_ARROW = 0x148
private const val DOWN_ARROW = 0x150
private const val Z = 0x2c

enum class WindowAction(val label: String, val codes: IntArray) {
    LEFT("左半屏", intArrayOf(WIN_LEFT, LEFT_ARROW)),
    RIGHT("右半屏", intArrayOf(WIN_LEFT, RIGHT_ARROW)),
    MAXIMIZE("最大化", intArrayOf(WIN_LEFT, UP_ARROW)),
    RESTORE("还原/最小化", intArrayOf(WIN_LEFT, DOWN_ARROW)),
    PREVIOUS_SCREEN("移到左屏", intArrayOf(WIN_LEFT, SHIFT_LEFT, LEFT_ARROW)),
    NEXT_SCREEN("移到右屏", intArrayOf(WIN_LEFT, SHIFT_LEFT, RIGHT_ARROW)),
    SWITCH("切换窗口", intArrayOf(ALT_LEFT, TAB)),
    SNAP_LAYOUTS("贴靠布局", intArrayOf(WIN_LEFT, Z))
}
