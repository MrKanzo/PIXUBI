package com.pixubi.game

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import kotlin.math.roundToInt

internal enum class KapturClipId(val label: String, val loop: Boolean) {
    IDLE("Спокій", true), WALK("Ходьба", true), RUN("Біг", true),
    JUMP("Стрибок", false), NINJA_DASH("Ривок", false), CROUCH("Присідання", false),
    ATTACK("Атака", false), WAVE("Привітання", false);

    fun frame(phase: Float): Int {
        val t = if (phase.isFinite()) phase else 0f
        return if (loop) ((t % 1f + 1f) % 1f * 8).toInt().coerceIn(0, 7)
        else (t.coerceIn(0f, 1f) * 7f).roundToInt()
    }
    companion object {
        fun forAction(action: RobotAction) = entries.firstOrNull { it != CROUCH && it.name == action.name } ?: IDLE
    }
}
internal data class KapturSocket(val x: Float, val y: Float, val rotation: Float)
internal data class KapturClip(val atlas: ImageBitmap, val sockets: List<Map<String, KapturSocket>>)

internal object KapturAssets {
    // A clip decodes once; at most ~11 MiB of atlases retained, never any player data.
    private val cache = LruCache<String, KapturClip>(6)
    @Synchronized fun clip(assets: AssetManager, view: RobotView, action: KapturClipId): KapturClip {
        val key = "${view.name}-${action.name}"
        cache.get(key)?.let { return it }
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val art = requireNotNull(assets.open("kaptur/$key.webp").use { BitmapFactory.decodeStream(it, null, opts) })
        require(art.width == 1920 && art.height == 240 && art.hasAlpha())
        val meta = JSONArray(assets.open("kaptur/$key.json").bufferedReader().use { it.readText() })
        require(meta.length() == 8)
        val sockets = List(meta.length()) { i ->
            val frame = meta.getJSONObject(i)
            frame.keys().asSequence().associateWith { keyName ->
                val p = frame.getJSONArray(keyName)
                KapturSocket(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getDouble(2).toFloat())
            }
        }
        return KapturClip(art.asImageBitmap(), sockets).also { cache.put(key, it) }
    }
}

@Composable
internal fun KapturPreview(view: RobotView, clip: KapturClipId, face: RobotFace, loadout: RobotLoadout,
                           phase: Float, showSockets: Boolean, modifier: Modifier = Modifier) {
    val assets = LocalContext.current.assets
    val data = remember(assets, view, clip) { KapturAssets.clip(assets, view, clip) }
    val index = clip.frame(phase)
    Canvas(modifier.semantics { contentDescription = "Каґе «Каптур» · KAGE/MK1 · ${view.name} · ${clip.label}" }) {
        val side = view != RobotView.FRONT
        val left = view == RobotView.LEFT
        val sz = minOf(size.width, size.height) * if (loadout.arena) .87f else 1f
        val s = sz / 240f
        val x = (size.width - sz) * .5f
        val y = if (loadout.arena) size.height * .89f - 213f * s else (size.height - sz) * .5f
        val n = sz.roundToInt().coerceAtLeast(1)
        translate(x, y) {
            drawImage(data.atlas, srcOffset = IntOffset(240 * index, 0), srcSize = IntSize(240, 240),
                dstSize = IntSize(n, n), filterQuality = FilterQuality.Medium)
            scale(s, s, Offset.Zero) {
                val sockets = data.sockets[index]
                fun slot(name: String, content: DrawScope.() -> Unit) {
                    val p = sockets[name] ?: return
                    translate(p.x, p.y) {
                        rotate(p.rotation, Offset.Zero, content)
                    }
                }
                val gear = loadout.equipment
                val accent = loadout.accent
                val flip = if (left) -1f else 1f
                slot("HEAD") {
                    // Keep the reference hood and eye geometry; emotion only varies the halo.
                    val glow = when (face) {
                        RobotFace.HAPPY -> Color(0xff6af5ff)
                        RobotFace.ANGRY -> Color(0xffff7777)
                        RobotFace.SAD -> Color(0xff8da5ff)
                        RobotFace.SURPRISE -> Color.White
                        RobotFace.SLEEP -> Color(0xff57708d)
                        else -> null
                    }
                    if (glow != null) drawOval(glow.copy(alpha=.16f), Offset(-8f,-6f),
                        androidx.compose.ui.geometry.Size(16f,7f))
                    scale(.51f * flip,.51f,Offset.Zero) { drawVariantHelmet(gear.equipped(RobotSlot.HEAD),side,accent,0) }
                }
                slot("CHEST") { scale(.57f * flip,.57f,Offset.Zero) { drawVariantArmor(gear.equipped(RobotSlot.CHEST),side,accent,0) } }
                slot("BACK") { scale(.43f * flip,.43f,Offset.Zero) { drawVariantPack(gear.equipped(RobotSlot.BACK),side,accent,0) } }
                for ((name, key) in listOf("LEFT_HAND" to RobotSlot.LEFT_HAND, "RIGHT_HAND" to RobotSlot.RIGHT_HAND)) {
                    slot(name) { scale(.53f*flip,.53f,Offset.Zero) { drawWorldWeapon(gear.equipped(key),accent) } }
                }
                for (foot in listOf("FOOT_L", "FOOT_R")) slot(foot) {
                    scale(.56f * flip,.56f,Offset.Zero) { drawVariantBoot(gear.equipped(RobotSlot.FEET),side,accent,0) }
                }
                if (showSockets) for (p in sockets.values)
                    drawCircle(Color(0xffffb45b),3f,Offset(p.x,p.y),style=Stroke(1f))
            }
        }
    }
}

@Composable
internal fun KapturDevPreview() {
    var view by remember { mutableStateOf(RobotView.FRONT) }
    var clip by remember { mutableStateOf(KapturClipId.IDLE) }
    var playing by remember { mutableStateOf(false) }
    var gear by remember { mutableStateOf(false) }
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clip, view, playing) {
        if (!playing) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            val elapsed = withFrameNanos { it } - start
            val progress = elapsed / if (clip == KapturClipId.RUN || clip == KapturClipId.NINJA_DASH) 500_000_000f else 940_000_000f
            phase = if (clip.loop) progress % 1f else progress.coerceAtMost(1f)
            if (!clip.loop && progress >= 1f) { playing = false; break }
        }
    }
    Text("Каґе · Каптур · KAGE/MK1", style=MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (v in RobotView.entries) FilterChip(view == v, { view = v; phase = 0f }, label = { Text(v.title) })
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        KapturPreview(view, clip, RobotFace.NEUTRAL,
            RobotLoadout(series = RobotSeries.KAGE,
                equipment = if (gear) RobotEquipment().equip(RobotGear.SCANNER).equip(RobotGear.TOOL_R) else RobotEquipment()),
            phase, showSockets = gear,
            modifier = Modifier.size(240.dp).background(Color(0xff182940)))
    }
    KapturClipId.entries.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in row) FilterChip(clip == c, { clip = c; phase = 0f; playing = true },
                label = { Text(c.label, maxLines = 1) }, modifier = Modifier.weight(1f))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ if (!playing) phase = 0f; playing = !playing }) { Text(if (playing) "Пауза" else "Відтворити") }
        FilterChip(gear, { gear = !gear }, label = { Text("Спорядження") })
    }
}
