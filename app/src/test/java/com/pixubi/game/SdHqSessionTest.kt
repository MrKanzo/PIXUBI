package com.pixubi.game

import org.junit.Assert.*
import org.junit.Test

class SdHqSessionTest {
    @Test fun oldFirmwareKeepsTheOriginalProtocol() {
        val sent=mutableListOf<String>();val session=SdHqSession()
        session.negotiate { sent+=it; "BAD" }
        assertFalse(session.refresh { error("Old firmware must not receive SDHQ status queries") })
        assertEquals(listOf("SDHQCAP"),sent)
    }
    @Test fun readinessMustFollowTheCurrentFormAndRecoverAfterFallback() {
        val session=SdHqSession();session.negotiate { "SDHQ/1" }
        assertTrue(session.refresh { assertEquals("SDHQ",it);"SDHQ/1|READY" })
        for(reply in listOf("SDHQ/1|WAIT","SDHQ/1|MISSING","BAD","SDHQ/1|READY|unexpected")) {
            assertFalse(session.refresh { reply });assertFalse(session.active)
        }
        assertTrue(session.refresh { "SDHQ/1|READY" })
        session.reset();assertFalse(session.supported);assertFalse(session.active)
    }
    @Test fun aReconnectMustNegotiateAgain() {
        val session=SdHqSession();session.negotiate { "SDHQ/1" };session.refresh { "SDHQ/1|READY" }
        session.negotiate { "BAD" };assertFalse(session.active);assertFalse(session.supported)
    }
    @Test fun timelineAliasesShareTheDeviceClipNames() {
        val expected=mapOf("TWIN_IDLE" to "IDLE","TWIN_SHIVER" to "IDLE","CAMP_WALK" to "WALK",
            "CAMP_RETURN" to "WALK","CAMP_LIGHT" to "CROUCH","CAMP_WARM" to "CROUCH",
            "HOVER" to "FLY","BIO_FLIGHT" to "FLY","NINJA_DASH" to "NINJA_DASH","JUMP" to "JUMP","CROUCH" to "CROUCH")
        expected.forEach { (wire,clip)->assertEquals(clip,SdHqActions.normalized(wire)) }
    }
}
