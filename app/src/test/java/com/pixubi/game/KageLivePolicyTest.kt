package com.pixubi.game
import org.junit.Assert.*
import org.junit.Test
class KageLivePolicyTest {
    private val base = RobotLoadout(series = RobotSeries.KAGE)
    @Test fun suppliedViewsOnly() {
        assertTrue(KageLivePolicy.supports(RobotView.FRONT, RobotAction.IDLE, RobotFace.NEUTRAL, base, false))
        for (action in listOf(RobotAction.WALK, RobotAction.RUN, RobotAction.JUMP, RobotAction.NINJA_DASH)) {
            assertTrue(KageLivePolicy.supports(RobotView.RIGHT, action, RobotFace.NEUTRAL, base, false))
            assertFalse(KageLivePolicy.supports(RobotView.LEFT, action, RobotFace.NEUTRAL, base, false))
        }
    }
    @Test fun preserveEquipmentEmotionsOtherFormsAndUnsupportedActions() {
        fun allowed(loadout: RobotLoadout = base, face: RobotFace = RobotFace.NEUTRAL, action: RobotAction = RobotAction.IDLE, sockets: Boolean = false) =
            KageLivePolicy.supports(RobotView.FRONT, action, face, loadout, sockets)
        assertFalse(allowed(base.copy(equipment = RobotEquipment().equip(RobotGear.BLADE_R))))
        assertFalse(allowed(base.copy(tier = RobotTier.MK2)))
        assertFalse(allowed(base.copy(series = RobotSeries.CLASSIC)))
        assertFalse(allowed(base.copy(arena = true)))
        assertFalse(allowed(face = RobotFace.SLEEP))
        assertFalse(allowed(action = RobotAction.ATTACK))
        assertFalse(allowed(sockets = true))
    }
}
