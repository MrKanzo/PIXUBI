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
class KartoRigDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun neutralCompositesMatchReferencesAndThreeViewControlsWorkWithoutSaving() {
        KartoProgressDeviceTest().verifyUpgradeFixture()
        val before = preferences()
        val rig = LoadedKartoRig.load(context.assets)
        assertEquals(58, rig.images.size)
        val output = File(context.getExternalFilesDir(null), "karto-mk2-check").apply { mkdirs() }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (view in KartoRigSpec.VIEW_IDS) {
            val reference = context.assets.open("${KartoRigSpec.ASSET_ROOT}/KARTO/MK2/$view/neutral.png").use {
                requireNotNull(BitmapFactory.decodeStream(it))
            }
            reference.density = Bitmap.DENSITY_NONE
            // Compare on both light and dark backgrounds to account for premultiplied PNG rounding.
            for (background in listOf(0xFF121E33.toInt(), 0xFFFFFFFF.toInt())) {
                val actual = Bitmap.createBitmap(rig.spec.width, rig.spec.height, Bitmap.Config.ARGB_8888)
                val expected = Bitmap.createBitmap(actual.width, actual.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(actual).apply { drawColor(background) }
                rig.draw(canvas, view, 0.0, paint)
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
        verifyArticulatedCycle(rig, output, paint)
        rig.images.values.forEach { it.recycle() }
        val activity = instrumentation.startActivitySync(Intent(context, KartoRigActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val captures = mutableSetOf<Int>()
            for ((index, view) in (KartoRigSpec.VIEW_IDS + "FRONT").withIndex()) {
                var chip: AccessibilityNodeInfo? = awaitNode { it.text?.toString() == view }
                while (chip != null && !chip.isClickable) chip = chip.parent
                assertTrue(chip?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
                val preview = awaitNode {
                    it.contentDescription?.toString() == "RIG/KARTO/MK2/$view" && it.stateDescription?.toString() == "ready/paused/0.000"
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
                for ((label, phase) in listOf("Поза +" to .25, "Поза −" to .75, "Спокій" to 0.0)) {
                    click(label)
                    val state = "ready/paused/" + java.lang.String.format(java.util.Locale.ROOT, "%.3f", phase)
                    awaitNode { it.contentDescription?.toString() == "RIG/KARTO/MK2/$view" && it.stateDescription?.toString() == state }
                    val frame = awaitRenderedPose(view, phase, bounds)
                    File(output, "pose-$index-$view-$phase.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    frame.recycle()
                }
            }
            click("Рух")
            val first = awaitNode { it.stateDescription?.toString()?.startsWith("ready/playing/") == true }.stateDescription.toString()
            awaitNode { it.stateDescription?.toString()?.startsWith("ready/playing/") == true && it.stateDescription.toString() != first }
            click("Пауза")
            awaitNode { it.stateDescription?.toString()?.startsWith("ready/paused/") == true }
            click("Спокій")
            assertEquals("Three distinct views; returning to FRONT yields the same pixels", 3, captures.size)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            instrumentation.waitForIdleSync()
        }
        assertEquals("The rig inspector must not write player or developer preferences", before, preferences())
        File(output, "result.txt").writeText("KARTO/MK2: 58 decoded layers; three neutral references on dark/light; 3x61 articulated source frames; 240x240 renders; UI views, poses, play/pause; previous debug install-r fixture and preferences preserved.\n")
    }

    /** Semantics can update before RenderThread presents the corresponding frame. */
    private fun awaitRenderedView(view: String, bounds: Rect, output: File): Bitmap {
        val reference = context.assets.open("${KartoRigSpec.ASSET_ROOT}/KARTO/MK2/$view/neutral.png").use {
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

    /** Independent oracle: replay ancestor rotations with Canvas, without RigAffine/transforms(). */
    private fun drawOracle(canvas: Canvas, rig: LoadedKartoRig, id: String, phase: Double, paint: Paint) {
        val view = rig.spec.views.getValue(id)
        val byId = view.parts.associateBy { it.id }
        for (part in view.parts) {
            val chain = mutableListOf(part)
            var parent = part.parentId
            while (parent != null) {
                val node = byId.getValue(parent)
                chain.add(node); parent = node.parentId
            }
            val checkpoint = canvas.save()
            for (node in chain.asReversed()) canvas.rotate(((view.checkPose[node.id] ?: 0.0) *
                kotlin.math.sin(2 * Math.PI * phase)).toFloat(), node.pivotX.toFloat(), node.pivotY.toFloat())
            canvas.drawBitmap(rig.images.getValue(part.file), part.x.toFloat(), part.y.toFloat(), paint)
            canvas.restoreToCount(checkpoint)
        }
    }

    private fun pixels(bitmap: Bitmap) = IntArray(bitmap.width * bitmap.height).also {
        bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }

    private fun meanError(a: IntArray, b: IntArray): Double {
        var error = 0L
        for (i in a.indices) for (shift in listOf(0, 8, 16, 24))
            error += kotlin.math.abs((a[i] ushr shift and 255) - (b[i] ushr shift and 255))
        return error.toDouble() / (a.size * 4)
    }

    private fun verifyArticulatedCycle(rig: LoadedKartoRig, output: File, paint: Paint) {
        for (view in KartoRigSpec.VIEW_IDS) {
            val hashes = mutableSetOf<Int>()
            for (i in 0..60) {
                val phase = i / 60.0
                val actual = Bitmap.createBitmap(rig.spec.width, rig.spec.height, Bitmap.Config.ARGB_8888)
                val expected = Bitmap.createBitmap(actual.width, actual.height, Bitmap.Config.ARGB_8888)
                rig.draw(Canvas(actual), view, phase, paint)
                drawOracle(Canvas(expected), rig, view, phase, paint)
                val a = pixels(actual)
                assertTrue("$view/$i parent transform differs from ancestor oracle", meanError(a, pixels(expected)) < .25)
                // A transparent border proves the full source frame is not clipped.
                assertTrue(a.take(actual.width * 12).all { it ushr 24 == 0 })
                assertTrue(a.takeLast(actual.width * 12).all { it ushr 24 == 0 })
                for (y in 0 until actual.height) {
                    assertTrue(a[y * actual.width] ushr 24 == 0)
                    assertTrue(a[(y+1) * actual.width-1] ushr 24 == 0)
                }
                hashes += a.contentHashCode()
                if (i in listOf(0, 15, 45)) {
                    File(output, "source-$view-$i.png").outputStream().use { actual.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    val viewport = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                    rig.drawViewport(Canvas(viewport), view, phase, paint)
                    File(output, "viewport-$view-$i.png").outputStream().use { viewport.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    viewport.recycle()
                }
                actual.recycle(); expected.recycle()
            }
            assertTrue("Actual articulated raster must change over the cycle", hashes.size > 20)
        }
    }

    private fun awaitRenderedPose(view: String, phase: Double, bounds: Rect): Bitmap {
        val rig = LoadedKartoRig.load(context.assets)
        val expected = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
        Canvas(expected).apply {
            drawColor(0xFF121E33.toInt())
            val ratio = minOf(width * .84f / rig.spec.width, height * .84f / rig.spec.height)
            translate((width-rig.spec.width*ratio)/2, (height-rig.spec.height*ratio)/2)
            scale(ratio, ratio)
            drawOracle(this, rig, view, phase, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        rig.images.values.forEach { it.recycle() }
        val oracle = pixels(expected); expected.recycle()
        val until = SystemClock.uptimeMillis()+10_000
        var previous: IntArray? = null
        do {
            instrumentation.waitForIdleSync()
            val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            val crop = Bitmap.createBitmap(screen, bounds.left, bounds.top, bounds.width(), bounds.height())
            screen.recycle()
            val current = pixels(crop)
            if (meanError(current, oracle) < 1.5 && previous?.contentEquals(current) == true) return crop
            previous = current; crop.recycle(); SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < until)
        error("$view/$phase not presented as a stable oracle-matching frame")
    }

    private fun click(text: String) {
        var node: AccessibilityNodeInfo? = awaitNode { it.text?.toString() == text }
        while (node != null && !node.isClickable) node = node.parent
        assertTrue("Click $text", node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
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
        error("MK2 preview control did not become ready")
    }
}
