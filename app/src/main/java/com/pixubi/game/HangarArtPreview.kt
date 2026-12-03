package com.pixubi.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Local inspection only; all selection state is ephemeral and independent of game saves. */
@Composable internal fun HangarArtPreview() {
    val assets = LocalContext.current.assets
    val loader = remember(assets) { HangarArtAssets(assets) }
    val result = remember(loader) { runCatching { loader.loadPackage() } }
    val pack = result.getOrNull()
    if (pack == null) {
        Text("Пакет ангара недоступний: ${result.exceptionOrNull()?.message}")
        return
    }
    var selectedId by remember { mutableStateOf(pack.characters.first().id) }
    var tierId by remember { mutableStateOf("MK1") }
    var action by remember { mutableStateOf("IDLE") }
    val character = pack.character(selectedId)
    val form = character.form(tierId)
    val paths = remember(form) { listOf(form.image) + form.flight }
    val loaded by produceState<Pair<HangarForm,Map<String, androidx.compose.ui.graphics.ImageBitmap>>?>(null, form) {
        value = withContext(Dispatchers.IO) { form to paths.associateWith { loader.decode(pack, form, it).asImageBitmap() } }
    }
    val frames = loaded?.takeIf { it.first == form }?.second
    var elapsed by remember(form, action) { mutableLongStateOf(0) }
    LaunchedEffect(form, action) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { elapsed = (it - start) / 1_000_000 }
    }
    val path = form.framePath(action, elapsed)
    val pose = HangarMotion.pose(character.motion, action, elapsed)
    Text("${character.name} · ${form.name}", style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton(onClick = {
            val index = pack.characters.indexOf(character)
            selectedId = pack.characters[(index + pack.characters.size - 1) % pack.characters.size].id
            tierId = "MK1"; action = "IDLE"
        }) { Text("Попередній робот") }
        OutlinedButton(onClick = {
            val index = pack.characters.indexOf(character)
            selectedId = pack.characters[(index + 1) % pack.characters.size].id
            tierId = "MK1"; action = "IDLE"
        }) { Text("Наступний робот") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        HangarArtPackage.tierIds.forEach { tier ->
            FilterChip(selected = tierId == tier, onClick = { tierId = tier }, label = { Text(tier) })
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(240.dp).semantics {
            contentDescription = "HANGAR/$selectedId/$tierId"
            stateDescription = if (frames == null) "loading" else "$action:${elapsed / 75}:$path"
        }) {
            drawRect(Color(0xFF121E33))
            frames?.get(path)?.let { frame ->
                // One proportional transform and comfortable margins preserve the full silhouette.
                val ratio = minOf(size.width * .78f / frame.width, size.height * .78f / frame.height)
                val width = (frame.width * ratio).roundToInt()
                val height = (frame.height * ratio).roundToInt()
                translate(pose.x * size.width, pose.y * size.height) {
                    rotate(pose.rotation) {
                        scale(pose.scaleX, pose.scaleY) {
                            drawImage(frame, dstOffset = IntOffset(((size.width - width) / 2).roundToInt(),
                                ((size.height - height) / 2).roundToInt()), dstSize = IntSize(width, height), alpha = pose.alpha)
                        }
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("IDLE" to "Спокій", "MOVE" to if (selectedId == "sova") "Політ" else "Рух",
            "ATTACK" to "Маневр").forEach { (id, title) ->
            FilterChip(selected = action == id, onClick = { action = id }, label = { Text(title) })
        }
    }
    Text(character.role, style = MaterialTheme.typography.bodyMedium)
    Text(form.description, style = MaterialTheme.typography.bodySmall)
    Text(character.trait, style = MaterialTheme.typography.bodySmall)
    Text("Перегляд моделей · ${pack.characters.indexOf(character) + 1}/12 · $selectedId/$tierId",
        style = MaterialTheme.typography.bodySmall)
}
