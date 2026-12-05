package com.pixubi.game

import org.json.JSONObject

/** Deliberately limited to one bundled pilot. Does not modify the game catalog or saves. */
internal data class KartoRigSpec(
    val width: Int, val height: Int, val anchorX: Int, val anchorY: Int,
    val views: Map<String, KartoRigView>
) {
    companion object {
        const val ASSET_ROOT = "rig_pilots/karto-mk2"
        val VIEW_IDS = listOf("FRONT", "LEFT", "RIGHT")

        fun parse(text: String): KartoRigSpec {
            val root = JSONObject(text)
            require(root.getInt("schemaVersion") == 1)
            val forms = root.getJSONArray("forms")
            require(forms.length() == 1)
            val form = forms.getJSONObject(0)
            require(form.getString("characterId") == "KARTO" && form.getString("webId") == "karto")
            require(form.getString("stageId") == "MK2" && form.getString("anchorKind") == "grounded")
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
                    require(file == "KARTO/MK2/$id/parts/$partId.png")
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
                    KartoRigPart(partId, if (part.isNull("parentId")) null else part.getString("parentId"),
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
                val poseJson = view.getJSONObject("checkPose")
                val pose = poseJson.keys().asSequence().associateWith { key ->
                    require(key in byId)
                    poseJson.getDouble(key).also { require(it.isFinite() && kotlin.math.abs(it) <= 6.0) }
                }
                require(byId.getValue("tablet").parentId == "hand_L")
                require(byId.getValue("hand_L").parentId == "forearm_L")
                id to KartoRigView(id, layers.sortedBy { it.z }, pose)
            }
            require(entries.map { it.first }.toSet() == VIEW_IDS.toSet())
            return KartoRigSpec(width, height, ax, ay, entries.toMap())
        }
    }
}

internal data class KartoRigView(val id: String, val parts: List<KartoRigPart>, val checkPose: Map<String, Double>) {
    fun transforms(phase: Double): Map<String, RigAffine> {
        require(phase.isFinite())
        val byId = parts.associateBy { it.id }
        val result = mutableMapOf<String, RigAffine>()
        val amount = kotlin.math.sin(phase * 2 * Math.PI)
        fun resolve(id: String): RigAffine {
            result[id]?.let { return it }
            val part = byId.getValue(id)
            val parent = part.parentId?.let { resolve(it) } ?: RigAffine.IDENTITY
            return (parent * RigAffine.rotation((checkPose[id] ?: 0.0) * amount,
                part.pivotX.toDouble(), part.pivotY.toDouble())).also { result[id] = it }
        }
        parts.forEach { resolve(it.id) }
        return result
    }
}

/** Source-pixel transforms; composition follows the manifest hierarchy, independent of z-order. */
internal data class RigAffine(val a: Double, val b: Double, val c: Double, val d: Double, val tx: Double, val ty: Double) {
    operator fun times(r: RigAffine) = RigAffine(a*r.a+c*r.b, b*r.a+d*r.b,
        a*r.c+c*r.d, b*r.c+d*r.d, a*r.tx+c*r.ty+tx, b*r.tx+d*r.ty+ty)
    fun point(x: Double, y: Double) = Pair(a*x+c*y+tx, b*x+d*y+ty)
    companion object {
        val IDENTITY = RigAffine(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        fun rotation(degrees: Double, x: Double, y: Double): RigAffine {
            val angle = Math.toRadians(degrees)
            val c = kotlin.math.cos(angle); val s = kotlin.math.sin(angle)
            return RigAffine(c, s, -s, c, x-c*x+s*y, y-s*x-c*y)
        }
    }
}
internal data class KartoRigPart(
    val id: String, val parentId: String?, val x: Int, val y: Int,
    val width: Int, val height: Int, val pivotX: Int, val pivotY: Int,
    val z: Int, val file: String, val sha256: String
)
