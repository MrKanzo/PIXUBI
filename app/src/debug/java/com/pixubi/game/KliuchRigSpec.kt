package com.pixubi.game

import org.json.JSONObject

/** Deliberately limited to one bundled pilot. Does not modify the game catalog or saves. */
internal data class KliuchRigSpec(
    val width: Int, val height: Int, val anchorX: Int, val anchorY: Int,
    val views: Map<String, KliuchRigView>
) {
    companion object {
        const val ASSET_ROOT = "rig_pilots/kliuch-mk1"
        val VIEW_IDS = listOf("FRONT", "LEFT", "RIGHT")

        fun parse(text: String): KliuchRigSpec {
            val root = JSONObject(text)
            require(root.getInt("schemaVersion") == 1)
            val forms = root.getJSONArray("forms")
            require(forms.length() == 1)
            val form = forms.getJSONObject(0)
            require(form.getString("characterId") == "KLIUCH" && form.getString("webId") == "kliuch")
            require(form.getString("stageId") == "MK1" && form.getString("anchorKind") == "grounded")
            val canvas = form.getJSONObject("canvas")
            val width = canvas.getInt("width")
            val height = canvas.getInt("height")
            require(width in 1..2048 && height in 1..2048)
            val anchor = form.getJSONArray("anchor")
            require(anchor.length() == 2)
            val ax = anchor.getInt(0)
            val ay = anchor.getInt(1)
            require(ax in 1 until width && ay in 1 until height)
            val views = form.getJSONArray("views")
            require(views.length() == 3)
            val entries = (0 until views.length()).map { i ->
                val view = views.getJSONObject(i)
                val id = view.getString("viewId")
                require(id in VIEW_IDS)
                val parts = view.getJSONArray("parts")
                require(parts.length() in 1..64)
                val layers = (0 until parts.length()).map { j ->
                    val part = parts.getJSONObject(j)
                    val partId = part.getString("partId")
                    require(partId.matches(Regex("[A-Za-z][A-Za-z0-9_]*")))
                    val file = part.getString("file")
                    require(file == "MK1/$id/parts/$partId.png")
                    val x = part.getInt("x")
                    val y = part.getInt("y")
                    val w = part.getInt("width")
                    val h = part.getInt("height")
                    require(w in 1..width && h in 1..height && x in 0..(width-w) && y in 0..(height-h))
                    val pivot = part.getJSONArray("pivot")
                    require(pivot.length() == 2)
                    val px = pivot.getInt(0)
                    val py = pivot.getInt(1)
                    require(px in 0..width && py in 0..height)
                    val hash = part.getString("sha256")
                    require(hash.matches(Regex("[0-9a-f]{64}")))
                    KliuchRigPart(partId, if (part.isNull("parentId")) null else part.getString("parentId"),
                        x, y, w, h, px, py, part.getInt("z"), file, hash)
                }
                val byId = layers.associateBy { it.id }
                require(byId.size == layers.size && layers.map { it.z }.toSet().size == layers.size)
                require(layers.count { it.parentId == null } == 1)
                layers.forEach { layer ->
                    val seen = mutableSetOf(layer.id)
                    var parent = layer.parentId
                    while (parent != null) {
                        require(seen.add(parent)) { "Cyclic parent: ${layer.id}" }
                        parent = requireNotNull(byId[parent]) { "Unknown parent: $parent" }.parentId
                    }
                }
                id to KliuchRigView(id, layers.sortedBy { it.z })
            }
            require(entries.map { it.first }.toSet() == VIEW_IDS.toSet())
            return KliuchRigSpec(width, height, ax, ay, entries.toMap())
        }
    }
}

internal data class KliuchRigView(val id: String, val parts: List<KliuchRigPart>)
internal data class KliuchRigPart(
    val id: String, val parentId: String?, val x: Int, val y: Int,
    val width: Int, val height: Int, val pivotX: Int, val pivotY: Int,
    val z: Int, val file: String, val sha256: String
)
