package com.orbitdesk.app.ui

import com.pico.spatial.ui.foundation.dsl.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.orbitdesk.app.domain.WindowSize
import com.pico.spatial.ui.platform.containers.WindowContainerScope
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun WindowContainerScope.WorkspaceWindow(desk: DeskController, secondary: Boolean) {
    val density = LocalDensity.current.density
    val session = desk.page == Page.DESKTOP
    val wide = session && desk.display.screens > 1 && !desk.separate
    var lastSingle by remember { mutableStateOf(WindowSize(1120, 720)) }
    val restore = if (session) desk.sizing else null
    // Request the saved size once, then return resizing to PICO. This never resizes Windows.
    var target by remember(wide, desk.display.screens, desk.restoreId, session, desk.separate) {
        mutableStateOf(when {
            secondary -> restore?.side
            restore?.main != null -> restore.main
            wide -> WindowSize(if (desk.display.screens == 3) 2400 else 1760, 560)
            desk.mainSize?.let { it.width >= 1560 && it.height < 700 } == true -> lastSingle
            else -> null
        })
    }
    LaunchedEffect(target, wide, desk.restoreId) {
        if (target != null) {
            delay(750)
            target = null
        }
    }
    val size = target
    val bounds = if (size == null) Modifier.windowConstraints(minWidth = 904.dp, minHeight = 560.dp)
        else Modifier.windowConstraints(minWidth = size.width.dp, maxWidth = size.width.dp,
            minHeight = size.height.dp, maxHeight = size.height.dp)
    Box(bounds.onSizeChanged {
        val measured = WindowSize((it.width / density).roundToInt(), (it.height / density).roundToInt())
        if (measured.valid) {
            if (secondary) desk.sideSize = measured else {
                desk.mainSize = measured
                if (!wide && (size == null || size == measured)) lastSingle = measured
            }
        }
    }) { DeskScreen(desk, secondary) }
}
