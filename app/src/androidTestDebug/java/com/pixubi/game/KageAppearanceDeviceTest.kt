package com.pixubi.game

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Compare the live RobotPreview to independent art, never to the rejected vector model. */
@RunWith(AndroidJUnit4::class)
class KageAppearanceDeviceTest {
    private data class Scene(val name: String, val view: RobotView, val action: RobotAction,
        val face: RobotFace = RobotFace.NEUTRAL,
        val loadout: RobotLoadout = RobotLoadout(series = RobotSeries.KAGE))
    private data class Frame(val scene: Scene, val phase: Float, val reference: Boolean, val token: Int)

    @Test fun gameKeepsDetailedAppearanceAndMotionWithoutWritingProgress() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val output = File(context.getExternalFilesDir(null), "kage-appearance").apply { mkdirs() }
        fun preferences() = File(context.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
            .filter { it.extension == "xml" }.associate { it.name to it.readText() }
        val before = preferences()
        val activity = inst.startActivitySync(Intent(context, KageComparisonActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val initial = Scene("IDLE_FRONT", RobotView.FRONT, RobotAction.IDLE)
        val state = mutableStateOf(Frame(initial, 0f, true, 0))
        var requestedToken = 0
        var rendered = CountDownLatch(1)
        lateinit var host: ComposeView
        inst.runOnMainSync {
            host = ComposeView(activity)
            val root = FrameLayout(activity)
            root.addView(host, FrameLayout.LayoutParams(240, 240))
            activity.setContentView(root)
            host.setContent {
                val frame = state.value
                val modifier = Modifier.fillMaxSize().background(Color(0xFF182940)).drawWithContent {
                    drawContent()
                    if (frame.token == requestedToken) rendered.countDown()
                }
                val scene = frame.scene
                if (frame.reference) KapturPreview(KageGait.view(scene.view,scene.action), KapturClipId.forAction(scene.action), scene.face,
                    scene.loadout, frame.phase, false, modifier)
                else RobotPreview(scene.view, scene.action, scene.face,
                    scene.loadout, frame.phase, false, modifier)
            }
        }
        fun capture(scene: Scene, phase: Float, reference: Boolean): Bitmap {
            val latch = CountDownLatch(1)
            inst.runOnMainSync {
                requestedToken++
                rendered = latch
                state.value = Frame(scene, phase, reference, requestedToken)
            }
            assertTrue("Compose drew ${scene.name} phase=$phase reference=$reference", latch.await(15, TimeUnit.SECONDS))
            inst.waitForIdleSync()
            // Supplied sprites load asynchronously in the rejected build. Wait for those loads
            // before capturing, so the temporary vector fallback cannot hide the regression.
            android.os.SystemClock.sleep(500)
            lateinit var result: Bitmap
            inst.runOnMainSync {
                assertEquals(240, host.width)
                assertEquals(240, host.height)
                result = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                host.draw(Canvas(result))
            }
            return result
        }
        fun save(bitmap: Bitmap, name: String) = File(output, name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val scenes = listOf(initial,
            Scene("IDLE_RIGHT", RobotView.RIGHT, RobotAction.IDLE),
            Scene("WALK_FRONT", RobotView.FRONT, RobotAction.WALK),
            Scene("WALK_RIGHT", RobotView.RIGHT, RobotAction.WALK),
            Scene("RUN_RIGHT", RobotView.RIGHT, RobotAction.RUN),
            Scene("JUMP_RIGHT", RobotView.RIGHT, RobotAction.JUMP),
            Scene("DASH_RIGHT", RobotView.RIGHT, RobotAction.NINJA_DASH),
            Scene("WALK_LEFT", RobotView.LEFT, RobotAction.WALK),
            Scene("HAPPY_FRONT", RobotView.FRONT, RobotAction.IDLE, RobotFace.HAPPY),
            Scene("EQUIPPED_FRONT", RobotView.FRONT, RobotAction.IDLE,
                loadout = RobotLoadout(series = RobotSeries.KAGE,
                    equipment = RobotEquipment().equip(RobotGear.HELMET_SHADOW))))
        val failures = mutableListOf<String>()
        val report = JSONArray()
        try {
            // The trace below checks game routing. This separate comparison checks art, using
            // a test-only raster prepared from the independent source, not the loaded atlas.
            for (view in RobotView.entries) {
                val independent = inst.context.assets.open("kaptur-reference/${view.name}.png").use {
                    requireNotNull(android.graphics.BitmapFactory.decodeStream(it))
                }
                val backdrop = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                Canvas(backdrop).apply {
                    drawColor(0xFF182940.toInt())
                    drawBitmap(independent, 0f, 0f, null)
                }
                val actual = capture(Scene("REFERENCE_${view.name}", view, RobotAction.IDLE), 0f, false)
                val matching = IntArray(240 * 240)
                val captured = IntArray(240 * 240)
                backdrop.getPixels(matching, 0, 240, 0, 0, 240, 240)
                actual.getPixels(captured, 0, 240, 0, 0, 240, 240)
                val differing = matching.indices.count { i ->
                    listOf(0,8,16).any { shift ->
                        kotlin.math.abs(((matching[i] ushr shift) and 255) - ((captured[i] ushr shift) and 255)) > 4
                    }
                }
                assertTrue("Independent canonical sample ${view.name}: $differing pixels", differing < 100)
                save(actual, "canonical-${view.name}.png")
                independent.recycle(); backdrop.recycle(); actual.recycle()
            }
            for (scene in scenes) {
                val hashes = mutableSetOf<Int>()
                for ((index, phase) in listOf(0f, .25f, .5f, .75f).withIndex()) {
                    val reference = capture(scene, phase, true)
                    val actual = capture(scene, phase, false)
                    val equal = actual.sameAs(reference)
                    val pixels = IntArray(240 * 240)
                    actual.getPixels(pixels, 0, 240, 0, 0, 240, 240)
                    assertTrue("Visible model: ${scene.name}", pixels.count { it != 0xFF182940.toInt() } > 1000)
                    hashes += pixels.contentHashCode()
                    save(reference, "reference-${scene.name}-$index.png")
                    save(actual, "game-${scene.name}-$index.png")
                    report.put(JSONObject().put("scene", scene.name).put("phase", phase)
                        .put("matchesDetailedOriginal", equal))
                    if (!equal) failures += "${scene.name}/$phase"
                    reference.recycle(); actual.recycle()
                }
                if (scene.action != RobotAction.IDLE) assertTrue("Motion advances: ${scene.name}", hashes.size > 1)
            }
            assertEquals("Visual rendering cannot write game progress", before, preferences())
        } finally {
            File(output, "report.json").writeText(JSONObject().put("viewport", "240x240")
                .put("comparisons", report).put("mismatches", JSONArray(failures)).toString(2))
            inst.runOnMainSync { activity.finish() }
        }
        assertTrue("Game must retain detailed hood, visor, scarf and silhouette: $failures", failures.isEmpty())
    }
}
