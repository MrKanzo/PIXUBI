package com.pixubi.game

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/** Run seed on signed 0.99.40, install -r the candidate, then run verify. Never clear app data. */
@RunWith(AndroidJUnit4::class)
class KageImportDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val baseline get() = File(context.filesDir, "kage-upgrade-baseline.json")
    private val preferences = listOf("pixubi_world_v1", "pixubi_world_dev", "pixubi_save", "pixubi_player_collection",
        "pixubi_quiz_stats", "robot_lab_loadout_v1", "robot_lab_progress_v1", "robot_lab_skills_v1",
        "pixubi_world_genesis_v1", "robot_genesis_v1", "pixubi_twin_wardrobe", "pixubi_twin_wardrobe_dev",
        "pixubi_twin_wardrobe_preview", "pixubi_world_profile_v1", "pixubi_dev")

    private fun fixture(): WorldPet {
        val enemy = ArenaBot(RobotSeries.CLASSIC, RobotTier.MK2, GridPoint(5, 2), 76, 140, 20, 18, 55)
        return WorldPet(RobotSeries.KAGE, RobotSkin.CYAN, "Коля · Каґе", GenesisTrait.CALM,
            xp = RobotProgress.requiredXp(20), coins = 4321, mode = WorldMode.HIBERNATE,
            energy = 73, integrity = 82, mood = 64, cells = 7, repair = 9, snacks = 11,
            owned = setOf(RobotGear.HELMET_SHADOW, RobotGear.BLADE_R, RobotGear.POWERBANK_MINI),
            equipment = RobotEquipment().equip(RobotGear.HELMET_SHADOW).equip(RobotGear.BLADE_R),
            skills = RobotSkills(RobotSkill.entries.associateWith { 30 }), wins = 13, expeditions = 17,
            last = 1_798_000_000_000L,
            adventure = AdventureState(stage = 3, pos = GridPoint(3, 1), seen = setOf(17, 19, 33),
                cleared = setOf(17), steps = 21, artifacts = setOf(FrontierArtifact.CORE),
                squad = mapOf(SquadKind.entries.first() to 2),
                battle = ArenaBattle(23, GridPoint(3, 2), 127, 240, listOf(enemy), turn = 4,
                    log = "Бій відновлено. Твій хід.")),
            supplies = WorldSupply.entries.associateWith { when(it) { WorldSupply.PULSE -> 12; WorldSupply.ION -> 4; WorldSupply.ARC -> 2; else -> 0 } },
            materials = CraftMaterial.entries.associateWith { 42 }, buildings = BaseBuilding.entries.toSet(), neuralRank = 2)
    }

    @Test fun seedUpgradeFixture() {
        assertEquals(InstrumentationRegistry.getArguments().getString("sourceVersion", "164").toLong(), context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
        assertTrue(context.getSharedPreferences("pixubi_dev", 0).edit().putBoolean("enabled", false).commit())
        WorldStorage.save(context, fixture())
        val pet = GameEngine.hatch(Species.LISYK, Sex.GIRL, Species.LISYK.native, "Архів", 100_000L, Random(7))
            .copy(xp = 400, coins = 321, mode = Mode.HIBERNATION)
        PetStorage(context).save(pet)
        PlayerCollectionStore(context).save(CollectionRules.observe(PlayerCollection(nickname = "Коля"), pet))
        preferences.forEachIndexed { index, name ->
            assertTrue(context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
                .putString("__kage_upgrade_fixture__", "зберегти:$index")
                .putInt("__fixture_count__", 137 + index).commit())
        }
        baseline.writeText(snapshot())
        assertEquals(fixture(), WorldStorage.load(context))
    }

    @Test fun verifyUpgradeAndAllSixAnimations() {
        assertEquals(InstrumentationRegistry.getArguments().getString("targetVersion", "166").toLong(), context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
        assertTrue("The previous installation's files must survive", baseline.isFile)
        assertEquals("Every fixture preference must survive install -r", baseline.readText(), snapshot())
        assertEquals(fixture(), WorldStorage.load(context))
        assertEquals(321, PetStorage(context).load()!!.coins)
        assertEquals("Коля", PlayerCollectionStore(context).load().nickname)
        val before = snapshot()
        val output = File(context.getExternalFilesDir(null), "kage-verification").apply { mkdirs() }
        val loader = KageSpriteAssets(context.assets)
        val pack = loader.loadPackage()
        val raster = SpriteRasterizer(pack.form, pack.preview)
        val report = JSONArray()
        pack.form.clips.forEach { clip ->
            val decoded = loader.loadClip(pack, clip)
            val renderedPoses = mutableSetOf<Int>()
            decoded.forEachIndexed { index, frame ->
                val bitmap = raster.render(frame)
                assertEquals(240, bitmap.width)
                assertEquals(240, bitmap.height)
                val pixels = IntArray(240 * 240)
                bitmap.getPixels(pixels, 0, 240, 0, 0, 240, 240)
                assertTrue("Visible ${clip.actionId}/$index", pixels.count { it ushr 24 > 0 } > 1000)
                assertTrue(pixels.take(240 * 20).all { it ushr 24 == 0 })
                assertTrue(pixels.drop(240 * 199).all { it ushr 24 == 0 })
                renderedPoses += pixels.contentHashCode()
                File(output, "${clip.actionId}-$index.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            assertTrue("Animated ${clip.actionId}", renderedPoses.size > 1)
            report.put(JSONObject().put("action", clip.actionId).put("frames", decoded.size)
                .put("fps", clip.fps).put("loop", clip.loop).put("distinctRenderedFrames", renderedPoses.size))
            decoded.forEach { it.recycle() }
        }
        assertEquals("Loading and rasterizing art cannot write progress", before, snapshot())

        // The upgrade check above includes an active battle. Finish that fixture before testing Settings navigation.
        val home = fixture().let { it.copy(adventure = it.adventure.copy(battle = null)) }
        WorldStorage.save(context, home)
        context.getSharedPreferences("pixubi_world_v1", 0).edit().commit()
        val beforePreview = snapshot()
        // Navigate the actual Settings -> DEV entry and select each movement on screen.
        context.getSharedPreferences("pixubi_updates", 0).edit().putLong("last_check", System.currentTimeMillis()).commit()
        instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        clickText("⚙")
        clickText("DEV · 240×240", scroll = true)
        awaitDescription("KAGE/MK1 · IDLE · 240×240")
        pack.form.clips.forEach { clip ->
            clickText(pack.actionNames.getValue(clip.actionId))
            val description = "KAGE/MK1 · ${clip.actionId} · 240×240"
            val node = awaitDescription(description)
            val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
            assertEquals("The complete preview must fit on screen", bounds.width(), bounds.height())
            val firstFrame = node.stateDescription?.toString()
            assertNotNull("Animation frame is accessible", firstFrame)
            awaitNode { it.contentDescription?.toString() == description && it.stateDescription?.toString() != firstFrame }
            SystemClock.sleep(180)
            instrumentation.uiAutomation.takeScreenshot().also { screenshot ->
                requireNotNull(screenshot)
                File(output, "screen-${clip.actionId}.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                screenshot.recycle()
            }
        }
        assertEquals("DEV preview cannot alter game progress", beforePreview, snapshot())
        File(output, "report.json").writeText(JSONObject().put("upgrade", "164 -> 166, install -r")
            .put("allSixAnimationsAdvanceOnScreen", true).put("completePreviewVisible", true)
            .put("preferenceStoresPreserved", preferences.size).put("canvas", "240x240").put("clips", report).toString(2))
    }

    private fun snapshot(): String = JSONArray(preferences.map { name ->
        val values = context.getSharedPreferences(name, Context.MODE_PRIVATE).all.toSortedMap()
        JSONArray(listOf(name, JSONArray(values.map { (key, value) ->
            JSONArray(listOf(key, value?.javaClass?.simpleName, if (value is Set<*>) value.map { it.toString() }.sorted().toString() else value.toString()))
        })))
    }).toString()

    private fun awaitNode(scroll: Boolean = false, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val until = SystemClock.uptimeMillis() + 15_000
        var attempts = 0
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (predicate(node)) return node
            for (index in 0 until node.childCount) find(node.getChild(index))?.let { return it }
            return null
        }
        while (SystemClock.uptimeMillis() < until) {
            find(instrumentation.uiAutomation.rootInActiveWindow)?.let { return it }
            if (scroll && ++attempts % 5 == 0) {
                fun move(node: AccessibilityNodeInfo?): Boolean {
                    if (node == null) return false
                    if (node.isScrollable && node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true
                    for (index in 0 until node.childCount) if (move(node.getChild(index))) return true
                    return false
                }
                move(instrumentation.uiAutomation.rootInActiveWindow)
            }
            SystemClock.sleep(100)
        }
        error("Expected DEV control was not accessible")
    }

    private fun clickText(text: String, scroll: Boolean = false) {
        var node: AccessibilityNodeInfo? = awaitNode(scroll) { it.text?.toString() == text }
        while (node != null && !node.isClickable) node = node.parent
        assertTrue("Click $text", node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun awaitDescription(description: String) = awaitNode { it.contentDescription?.toString() == description }
}
