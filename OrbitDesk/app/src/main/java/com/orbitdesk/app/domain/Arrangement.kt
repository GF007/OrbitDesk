package com.orbitdesk.app.domain

/** A view change never negotiates a new Windows resolution. */
enum class Arrangement(val title: String) {
    SINGLE("单屏"), JOINED("连续双屏"), TRIPLE("三屏并排"), SEPARATE("独立双窗");

    fun target(current: DisplayPlan): Workspace {
        val count = when (this) { SINGLE -> 1; TRIPLE -> 3; else -> 2 }
        val next = current.copy(screens = count)
        // A new resolution always goes through the existing confirmation dialog.
        val plan = if (this == TRIPLE && !next.valid) DisplayPlan(screens = 3) else next
        return Workspace(plan, separate = this == SEPARATE)
    }

    companion object {
        fun of(plan: DisplayPlan, separate: Boolean) = when {
            plan.screens == 1 -> SINGLE
            plan.screens == 3 -> TRIPLE
            separate -> SEPARATE
            else -> JOINED
        }
    }
}

enum class LayoutEffect { CURRENT, LOCAL_VIEW, LIVE_RESIZE, NEXT_CONNECTION, UNAVAILABLE }

fun layoutEffect(
    current: DisplayPlan, separate: Boolean, target: Workspace, dynamic: Boolean,
    restore: Boolean = false
): LayoutEffect = when {
    !target.display.valid || (target.separate && target.display.screens != 2) -> LayoutEffect.UNAVAILABLE
    current == target.display && separate == target.separate && !restore -> LayoutEffect.CURRENT
    current == target.display -> LayoutEffect.LOCAL_VIEW
    dynamic -> LayoutEffect.LIVE_RESIZE
    target.separate && !restore -> LayoutEffect.UNAVAILABLE
    else -> LayoutEffect.NEXT_CONNECTION
}

fun requiresLayoutConfirmation(current: DisplayPlan, target: Workspace, effect: LayoutEffect) =
    effect == LayoutEffect.NEXT_CONNECTION ||
        (effect == LayoutEffect.LIVE_RESIZE && (current.screens > target.display.screens ||
            current.width != target.display.width || current.height != target.display.height))
