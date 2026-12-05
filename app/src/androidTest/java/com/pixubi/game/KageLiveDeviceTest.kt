package com.pixubi.game

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KageLiveDeviceTest {
    @Test fun realRendererAdvancesAndPreservesPreferences() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val prefs = File(context.applicationInfo.dataDir, "shared_prefs")
        fun snapshot() = prefs.listFiles()?.sortedBy { it.name }?.associate { it.name to it.readText() }.orEmpty()
        val activity = inst.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val phase = mutableFloatStateOf(0f)
        val action = mutableStateOf(RobotAction.IDLE)
        lateinit var host: ComposeView
        inst.runOnMainSync {
            host = ComposeView(activity)
            activity.setContentView(host)
            host.setContent {
                RobotPreview(if(action.value == RobotAction.IDLE) RobotView.FRONT else RobotView.RIGHT,
                    action.value, RobotFace.NEUTRAL, RobotLoadout(series = RobotSeries.KAGE),
                    phase.floatValue, false, Modifier.fillMaxSize())
            }
        }
        inst.waitForIdleSync()
        SystemClock.sleep(800)
        val before = snapshot()
        val out = File(context.getExternalFilesDir(null), "kage-live-verification").apply { mkdirs() }
        fun capture(): Bitmap {
            lateinit var result: Bitmap
            inst.runOnMainSync {
                result = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
                host.draw(Canvas(result))
            }
            return result
        }
        for (a in listOf(RobotAction.IDLE, RobotAction.WALK, RobotAction.RUN, RobotAction.JUMP, RobotAction.NINJA_DASH)) {
            inst.runOnMainSync { action.value = a; phase.floatValue = 0f }
            val deadline = SystemClock.uptimeMillis() + 15000
            var loaded = false
            while (SystemClock.uptimeMillis() < deadline) {
                fun found(n: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
                    if(n == null) return false
                    if(n.contentDescription?.toString() == "KAGE/MK1 live · ${a.name}") return true
                    return (0 until n.childCount).any { found(n.getChild(it)) }
                }
                if(found(inst.uiAutomation.rootInActiveWindow)) { loaded = true; break }
                SystemClock.sleep(100)
            }
            assertTrue("Bundled renderer loaded: $a", loaded)
            SystemClock.sleep(300)
            val first = capture()
            inst.runOnMainSync { phase.floatValue = .5f }
            inst.waitForIdleSync(); SystemClock.sleep(300)
            val second = capture()
            assertFalse("Live frames advance: $a", first.sameAs(second))
            File(out, "$a.png").outputStream().use { second.compress(Bitmap.CompressFormat.PNG, 100, it) }
            first.recycle(); second.recycle()
        }
        assertEquals("Renderer must not write progress", before, snapshot())
        inst.runOnMainSync { activity.finish() }
    }
}
