package com.pixubi.game

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Read-only debug sandbox: no game loop, bridge, selection persistence or save access. */
class KartoRigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Карто · MK2", style = MaterialTheme.typography.titleLarge)
                        KartoRigPreview(assets)
                        OutlinedButton(onClick = { finish() }) { Text("← Назад") }
                    }
                }
            }
        }
    }
}

@Composable private fun KartoRigPreview(assets: AssetManager) {
    val loaded by produceState<Result<LoadedKartoRig>?>(null, assets) {
        value = withContext(Dispatchers.IO) { runCatching { LoadedKartoRig.load(assets) } }
    }
    var viewId by remember { mutableStateOf("FRONT") }
    var phase by remember { mutableDoubleStateOf(0.0) }
    var playing by remember { mutableStateOf(false) }
    val rig = loaded?.getOrNull()
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    LaunchedEffect(playing, rig) {
        if (playing && rig != null) {
            var previous = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                phase = (phase + (now - previous).coerceAtMost(100_000_000L) / 3_000_000_000.0) % 1.0
                previous = now
            }
        }
    }
    DisposableEffect(rig) { onDispose { rig?.images?.values?.forEach { it.recycle() } } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KartoRigSpec.VIEW_IDS.forEach { id ->
            FilterChip(viewId == id, { viewId = id }, label = { Text(id) })
        }
    }
    Canvas(Modifier.size(240.dp).semantics {
        contentDescription = "RIG/KARTO/MK2/$viewId"
        stateDescription = if (rig != null) "ready/${if (playing) "playing" else "paused"}/${String.format(Locale.ROOT, "%.3f", phase)}"
            else if (loaded == null) "loading" else "error"
    }) {
        drawRect(Color(0xFF121E33))
        rig?.let { loadedRig ->
            drawIntoCanvas { canvas ->
                // A source viewport of exactly 240x240; Android density only scales its presentation.
                val native = canvas.nativeCanvas
                val checkpoint = native.save()
                try {
                    native.scale(size.width / 240f, size.height / 240f)
                    loadedRig.drawViewport(native, viewId, phase, paint)
                } finally { native.restoreToCount(checkpoint) }
            }
        }
    }
    loaded?.exceptionOrNull()?.let { Text("Не вдалося завантажити MK2: ${it.message}") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ playing = false; phase = 0.0 }) { Text("Спокій") }
        OutlinedButton({ playing = false; phase = .25 }) { Text("Поза +") }
        OutlinedButton({ playing = false; phase = .75 }) { Text("Поза −") }
    }
    Button({ playing = !playing }, enabled = rig != null) { Text(if (playing) "Пауза" else "Рух") }
    Slider(phase.toFloat(), { playing = false; phase = it.toDouble() }, enabled = rig != null)
    Text("240×240 · пробний рух суглобів")
}

internal class LoadedKartoRig(val spec: KartoRigSpec, val images: Map<String, Bitmap>) {
    fun draw(canvas: AndroidCanvas, viewId: String, phase: Double, paint: Paint) {
        val view = spec.views.getValue(viewId)
        val transforms = view.transforms(phase)
        view.parts.forEach { part ->
            val t = transforms.getValue(part.id)
            val matrix = Matrix().apply { setValues(floatArrayOf(t.a.toFloat(), t.c.toFloat(), t.tx.toFloat(),
                t.b.toFloat(), t.d.toFloat(), t.ty.toFloat(), 0f, 0f, 1f)) }
            val checkpoint = canvas.save()
            try {
                canvas.concat(matrix)
                canvas.drawBitmap(images.getValue(part.file), part.x.toFloat(), part.y.toFloat(), paint)
            } finally { canvas.restoreToCount(checkpoint) }
        }
    }

    fun drawViewport(canvas: AndroidCanvas, viewId: String, phase: Double, paint: Paint) {
        val ratio = minOf(240f * .84f / spec.width, 240f * .84f / spec.height)
        val checkpoint = canvas.save()
        try {
            canvas.translate((240 - spec.width * ratio) / 2, (240 - spec.height * ratio) / 2)
            canvas.scale(ratio, ratio)
            draw(canvas, viewId, phase, paint)
        } finally { canvas.restoreToCount(checkpoint) }
    }

    companion object {
        fun load(assets: AssetManager): LoadedKartoRig {
            val root = KartoRigSpec.ASSET_ROOT
            val spec = assets.open("$root/manifest.json").bufferedReader().use { KartoRigSpec.parse(it.readText()) }
            val images = mutableMapOf<String, Bitmap>()
            try {
                spec.views.values.flatMap { it.parts }.forEach { part ->
                    val bytes = assets.open("$root/${part.file}").use { it.readBytes() }
                    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    require(hash == part.sha256) { "Checksum: ${part.file}" }
                    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                        BitmapFactory.Options().apply { inScaled = false })) { "PNG: ${part.file}" }
                    images[part.file] = bitmap
                    require(bitmap.width == part.width && bitmap.height == part.height && bitmap.hasAlpha())
                    bitmap.density = Bitmap.DENSITY_NONE
                }
                return LoadedKartoRig(spec, images)
            } catch (error: Exception) {
                images.values.forEach { it.recycle() }
                throw error
            }
        }
    }
}
