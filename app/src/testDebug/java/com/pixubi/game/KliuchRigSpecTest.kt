package com.pixubi.game

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KliuchRigSpecTest {
    private val root = File("src/debug/assets/${KliuchRigSpec.ASSET_ROOT}")
    private val manifest get() = File(root, "manifest.json").readText()

    @Test fun allThreeViewsHaveIntactLayersAndCommonSupport() {
        val rig = KliuchRigSpec.parse(manifest)
        assertEquals(560, rig.width)
        assertEquals(530, rig.height)
        assertEquals(280, rig.anchorX)
        assertEquals(438, rig.anchorY)
        assertEquals(KliuchRigSpec.VIEW_IDS.toSet(), rig.views.keys)
        rig.views.values.forEach { view ->
            assertEquals(18, view.parts.size)
            view.parts.forEach { part ->
                val bytes = File(root, part.file).readBytes()
                val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                assertEquals(part.file, part.sha256, hash)
            }
        }
    }

    @Test fun manifestOrderDoesNotChangeViewIdentityOrDrawOrder() {
        val original = KliuchRigSpec.parse(manifest)
        val json = JSONObject(manifest)
        val form = json.getJSONArray("forms").getJSONObject(0)
        val views = form.getJSONArray("views")
        for (i in 0 until views.length()) {
            val view = views.getJSONObject(i)
            val parts = view.getJSONArray("parts")
            view.put("parts", JSONArray((parts.length()-1 downTo 0).map { parts.getJSONObject(it) }))
        }
        form.put("views", JSONArray((views.length()-1 downTo 0).map { views.getJSONObject(it) }))
        assertEquals(original, KliuchRigSpec.parse(json.toString()))
    }

    @Test fun brokenHierarchyUnsafePathsAndUnexpectedFormsAreRejected() {
        fun rejects(change: (JSONObject, JSONObject) -> Unit) {
            val json = JSONObject(manifest)
            val form = json.getJSONArray("forms").getJSONObject(0)
            val view = form.getJSONArray("views").getJSONObject(0)
            change(form, view)
            assertThrows(IllegalArgumentException::class.java) { KliuchRigSpec.parse(json.toString()) }
        }
        rejects { _, v -> v.getJSONArray("parts").getJSONObject(0).put("parentId", "missing") }
        rejects { _, v -> v.getJSONArray("parts").getJSONObject(0).put("parentId", "serviceArm_R") }
        rejects { _, v -> v.getJSONArray("parts").getJSONObject(0).put("parentId", "serviceWrist_R") }
        rejects { _, v -> v.getJSONArray("parts").getJSONObject(0).put("file", "../portrait.png") }
        rejects { _, v -> v.getJSONArray("parts").getJSONObject(0).put("z", 1) }
        rejects { _, v -> v.getJSONArray("parts").getJSONObject(0).put("x", -1) }
        rejects { f, _ -> f.put("stageId", "MK2") }
        rejects { f, _ -> f.put("characterId", "KAGE") }
        rejects { f, _ -> f.getJSONArray("views").remove(2) }
        rejects { f, _ -> f.getJSONArray("views").getJSONObject(2).put("viewId", "LEFT") }
    }
}
