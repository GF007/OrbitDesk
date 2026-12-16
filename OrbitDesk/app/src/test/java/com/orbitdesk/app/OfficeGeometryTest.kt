package com.orbitdesk.app

import com.orbitdesk.app.domain.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class OfficeGeometryTest {
    @Test fun leftAndRightKeepTheirInsideEdgesAndLookAtTheHead() {
        for (width in listOf(75, 106, 130)) for (dist in listOf(110,155,230))
            for (side in listOf(70,100,115)) for (offset in listOf(-25,0,25)) {
                val row = OfficeGeometry(RowStyle.WRAP, dist, width, side, offset)
                val left = row.panel(3,0)
                val middle = row.panel(3,1)
                val right = row.panel(3,2)
                assertEquals(0f, middle.x, .0001f)
                assertEquals(-left.x, right.x, .0001f)
                assertEquals(left.y, right.y, .0001f)
                assertEquals(left.z, right.z, .0001f)
                assertEquals(-left.yaw, right.yaw, .0001f)
                assertEquals(left.width, right.width, .0001f)
                assertEquals(middle.width / 2f + .012f,
                    right.x - right.width / 2f * cos(right.yaw), .0001f)
                for (panel in listOf(left,middle,right)) {
                    assertTrue(panel.z < 0f)
                    val length = sqrt(panel.x * panel.x + panel.y * panel.y + panel.z * panel.z)
                    assertEquals(-panel.x / length, sin(panel.yaw) * cos(panel.pitch), .0001f)
                    assertEquals(-panel.y / length, -sin(panel.pitch), .0001f)
                    assertEquals(-panel.z / length, cos(panel.yaw) * cos(panel.pitch), .0001f)
                }
            }
    }

    @Test fun snapCenterAndRoundTripSavedGeometryWithoutStoringHeadPose() {
        val row = OfficeGeometry().copy(style = RowStyle.WRAP, wingPercent = 82)
        assertEquals(0,row.setHeight(-2).liftCm)
        assertEquals(0,row.setHeight(2).liftCm)
        assertEquals(3,row.setHeight(3).liftCm)
        val workspace = Workspace(DisplayPlan(screens = 3),geometry = row.setHeight(10),spatial = true)
        assertEquals(workspace,Workspace.decode(workspace.encode()))
        assertNull(Workspace.decode(workspace.encode().substringBeforeLast(',') + ",1000"))
        assertNull(Workspace.decode(workspace.copy(geometry = row.copy(liftCm = 26)).encode()))
        assertEquals(OfficeGeometry(),Workspace.decode("2,1920,1080,2,0,-1,-1,1760,560,0,0")!!.geometry)
    }

    @Test fun gentleDefaultAndFlatModeAreSymmetric() {
        val gentle = OfficeGeometry()
        assertEquals(12f, Math.toDegrees(gentle.panel(3,0).yaw.toDouble()).toFloat(),.001f)
        val flat = gentle.copy(style = RowStyle.FLAT)
        assertEquals(0f, flat.panel(3,2).yaw, .001f)
        assertEquals(flat.panel(2,0).x,-flat.panel(2,1).x,.001f)
        assertEquals(0f, flat.panel(1,0).x,.001f)
    }

    @Test fun monitorScaleIsIndependentOfResolutionAndCredentialIdentity() {
        val pc = Computer("office.example",user="analyst")
        assertEquals(0,pc.desktopScale)
        for (scale in Computer.scales) {
            val updated = pc.copy(desktopScale=scale)
            assertEquals(pc.id,updated.id)
            assertNull(updated.problem())
            assertEquals(pc.display,updated.display)
        }
        assertNotNull(pc.copy(desktopScale=1).problem())
        assertNotNull(pc.copy(desktopScale=999).problem())
    }
}
