package com.pixubi.game

import org.json.JSONObject
import kotlin.math.min

/** The first supported art import. Package data is independent of player/save identifiers. */
internal data class CharacterSpritePackage(
    val packageId: String,
    val version: String,
    val seriesId: String,
    val form: SpriteForm,
    val preview: SpritePreview,
    val files: Map<String, SpriteFile>,
    val seriesName: String,
    val formName: String,
    val bio: String,
    val actionNames: Map<String, String>
) {
    companion object {
        val actions = listOf("IDLE", "WALK", "RUN", "NINJA_DASH", "JUMP", "CROUCH")

        fun parse(manifest: String, locale: String): CharacterSpritePackage {
            val root = JSONObject(manifest)
            require(root.getInt("schemaVersion") == 1) { "Непідтримувана версія маніфесту" }
            require(root.getString("packageId") == "pixubi.kage" && root.getString("seriesId") == "KAGE")
            require(root.getString("packageVersion") == "0.2.0")
            val forms = root.getJSONArray("forms")
            require(forms.length() == 1)
            val f = forms.getJSONObject(0)
            require(f.getString("tierId") == "MK1")
            val canvas = f.getJSONArray("canvas")
            val anchor = f.getJSONArray("anchor")
            require(canvas.length() == 2 && anchor.length() == 2)
            val width = canvas.getInt(0)
            val height = canvas.getInt(1)
            val anchorX = anchor.getInt(0)
            val anchorY = anchor.getInt(1)
            require(width in 1..1024 && height in 1..1024)
            require(anchorX in 1 until width && anchorY in 1 until height)
            val clipsJson = f.getJSONArray("clips")
            require(clipsJson.length() == actions.size)
            val clips = (0 until clipsJson.length()).map { i ->
                val c = clipsJson.getJSONObject(i)
                val action = c.getString("actionId")
                val view = c.getString("viewId")
                require(action in actions && view == if (action == "IDLE") "FRONT" else "RIGHT")
                val fps = c.getInt("fps")
                require(fps in 1..60)
                val frames = c.getJSONArray("frames")
                require(frames.length() == 8)
                val paths = (0 until frames.length()).map { n ->
                    frames.getString(n).also {
                        require(it == "frames/KAGE/MK1/$view/$action/${n.toString().padStart(3, '0')}.png")
                    }
                }
                SpriteClip(action, view, fps, c.getBoolean("loop"), paths)
            }
            require(clips.map { it.actionId }.toSet() == actions.toSet())
            val inventory = root.getJSONArray("files")
            require(inventory.length() == 50)
            val entries = (0 until inventory.length()).map { i ->
                val entry = inventory.getJSONObject(i)
                val size = entry.getInt("size")
                val hash = entry.getString("sha256")
                require(size in 1..1_048_576 && hash.matches(Regex("[0-9a-f]{64}")))
                entry.getString("path") to SpriteFile(size, hash)
            }
            val files = entries.toMap()
            require(files.size == entries.size && entries.sumOf { it.second.size } <= 8_388_608)
            require(files.keys == clips.flatMap { it.frames }.toSet() + setOf("locales/uk.json", "preview-240.png"))
            val previewJson = root.getJSONObject("preview")
            val previewCanvas = previewJson.getJSONArray("canvas")
            val zone = previewJson.getJSONArray("actorZone")
            val targetAnchor = previewJson.getJSONArray("anchor")
            require(previewCanvas.length() == 2 && previewCanvas.getInt(0) == 240 && previewCanvas.getInt(1) == 240)
            require(zone.length() == 4 && targetAnchor.length() == 2)
            val preview = SpritePreview(zone.getInt(0), zone.getInt(1), zone.getInt(2), zone.getInt(3),
                targetAnchor.getInt(0), targetAnchor.getInt(1))
            require(preview.left >= 0 && preview.top >= 0 && preview.width > 0 && preview.height > 0)
            require(preview.left + preview.width <= 240 && preview.top + preview.height <= 240)
            require(preview.anchorX in (preview.left + 1) until (preview.left + preview.width))
            require(preview.anchorY in (preview.top + 1) until (preview.top + preview.height))
            val labels = JSONObject(locale)
            val names = labels.getJSONObject("actions")
            return CharacterSpritePackage(root.getString("packageId"), root.getString("packageVersion"),
                root.getString("seriesId"), SpriteForm(width, height, anchorX, anchorY, clips), preview, files,
                labels.getString("seriesName"), labels.getString("formName"), labels.getString("bio"),
                actions.associateWith { names.getString(it) })
        }
    }
}

internal data class SpriteFile(val size: Int, val sha256: String)
internal data class SpriteForm(val width: Int, val height: Int, val anchorX: Int, val anchorY: Int, val clips: List<SpriteClip>)
internal data class SpritePreview(val left: Int, val top: Int, val width: Int, val height: Int, val anchorX: Int, val anchorY: Int)
internal data class SpriteClip(val actionId: String, val viewId: String, val fps: Int, val loop: Boolean, val frames: List<String>) {
    val durationMillis get() = (frames.size * 1000L + fps - 1) / fps
    fun frameAt(elapsedMillis: Long, repeatInPreview: Boolean = false): Int {
        val tick = elapsedMillis.coerceIn(0, Long.MAX_VALUE / fps) * fps / 1000
        return if (loop || repeatInPreview) (tick % frames.size).toInt() else min(tick, frames.lastIndex.toLong()).toInt()
    }
}

/** One uniform transform for every frame: no per-frame cropping, stretching or foot jitter. */
internal data class SpritePlacement(val left: Float, val top: Float, val width: Float, val height: Float) {
    companion object {
        fun fit(form: SpriteForm, preview: SpritePreview): SpritePlacement {
            val scale = minOf(
                (preview.anchorX - preview.left).toFloat() / form.anchorX,
                (preview.left + preview.width - preview.anchorX).toFloat() / (form.width - form.anchorX),
                (preview.anchorY - preview.top).toFloat() / form.anchorY,
                (preview.top + preview.height - preview.anchorY).toFloat() / (form.height - form.anchorY)
            )
            return SpritePlacement(preview.anchorX - form.anchorX * scale, preview.anchorY - form.anchorY * scale,
                form.width * scale, form.height * scale)
        }
    }
}
