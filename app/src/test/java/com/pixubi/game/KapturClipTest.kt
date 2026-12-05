package com.pixubi.game

import org.junit.Assert.*
import org.junit.Test

class KapturClipTest {
    @Test fun allLiveActionsRouteToKapturEvenWhenNotCustomAnimated() {
        for (action in RobotAction.entries) {
            val clip = KapturClipId.forAction(action)
            assertTrue(clip.frame(.75f) in 0..7)
            assertNotEquals(KapturClipId.CROUCH, clip)
        }
        assertEquals(KapturClipId.RUN, KapturClipId.forAction(RobotAction.RUN))
        assertEquals(KapturClipId.NINJA_DASH, KapturClipId.forAction(RobotAction.NINJA_DASH))
        assertEquals(KapturClipId.IDLE, KapturClipId.forAction(RobotAction.SLEEP))
        assertEquals("Каптур", KageCatalog.of(RobotTier.MK1).title)
    }
    @Test fun oneShotsClampWhileGaitsLoop() {
        assertEquals(7, KapturClipId.JUMP.frame(1f))
        assertEquals(7, KapturClipId.CROUCH.frame(2f))
        assertEquals(0, KapturClipId.WALK.frame(1f))
        assertEquals(0, KapturClipId.RUN.frame(Float.NaN))
        assertTrue(KapturClipId.WALK.frame(-.1f) in 0..7)
    }
}
