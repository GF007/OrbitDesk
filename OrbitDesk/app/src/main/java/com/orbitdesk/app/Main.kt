package com.orbitdesk.app

import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.*
import com.orbitdesk.app.ui.WorkspaceWindow
import com.orbitdesk.app.ui.DeskController
import com.orbitdesk.app.ui.OfficeStage
import com.pico.spatial.ui.platform.resize.ContainerResizeType

internal const val EXTENSION = "OrbitDeskExtension"
internal const val OFFICE_STAGE = "OrbitDeskOffice"

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        val desk by lazy { DeskController(scope.context) }
        DefaultWindowContainer {
            PicoTheme { WorkspaceWindow(desk, false) }
        }
        Stage(id = OFFICE_STAGE) {
            PicoTheme { OfficeStage(desk) }
        }
        WindowContainer(
            id = EXTENSION, form = Form.Planar, defaultSize = WindowContainerSize(960.dp, 604.dp),
            resizeType = ContainerResizeType.ContentSize,
            placement = {
                containers.firstOrNull { it.id == "OrbitDeskWindow" }?.let {
                    Placement.right(it, 20.dp)
                } ?: Placement.none()
            }
        ) {
            PicoTheme { WorkspaceWindow(desk, true) }
        }
    }
