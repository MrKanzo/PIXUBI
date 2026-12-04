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
            for ((index, view) in (KliuchRigSpec.VIEW_IDS + "FRONT").withIndex()) {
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
                val cropped = awaitRenderedView(view, bounds, output)
                val pixels = IntArray(cropped.width * cropped.height)
                cropped.getPixels(pixels, 0, cropped.width, 0, 0, cropped.width, cropped.height)
                captures += pixels.contentHashCode()
                File(output, "screen-$index-$view.png").outputStream().use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
                cropped.recycle()
            }
            assertEquals("Three distinct views; returning to FRONT yields the same pixels", 3, captures.size)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            instrumentation.waitForIdleSync()
        }
        assertEquals("The rig inspector must not write player or developer preferences", before, preferences())
        File(output, "result.txt").writeText("KLIUCH/MK1: 54 decoded layers, 3 neutral comparisons on 2 backgrounds, FRONT/LEFT/RIGHT/FRONT UI, preferences unchanged. No movement test.\n")
    }

    /** Semantics can update before RenderThread presents the corresponding frame. */
    private fun awaitRenderedView(view: String, bounds: Rect, output: File): Bitmap {
        val reference = context.assets.open("${KliuchRigSpec.ASSET_ROOT}/MK1/$view/neutral.png").use {
            requireNotNull(BitmapFactory.decodeStream(it))
        }.apply { density = Bitmap.DENSITY_NONE }
        // Independent supplied image, rather than the layer renderer under test.
        val expected = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
        val scale = minOf(expected.width * .84f / reference.width, expected.height * .84f / reference.height)
        Canvas(expected).apply {
            drawColor(0xFF121E33.toInt())
            translate((expected.width - reference.width * scale) / 2, (expected.height - reference.height * scale) / 2)
            scale(scale, scale)
            drawBitmap(reference, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        reference.recycle()
        val expectedPixels = IntArray(expected.width * expected.height)
        expected.getPixels(expectedPixels, 0, expected.width, 0, 0, expected.width, expected.height)
        expected.recycle()
        val until = SystemClock.uptimeMillis() + 10_000
        var previous: IntArray? = null
        var difference = Double.POSITIVE_INFINITY
        do {
            instrumentation.waitForIdleSync()
            val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            val crop = Bitmap.createBitmap(screen, bounds.left, bounds.top, bounds.width(), bounds.height())
            screen.recycle()
            val pixels = IntArray(expectedPixels.size)
            crop.getPixels(pixels, 0, crop.width, 0, 0, crop.width, crop.height)
            var delta = 0L
            for (i in pixels.indices) for (shift in listOf(0, 8, 16)) {
                delta += kotlin.math.abs((pixels[i] ushr shift and 255) - (expectedPixels[i] ushr shift and 255))
            }
            difference = delta.toDouble() / (pixels.size * 3)
            if (difference <= 2.0 && previous?.contentEquals(pixels) == true) return crop
            previous = pixels
            File(output, "waiting-$view.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            crop.recycle()
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < until)
        error("$view did not present a stable reference-matching frame; mean RGB error=$difference")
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
