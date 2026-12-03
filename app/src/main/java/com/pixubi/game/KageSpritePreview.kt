package com.pixubi.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable internal fun KageSpritePreview() {
    val assets = LocalContext.current.assets
    val loader = remember(assets) { KageSpriteAssets(assets) }
    val result by produceState<Result<CharacterSpritePackage>?>(null, loader) {
        value = runCatching { withContext(Dispatchers.IO) { loader.loadPackage() } }
    }
    val loaded = result
    if (loaded == null) { Text("Завантаження KAGE/MK1…"); return }
    val pack = loaded.getOrElse { Text("Пакет Каґе недоступний: ${it.message}"); return }
    var action by remember { mutableStateOf("IDLE") }
    Text("${pack.seriesName} · ${pack.formName}", style = MaterialTheme.typography.titleLarge)
    Text("KAGE/MK1 · пакет ${pack.version} · 48 кадрів", style = MaterialTheme.typography.bodySmall)
    key(action) {
        SpriteClipPreview(loader, pack, pack.form.clips.first { it.actionId == action }) {
            CharacterSpritePackage.actions.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { id ->
                        FilterChip(action == id, { action = id },
                            label = { Text(pack.actionNames.getValue(id), style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
    Text(pack.bio, style = MaterialTheme.typography.bodySmall)
}

@Composable private fun SpriteClipPreview(loader: KageSpriteAssets, pack: CharacterSpritePackage, clip: SpriteClip, actions: @Composable () -> Unit) {
    val result by produceState<Result<List<android.graphics.Bitmap>>?>(null, loader, clip) {
        value = runCatching { withContext(Dispatchers.IO) { loader.loadClip(pack, clip) } }
    }
    val loaded = result
    if (loaded == null) { Text("Завантаження кадрів…"); return }
    val frames = loaded.getOrElse { Text("Рух недоступний: ${it.message}"); return }
    var replay by remember { mutableIntStateOf(0) }
    var repeat by remember { mutableStateOf(false) }
    key(replay) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val raster = remember { SpriteRasterizer(pack.form, pack.preview) }
        var frameIndex by remember { mutableIntStateOf(0) }
        var playing by remember { mutableStateOf(true) }
        var elapsedNanos by remember { mutableLongStateOf(0L) }
        LaunchedEffect(playing, repeat, lifecycle) {
            if (!playing) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var previous: Long? = null
                while (isActive) {
                    val now = withFrameNanos { it }
                    previous?.let { elapsedNanos += (now - it).coerceAtLeast(0) }
                    previous = now
                    val elapsedMillis = elapsedNanos / 1_000_000L
                    frameIndex = clip.frameAt(elapsedMillis, repeat)
                    if (!clip.loop && !repeat && elapsedMillis >= clip.durationMillis) {
                        playing = false
                        break
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Canvas(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f).background(Color(0xFF182940)).semantics {
                contentDescription = "KAGE/MK1 · ${clip.actionId} · 240×240"
                stateDescription = "Кадр ${frameIndex + 1}/8"
            }) {
                val frame = raster.render(frames[frameIndex])
                drawImage(frame.asImageBitmap(), dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None)
            }
        }
        Text("${clip.actionId} · кадр ${frameIndex + 1}/8 · ${clip.fps} fps · " + if (clip.loop || repeat) "цикл" else "одноразово",
            style = MaterialTheme.typography.bodySmall)
        actions()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                if (!playing && !clip.loop && !repeat && elapsedNanos / 1_000_000L >= clip.durationMillis) {
                    elapsedNanos = 0L
                    frameIndex = 0
                }
                playing = !playing
            }) { Text(if (playing) "Пауза" else "Відтворити") }
            OutlinedButton(onClick = { replay++ }) { Text("Спочатку") }
            Spacer(Modifier.weight(1f))
            Text("Повтор", style = MaterialTheme.typography.labelSmall)
            Switch(repeat, { repeat = it })
        }
    }
}
