package com.pixubi.game

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Use only actual supplied views/actions. Keep equipment, emotions and other forms intact. */
internal object KageLivePolicy {
    fun supports(view: RobotView, action: RobotAction, face: RobotFace, loadout: RobotLoadout, sockets: Boolean): Boolean =
        loadout.series == RobotSeries.KAGE && loadout.tier == RobotTier.MK1 &&
        loadout.equipment.items.isEmpty() && !loadout.arena && !sockets && face == RobotFace.NEUTRAL &&
        ((action == RobotAction.IDLE && view == RobotView.FRONT) ||
         (action in listOf(RobotAction.WALK, RobotAction.RUN, RobotAction.JUMP, RobotAction.NINJA_DASH) && view == RobotView.RIGHT))
}

@Composable
internal fun KageLivePreview(view: RobotView, action: RobotAction, face: RobotFace, loadout: RobotLoadout,
    phase: Float, sockets: Boolean, modifier: Modifier) {
    val assets = LocalContext.current.assets
    val loader = remember(assets) { KageSpriteAssets(assets) }
    val pack by produceState<CharacterSpritePackage?>(null, loader) {
        value = withContext(Dispatchers.IO) { runCatching { loader.loadPackage() }.getOrNull() }
    }
    val currentPack = pack
    val clip = currentPack?.form?.clips?.firstOrNull { it.actionId == action.name }
    val frames by produceState<List<android.graphics.Bitmap>?>(null, loader, clip) {
        value = null
        value = if (currentPack != null && clip != null) withContext(Dispatchers.IO) {
            runCatching { loader.loadClip(currentPack, clip) }.getOrNull()
        } else null
    }
    val currentFrames = frames
    if (currentPack == null || clip == null || currentFrames == null) {
        KageSeriesPreview(view, action, face, loadout, phase, sockets, modifier)
        return
    }
    val raster = remember(currentPack) { SpriteRasterizer(currentPack.form, currentPack.preview) }
    // The scene owns playback and pauses; do not start a second independent animation clock.
    val progress = if (phase.isFinite()) phase.coerceIn(0f, 1f) else 0f
    val index = (progress * currentFrames.size).toInt().coerceIn(0, currentFrames.lastIndex)
    Canvas(modifier.semantics {
        contentDescription = "KAGE/MK1 live · ${action.name}"
        stateDescription = "${index + 1}/8"
    }) {
        val side = minOf(size.width, size.height).toInt().coerceAtLeast(1)
        drawImage(raster.render(currentFrames[index]).asImageBitmap(),
            dstOffset = androidx.compose.ui.unit.IntOffset((size.width.toInt()-side)/2, (size.height.toInt()-side)/2),
            dstSize = IntSize(side, side), filterQuality = FilterQuality.None)
    }
}
