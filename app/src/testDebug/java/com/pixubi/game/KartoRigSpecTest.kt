package com.pixubi.game

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KartoRigSpecTest {
    private val root = File("src/debug/assets/${KartoRigSpec.ASSET_ROOT}")
    private val text get() = File(root, "manifest.json").readText()
    private val rig get() = KartoRigSpec.parse(text)

    @Test fun originalLayersKeepIdentityCoordinatesAndHashes() {
        assertEquals(576, rig.width); assertEquals(560, rig.height)
        assertEquals(288, rig.anchorX); assertEquals(447, rig.anchorY)
        assertEquals(listOf(20, 19, 19), KartoRigSpec.VIEW_IDS.map { rig.views.getValue(it).parts.size })
        rig.views.values.forEach { view -> view.parts.forEach { part ->
            val hash = MessageDigest.getInstance("SHA-256").digest(File(root, part.file).readBytes())
                .joinToString("") { "%02x".format(it) }
            assertEquals(part.file, part.sha256, hash)
        } }
    }

    @Test fun tabletFollowsWristAcrossEntireCycleAndLoopCloses() {
        rig.views.values.forEach { view ->
            val wrist = view.parts.single { it.id == "hand_L" }
            var maxTravel = 0.0
            for (i in 0..120) {
                val transforms = view.transforms(i / 120.0)
                val hand = transforms.getValue("hand_L")
                assertEquals("Tablet must share the complete hand transform", hand, transforms.getValue("tablet"))
                val moved = hand.point(wrist.pivotX.toDouble(), wrist.pivotY.toDouble())
                // A wrist's own rotation cannot shift the wrist. Only the parent's rotation can do that.
                val parentWrist = transforms.getValue("forearm_L").point(wrist.pivotX.toDouble(), wrist.pivotY.toDouble())
                assertEquals(parentWrist.first, moved.first, 1e-8)
                assertEquals(parentWrist.second, moved.second, 1e-8)
                maxTravel = maxOf(maxTravel, kotlin.math.hypot(moved.first-wrist.pivotX, moved.second-wrist.pivotY))
                transforms.values.forEach { assertEquals(1.0, it.a*it.d-it.b*it.c, 1e-10) }
            }
            assertTrue("This must articulate the arm rather than only moving a whole image", maxTravel > 1.0)
            view.parts.forEach { part ->
                val p = view.transforms(1.0).getValue(part.id).point(part.x.toDouble(), part.y.toDouble())
                assertEquals(part.x.toDouble(), p.first, 1e-8); assertEquals(part.y.toDouble(), p.second, 1e-8)
            }
        }
    }

    @Test fun sourcePixelPivotsComposeInParentThenChildOrder() {
        val parent = RigAffine.rotation(90.0, 10.0, 20.0)
        val child = RigAffine.rotation(90.0, 20.0, 20.0)
        val p = (parent * child).point(21.0, 20.0)
        assertEquals(9.0, p.first, 1e-8); assertEquals(30.0, p.second, 1e-8)
    }

    @Test fun invalidAttachmentsCyclesPathsAndPoseAnglesAreRejected() {
        fun rejects(change: (JSONObject) -> Unit) {
            val data = JSONObject(text)
            val v = data.getJSONArray("forms").getJSONObject(0).getJSONArray("views").getJSONObject(0)
            change(v)
            assertThrows(IllegalArgumentException::class.java) { KartoRigSpec.parse(data.toString()) }
        }
        rejects { it.getJSONArray("parts").getJSONObject(19).put("parentId", "torso") }
        rejects { it.getJSONArray("parts").getJSONObject(0).put("parentId", "tablet") }
        rejects { it.getJSONArray("parts").getJSONObject(0).put("file", "../wrong.png") }
        rejects { it.getJSONObject("checkPose").put("hand_L", 90) }
        rejects { it.getJSONObject("checkPose").put("unknown", 1) }
    }
}
