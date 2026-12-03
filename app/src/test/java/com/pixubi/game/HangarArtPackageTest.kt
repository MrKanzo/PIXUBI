package com.pixubi.game

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HangarArtPackageTest {
    private val root = sequenceOf(File("src/main/assets/character_packs/pixubi.web-hangar/1.0.0"),
        File("app/src/main/assets/character_packs/pixubi.web-hangar/1.0.0")).first { it.isDirectory }
    private val manifest get() = File(root, "manifest.json").readText()

    @Test fun exactWebIdentitiesAndAll48FormsAreCompleteAndIntact() {
        val pack = HangarArtPackage.parse(manifest)
        assertEquals("fc6dec75309a286598ee7dfdb60828b19f80e6ce", pack.sourceCommit)
        assertEquals(48, pack.characters.sumOf { it.forms.size })
        for ((path, expected) in pack.files) {
            val bytes = File(root, path).readBytes()
            assertEquals(path, expected.size, bytes.size)
            assertEquals(path, expected.sha256, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
        }
        // New IDs append to the registry without replacing any saved Android series.
        assertEquals(12,HangarCatalog.bindings.size)
        assertEquals(HangarArtPackage.characterIds,HangarCatalog.bindings.keys)
        pack.characters.forEach { c->assertEquals(c.id,HangarCatalog.bindings.getValue(c.id).webId) }
        assertFalse(pack.characters.any { it.id in setOf("gen", "kage", "mk") })
        assertEquals(listOf("CLASSIC", "COMPANION", "KAGE", "GLITCH", "VALKYRIE", "NEXUS", "SYMBIONT", "MYCELIA"),
            RobotSeries.original.map { it.name })
        assertEquals(listOf("MK1", "MK2", "MK3", "MK4", "OMEGA"), RobotTier.entries.map { it.name })
    }

    @Test fun reorderingTheManifestCannotReassignCharactersOrStages() {
        val original = HangarArtPackage.parse(manifest)
        val json = JSONObject(manifest)
        val characters = json.getJSONArray("characters")
        val first = characters.getJSONObject(0)
        characters.put(0, characters.getJSONObject(11))
        characters.put(11, first)
        val forms = first.getJSONArray("forms")
        val mk1 = forms.getJSONObject(0)
        forms.put(0, forms.getJSONObject(3))
        forms.put(3, mk1)
        val reordered = HangarArtPackage.parse(json.toString())
        original.characters.forEach { c -> c.forms.forEach { f ->
            assertEquals(f, reordered.character(c.id).form(f.tierId))
        } }
    }

    @Test fun protectedDuplicateUnknownOrMissingIdsCannotSlipThrough() {
        listOf("gen", "kage", "mk", "CLASSIC", "sova", "unknown").forEach { bad ->
            val json = JSONObject(manifest)
            json.getJSONArray("characters").getJSONObject(0).put("id", bad)
            assertThrows(IllegalArgumentException::class.java) { HangarArtPackage.parse(json.toString()) }
        }
        val json = JSONObject(manifest)
        json.getJSONArray("characters").getJSONObject(0).getJSONArray("forms").getJSONObject(0).put("tierId", "OMEGA")
        assertThrows(IllegalArgumentException::class.java) { HangarArtPackage.parse(json.toString()) }
        val incomplete = JSONObject(manifest)
        incomplete.getJSONArray("files").remove(0)
        assertThrows(IllegalArgumentException::class.java) { HangarArtPackage.parse(incomplete.toString()) }
        val alias = JSONObject(manifest)
        alias.getJSONObject("androidBindings").put("sai", "KAGE")
        assertThrows(IllegalArgumentException::class.java) { HangarArtPackage.parse(alias.toString()) }
    }

    @Test fun originalSovaFlightFramesKeepOrderAnd75MillisecondTiming() {
        val sova = HangarArtPackage.parse(manifest).character("sova")
        sova.forms.forEach { form ->
            assertEquals(form.image, form.framePath("IDLE", 100))
            assertEquals(form.flight[0], form.framePath("MOVE", -1))
            assertEquals(form.flight[0], form.framePath("MOVE", 74))
            assertEquals(form.flight[1], form.framePath("MOVE", 75))
            assertEquals(form.flight[5], form.framePath("MOVE", 449))
            assertEquals(form.flight[0], form.framePath("MOVE", 450))
            assertTrue(form.framePath("MOVE", Long.MAX_VALUE) in form.flight)
        }
    }
}
