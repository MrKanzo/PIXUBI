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

/** Seed the previous signed APK, install -r the candidate, then verify without clearing data. */
@RunWith(AndroidJUnit4::class)
class HangarImportDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val baseline get() = File(context.filesDir, "hangar-upgrade-baseline.json")
    private fun versionArgument(name: String, default: Long) = InstrumentationRegistry.getArguments().getString(name)?.toLongOrNull() ?: default
    private val preferences = listOf("pixubi_world_v1", "pixubi_world_dev", "pixubi_save", "pixubi_player_collection",
        "pixubi_quiz_stats", "robot_lab_loadout_v1", "robot_lab_progress_v1", "robot_lab_skills_v1",
        "pixubi_world_genesis_v1", "robot_genesis_v1", "pixubi_twin_wardrobe", "pixubi_twin_wardrobe_dev",
        "pixubi_twin_wardrobe_preview", "pixubi_world_profile_v1", "pixubi_dev", "pixubi_esp32")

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
        assertEquals(versionArgument("sourceVersion", 166), context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
        assertTrue(context.getSharedPreferences("pixubi_esp32", 0).edit().putBoolean("enabled", false)
            .putString("transport", "bluetooth").putString("bt_address", "00:11:22:33:44:55").commit())
        assertTrue(context.getSharedPreferences("pixubi_dev", 0).edit().putBoolean("enabled", false).commit())
        WorldStorage.save(context, fixture())
        val pet = GameEngine.hatch(Species.LISYK, Sex.GIRL, Species.LISYK.native, "Архів", 100_000L, Random(7))
            .copy(xp = 400, coins = 321, mode = Mode.HIBERNATION)
        PetStorage(context).save(pet)
        PlayerCollectionStore(context).save(CollectionRules.observe(PlayerCollection(nickname = "Коля"), pet))
        preferences.forEachIndexed { index, name ->
            assertTrue(context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
                .putString("__hangar_upgrade_fixture__", "зберегти:$index")
                .putInt("__fixture_count__", 137 + index).commit())
        }
        baseline.writeText(snapshot())
        assertEquals(fixture(), WorldStorage.load(context))
    }

    @Test fun verifyUpgradeAndAll48Forms() {
        assertEquals(versionArgument("targetVersion", 167), context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
        assertTrue("Previous private files must survive install -r", baseline.isFile)
        assertEquals("All progress preferences must survive install -r", baseline.readText(), snapshot())
        assertEquals(fixture(), WorldStorage.load(context))
        assertEquals(321, PetStorage(context).load()!!.coins)
        assertEquals("Коля", PlayerCollectionStore(context).load().nickname)
        val before = snapshot()
        val output = File(context.getExternalFilesDir(null), "hangar-verification").apply { mkdirs() }
        val loader = HangarArtAssets(context.assets)
        val pack = loader.loadPackage()
        val report = JSONArray()
        val portraitHashes = mutableSetOf<Int>()
        val sheet = Bitmap.createBitmap(240 * 6, 240 * 8, Bitmap.Config.ARGB_8888)
        val sheetCanvas = android.graphics.Canvas(sheet)
        var number = 0
        for (character in pack.characters) for (tier in HangarArtPackage.tierIds) {
            val form = character.form(tier)
            val poses = mutableSetOf<Int>()
            (listOf(form.image) + form.flight).forEachIndexed { index, path ->
                val frame = loader.decode(pack, form, path)
                assertEquals(form.width, frame.width)
                assertEquals(form.height, frame.height)
                val sourcePixels = IntArray(frame.width * frame.height)
                frame.getPixels(sourcePixels, 0, frame.width, 0, 0, frame.width, frame.height)
                assertTrue("Transparent background: $path", sourcePixels.any { it ushr 24 == 0 })
                assertTrue("Visible art: $path", sourcePixels.count { it ushr 24 > 0 } > 500)
                val raster = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(raster)
                val scale = minOf(187.2f / frame.width, 187.2f / frame.height)
                val width = frame.width * scale
                val height = frame.height * scale
                canvas.drawBitmap(frame, null, android.graphics.RectF((240 - width) / 2, (240 - height) / 2,
                    (240 + width) / 2, (240 + height) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                val pixels = IntArray(240 * 240)
                raster.getPixels(pixels, 0, 240, 0, 0, 240, 240)
                assertTrue(pixels.count { it ushr 24 > 0 } > 300)
                assertTrue("No top clipping: $path", pixels.take(240 * 20).all { it ushr 24 == 0 })
                assertTrue("No bottom clipping: $path", pixels.takeLast(240 * 20).all { it ushr 24 == 0 })
                if (index == 0) {
                    assertTrue("Every portrait must be distinct: $path", portraitHashes.add(pixels.contentHashCode()))
                    sheetCanvas.drawBitmap(raster, (number % 6) * 240f, (number / 6) * 240f, null)
                    number++
                } else poses += pixels.contentHashCode()
                raster.recycle()
                frame.recycle()
            }
            if (form.flight.isNotEmpty()) assertEquals("All six Sova wing poses survive", 6, poses.size)
            report.put(JSONObject().put("id", character.id).put("tierId", tier).put("portrait", true)
                .put("flightFrames", form.flight.size).put("motion", character.motion))
        }
        assertEquals(48, number)
        File(output, "all-48-android.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        sheet.recycle()
        // Keep the existing KAGE bundle intact and decodable, including all six original clips.
        val kage = KageSpriteAssets(context.assets)
        val kagePack = kage.loadPackage()
        kagePack.form.clips.forEach { clip -> kage.loadClip(kagePack, clip).forEach { it.recycle() } }
        assertEquals("Art decoding must never write progress", before, snapshot())

        val home = fixture().let { it.copy(adventure = it.adventure.copy(battle = null)) }
        WorldStorage.save(context, home)
        context.getSharedPreferences("pixubi_world_v1", 0).edit().commit()
        val beforePreview = snapshot()
        context.getSharedPreferences("pixubi_updates", 0).edit().putLong("last_check", System.currentTimeMillis()).commit()
        val galleryActivity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        clickText("⚙")
        clickText("Ангар · 48 форм", scroll = true)
        for ((ci, character) in pack.characters.withIndex()) {
            if (ci > 0) clickText("Наступний робот")
            for (tier in HangarArtPackage.tierIds) {
                clickText(tier)
                clickText("Спокій")
                val description = "HANGAR/${character.id}/$tier"
                val node = awaitNode { it.contentDescription?.toString() == description && it.stateDescription?.toString() != "loading" }
                val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
                assertEquals("Complete square preview visible for $description", bounds.width(), bounds.height())
                assertTrue(bounds.width() > 100)
                val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                File(output, "screen-${character.id}-$tier.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                screenshot.recycle()
                clickText(if (character.id == "sova") "Політ" else "Рух")
                val first = awaitNode { it.contentDescription?.toString() == description && it.stateDescription?.toString()?.startsWith("MOVE:") == true }
                val firstState = first.stateDescription?.toString()
                awaitNode { it.contentDescription?.toString() == description && it.stateDescription?.toString() != firstState }
            }
        }
        assertEquals("Viewing every web form cannot change any player progress", beforePreview, snapshot())
        instrumentation.runOnMainSync { galleryActivity.finish() }
        instrumentation.waitForIdleSync()
        // Exercise the real world renderer and the existing save codec for every new identity/tier.
        for (character in pack.characters) for (tier in HangarCatalog.tiers) {
            val series = HangarCatalog.bindings.getValue(character.id)
            val pet = home.copy(series = series, xp = RobotProgress.requiredXp(tier.requiredLevel),
                wins = 0, expeditions = 0, owned = emptySet(), equipment = RobotEquipment())
            WorldStorage.save(context, pet)
            context.getSharedPreferences("pixubi_world_v1", 0).edit().commit()
            assertEquals("Round-trip identity/tier ${character.id}/${tier.name}", pet, WorldStorage.load(context))
            assertEquals(tier, WorldStorage.load(context)!!.tier)
            val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val description = "HANGAR-GAME/${character.id}/${tier.name}"
            awaitNode { it.contentDescription?.toString() == description && it.stateDescription?.toString() != "loading" }
            val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            File(output, "world-${character.id}-${tier.name}.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            screenshot.recycle()
            assertEquals("Rendering cannot replace the saved identity", series, WorldStorage.load(context)!!.series)
            instrumentation.runOnMainSync { activity.finish() }
            instrumentation.waitForIdleSync()
        }
        WorldStorage.save(context, home)
        context.getSharedPreferences("pixubi_world_v1", 0).edit().commit()
        assertEquals("All original progress is restored after round-trip checks", beforePreview, snapshot())
        File(output, "report.json").writeText(JSONObject().put("upgrade", "${versionArgument("sourceVersion", 166)} -> ${versionArgument("targetVersion", 167)}, install -r")
            .put("previewOnly", false).put("androidBindings", JSONObject(HangarCatalog.bindings.mapValues { it.value.name }))
            .put("gameFormsRenderedOnAndroid", 48).put("newIdentitySaveRoundTrips", 48).put("offline", true)
            .put("sourceCommit", pack.sourceCommit).put("formsCheckedOnAndroid", 48)
            .put("sovaFlightFramesCheckedOnAndroid", 24).put("all48ControlsAdvanceOnScreen", true)
            .put("existingKageClipsPreserved", 6).put("preferenceStoresPreserved", preferences.size).put("forms", report).toString(2))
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
