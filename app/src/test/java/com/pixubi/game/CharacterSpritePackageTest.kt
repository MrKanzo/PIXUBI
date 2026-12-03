package com.pixubi.game

import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CharacterSpritePackageTest {
    private val root = sequenceOf(File("src/main/assets/character_packs/pixubi.kage/0.2.0"),
        File("app/src/main/assets/character_packs/pixubi.kage/0.2.0")).first { it.isDirectory }
    private val manifest get() = File(root, "manifest.json").readText()
    private val locale get() = File(root, "locales/uk.json").readText()
    private fun pack() = CharacterSpritePackage.parse(manifest, locale)

    @Test fun originalPackageHasSixCompleteTransparentAnimations() {
        val p = pack()
        assertEquals("KAGE", p.seriesId)
        assertEquals("Учень", p.formName)
        assertEquals(48, p.form.clips.sumOf { it.frames.size })
        for ((path, expected) in p.files) {
            val bytes = File(root, path).readBytes()
            assertEquals(path, expected.size, bytes.size)
            assertEquals(path, expected.sha256, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
        }
        p.form.clips.forEach { clip ->
            val poses = clip.frames.map { path ->
                val image = ImageIO.read(File(root, path))
                assertEquals(512, image.width)
                assertEquals(512, image.height)
                assertTrue(image.colorModel.hasAlpha())
                assertEquals(0, image.getRGB(0, 0) ushr 24)
                val pixels = image.getRGB(0, 0, 512, 512, null, 0, 512)
                assertTrue(pixels.any { it ushr 24 != 0 })
                pixels.contentHashCode()
            }
            assertTrue("${clip.actionId} must contain motion", poses.toSet().size > 1)
        }
    }

    @Test fun packageTimingAndOneShotBehaviourArePreserved() {
        val p = pack()
        assertEquals(listOf(8, 8, 12, 14, 10, 9), p.form.clips.map { it.fps })
        p.form.clips.forEach { clip ->
            assertEquals(0, clip.frameAt(-1))
            assertEquals(0, clip.frameAt(0))
            assertEquals(7, clip.frameAt((7000L + clip.fps - 1) / clip.fps))
            assertEquals(if (clip.loop) 0 else 7, clip.frameAt(clip.durationMillis))
            assertEquals(0, clip.frameAt(clip.durationMillis, repeatInPreview = true))
            assertTrue(clip.frameAt(Long.MAX_VALUE) in 0..7)
        }
    }

    @Test fun uniformPlacementKeepsAllSourceFramesAndTheirAnchorInside240Canvas() {
        val p = pack()
        val f = p.form
        val v = p.preview
        val t = SpritePlacement.fit(f, v)
        assertEquals(t.width / f.width, t.height / f.height, 0.00001f)
        assertEquals(v.anchorX.toFloat(), t.left + f.anchorX * t.width / f.width, 0.0001f)
        assertEquals(v.anchorY.toFloat(), t.top + f.anchorY * t.height / f.height, 0.0001f)
        assertTrue(t.left >= v.left && t.top >= v.top)
        assertTrue(t.left + t.width <= v.left + v.width + 0.001f)
        assertTrue(t.top + t.height <= v.top + v.height + 0.001f)
    }

    @Test fun traversalOrMissingFramesCannotBeImported() {
        val root = JSONObject(manifest)
        root.getJSONArray("forms").getJSONObject(0).getJSONArray("clips").getJSONObject(0)
            .getJSONArray("frames").put(0, "../../pixubi_save.xml")
        assertThrows(IllegalArgumentException::class.java) { CharacterSpritePackage.parse(root.toString(), locale) }
        val missing = JSONObject(manifest)
        missing.getJSONArray("files").remove(0)
        assertThrows(IllegalArgumentException::class.java) { CharacterSpritePackage.parse(missing.toString(), locale) }
    }

    @Test fun duplicateActionsAndUnsupportedFormsAreRejected() {
        val root = JSONObject(manifest)
        val clips = root.getJSONArray("forms").getJSONObject(0).getJSONArray("clips")
        clips.put(1, clips.getJSONObject(0))
        assertThrows(IllegalArgumentException::class.java) { CharacterSpritePackage.parse(root.toString(), locale) }
        val otherForm = JSONObject(manifest)
        otherForm.getJSONArray("forms").getJSONObject(0).put("tierId", "MK2")
        assertThrows(IllegalArgumentException::class.java) { CharacterSpritePackage.parse(otherForm.toString(), locale) }
    }
}
