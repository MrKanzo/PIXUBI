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

/** Shared progress fixture for debug predecessor to debug candidate install-r. */
@RunWith(AndroidJUnit4::class)
class KartoProgressDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val baseline get() = File(context.filesDir, "karto-upgrade-baseline.json")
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

    @Test fun seedFixture() {
        assertEquals(167L, context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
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

    fun verifyUpgradeFixture() {
        assertTrue("Previous private file must survive install-r", baseline.isFile)
        assertEquals("All 15 preference stores survive install-r", baseline.readText(), snapshot())
        assertEquals(fixture(), WorldStorage.load(context))
        assertEquals(321, PetStorage(context).load()!!.coins)
        assertEquals("Коля", PlayerCollectionStore(context).load().nickname)
    }
    private fun snapshot(): String = JSONArray(preferences.map { name ->
        val values = context.getSharedPreferences(name, Context.MODE_PRIVATE).all.toSortedMap()
        JSONArray(listOf(name, JSONArray(values.map { (key, value) ->
            JSONArray(listOf(key, value?.javaClass?.simpleName, if (value is Set<*>) value.map { it.toString() }.sorted().toString() else value.toString()))
        })))
    }).toString()

}
