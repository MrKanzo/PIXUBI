package com.pixubi.game

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KliuchRigDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun neutralCompositesMatchReferencesAndThreeViewControlsWorkWithoutSaving() {
        val before = preferences()
        val rig = LoadedKliuchRig.load(context.assets)
        assertEquals(54, rig.images.size)
        val output = File(context.getExternalFilesDir(null), "kliuch-mk1-check").apply { mkdirs() }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (view in KliuchRigSpec.VIEW_IDS) {
            val reference = context.assets.open("${KliuchRigSpec.ASSET_ROOT}/MK1/$view/neutral.png").use {
                requireNotNull(BitmapFactory.decodeStream(it))
            }
            reference.density = Bitmap.DENSITY_NONE
            // Compare on both light and dark backgrounds to account for premultiplied PNG rounding.
            for (background in listOf(0xFF121E33.toInt(), 0xFFFFFFFF.toInt())) {
                val actual = Bitmap.createBitmap(rig.spec.width, rig.spec.height, Bitmap.Config.ARGB_8888)
                val expected = Bitmap.createBitmap(actual.width, actual.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(actual).apply { drawColor(background) }
                rig.draw(canvas, view, paint)
                Canvas(expected).apply { drawColor(background); drawBitmap(reference, 0f, 0f, paint) }
                val a = IntArray(actual.width * actual.height)
                val e = IntArray(a.size)
                actual.getPixels(a, 0, actual.width, 0, 0, actual.width, actual.height)
                expected.getPixels(e, 0, expected.width, 0, 0, expected.width, expected.height)
                var maxError = 0
                for (i in a.indices) for (shift in listOf(0, 8, 16, 24)) {
                    maxError = maxOf(maxError, kotlin.math.abs((a[i] ushr shift and 255) - (e[i] ushr shift and 255)))
                }
                assertTrue("$view neutral composite differs by $maxError", maxError <= 4)
                if (background == 0xFF121E33.toInt()) File(output, "neutral-$view.png").outputStream().use {
                    actual.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                actual.recycle(); expected.recycle()
            }
            reference.recycle()
        }
        rig.images.values.forEach { it.recycle() }
        val activity = instrumentation.startActivitySync(Intent(context, KliuchRigActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val captures = mutableSetOf<Int>()
            for (view in KliuchRigSpec.VIEW_IDS + "FRONT") {
                var chip: AccessibilityNodeInfo? = awaitNode { it.text?.toString() == view }
                while (chip != null && !chip.isClickable) chip = chip.parent
                assertTrue(chip?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
                val preview = awaitNode {
                    it.contentDescription?.toString() == "RIG/KLIUCH/MK1/$view" && it.stateDescription?.toString() == "ready"
                }
                instrumentation.waitForIdleSync()
                val bounds = Rect().also { preview.getBoundsInScreen(it) }
                assertEquals(bounds.width(), bounds.height())
                assertTrue(bounds.width() >= 240)
                val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                val cropped = Bitmap.createBitmap(screen, bounds.left, bounds.top, bounds.width(), bounds.height())
                val pixels = IntArray(cropped.width * cropped.height)
                cropped.getPixels(pixels, 0, cropped.width, 0, 0, cropped.width, cropped.height)
                captures += pixels.contentHashCode()
                File(output, "screen-$view.png").outputStream().use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
                cropped.recycle(); screen.recycle()
            }
            assertEquals("Three distinct views; returning to FRONT yields the same pixels", 3, captures.size)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            instrumentation.waitForIdleSync()
        }
        assertEquals("The rig inspector must not write player or developer preferences", before, preferences())
        File(output, "result.txt").writeText("KLIUCH/MK1: 54 decoded layers, 3 neutral comparisons on 2 backgrounds, FRONT/LEFT/RIGHT/FRONT UI, preferences unchanged. No movement test.\n")
    }

    private fun preferences(): Map<String, Map<String, Any?>> =
        File(context.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
            .filter { it.extension == "xml" }.associate { file ->
                file.name to context.getSharedPreferences(file.nameWithoutExtension, 0).all.toMap()
            }

    private fun awaitNode(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (predicate(node)) return node
            for (i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
            return null
        }
        val until = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < until) {
            find(instrumentation.uiAutomation.rootInActiveWindow)?.let { return it }
            SystemClock.sleep(100)
        }
        error("MK1 preview control did not become ready")
    }
}
