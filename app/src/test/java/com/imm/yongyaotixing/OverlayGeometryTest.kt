package com.imm.yongyaotixing

import com.imm.yongyaotixing.alarm.OverlayGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGeometryTest {
    @Test fun docksByPillCenterKeepingDragHeight() {
        val area = OverlayGeometry(400, 800, 120, 60)
        val left = area.nearest(139, 503)
        val right = area.nearest(141, 503)
        assertFalse(left.right)
        assertTrue(right.right)
        assertEquals(0, area.x(left))
        assertEquals(280, area.x(right))
        assertEquals(503, area.y(left))
        assertEquals(503, area.y(right))
    }

    @Test fun clampsWithinSafeAreaEvenWhenScreenIsSmallerThanPill() {
        val area = OverlayGeometry(400, 800, 120, 60)
        assertEquals(0, area.clampX(-10))
        assertEquals(280, area.clampX(390))
        assertEquals(0, area.clampY(-80))
        assertEquals(740, area.clampY(870))
        val tiny = OverlayGeometry(60, 45, 120, 60)
        val dock = tiny.nearest(32, 80)
        assertEquals(0, tiny.x(dock))
        assertEquals(0, tiny.y(dock))
        assertTrue(dock.heightFraction.isFinite())
    }

    @Test fun keepsSideAndProportionAfterRotationAndDueLabelChange() {
        val dock = OverlayGeometry(400, 800, 120, 60).nearest(275, 370)
        val wider = OverlayGeometry(400, 800, 168, 60)
        val rotated = OverlayGeometry(800, 400, 168, 60)
        assertEquals(232, wider.x(dock))
        assertEquals(370, wider.y(dock))
        assertEquals(632, rotated.x(dock))
        assertEquals(170, rotated.y(dock))
    }
}
