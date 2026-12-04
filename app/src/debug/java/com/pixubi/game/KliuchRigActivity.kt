package com.pixubi.game

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Debug-only Activity; no WorldStorage, bridge, background game loop or persistent selection. */
class KliuchRigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ключик-12 · MK1", style = MaterialTheme.typography.titleLarge)
                        KliuchRigPreview(assets)
                        OutlinedButton(onClick = { finish() }) { Text("← Назад") }
                    }
                }
            }
        }
    }
}

@Composable private fun KliuchRigPreview(assets: AssetManager) {
    val loaded by produceState<Result<LoadedKliuchRig>?>(null, assets) {
        value = withContext(Dispatchers.IO) { runCatching { LoadedKliuchRig.load(assets) } }
    }
    var viewId by remember { mutableStateOf("FRONT") }
    val rig = loaded?.getOrNull()
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KliuchRigSpec.VIEW_IDS.forEach { id ->
            FilterChip(viewId == id, { viewId = id }, label = { Text(id) })
        }
    }
    Canvas(Modifier.size(240.dp).semantics {
        contentDescription = "RIG/KLIUCH/MK1/$viewId"
        stateDescription = if (rig != null) "ready" else if (loaded == null) "loading" else "error"
    }) {
        drawRect(Color(0xFF121E33))
        rig?.let { loadedRig ->
            drawIntoCanvas { canvas ->
                val ratio = minOf(size.width * .84f / loadedRig.spec.width,
                    size.height * .84f / loadedRig.spec.height)
                val native = canvas.nativeCanvas
                val checkpoint = native.save()
                try {
                    native.translate((size.width - loadedRig.spec.width * ratio) / 2,
                        (size.height - loadedRig.spec.height * ratio) / 2)
                    native.scale(ratio, ratio)
                    loadedRig.draw(native, viewId, paint)
                } finally { native.restoreToCount(checkpoint) }
            }
        }
    }
    loaded?.exceptionOrNull()?.let { Text("Не вдалося завантажити MK1: ${it.message}") }
    Text("Три ракурси · нейтральна стійка · 240×240")
}

internal class LoadedKliuchRig(val spec: KliuchRigSpec, val images: Map<String, Bitmap>) {
    fun draw(canvas: AndroidCanvas, viewId: String, paint: Paint) {
        spec.views.getValue(viewId).parts.forEach { part ->
            canvas.drawBitmap(images.getValue(part.file), part.x.toFloat(), part.y.toFloat(), paint)
        }
    }

    companion object {
        fun load(assets: AssetManager): LoadedKliuchRig {
            val root = KliuchRigSpec.ASSET_ROOT
            val spec = assets.open("$root/manifest.json").bufferedReader().use { KliuchRigSpec.parse(it.readText()) }
            val images = spec.views.values.flatMap { it.parts }.associate { part ->
                val bytes = assets.open("$root/${part.file}").use { it.readBytes() }
                val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                require(hash == part.sha256) { "Checksum: ${part.file}" }
                val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                    BitmapFactory.Options().apply { inScaled = false })) { "PNG: ${part.file}" }
                require(bitmap.width == part.width && bitmap.height == part.height && bitmap.hasAlpha())
                bitmap.density = Bitmap.DENSITY_NONE // Positions are source pixels; only the viewport scales them.
                part.file to bitmap
            }
            return LoadedKliuchRig(spec, images)
        }
    }
}
