package com.pixubi.game

import org.json.JSONObject

/** Web identity is never inferred from a name, enum ordinal, role or array position. */
internal data class HangarArtPackage(
    val sourceCommit: String,
    val characters: List<HangarCharacter>,
    val files: Map<String, SpriteFile>
) {
    fun character(id: String) = characters.single { it.id == id }

    companion object {
        val characterIds = setOf("sai", "vira", "shum", "sova", "plyushch", "mavka", "karto", "lira", "kliuch", "bast", "arka", "bit")
        val tierIds = listOf("MK1", "MK2", "MK3", "MK4")
        val motions = setOf("agile", "hover", "organic", "phase", "utility", "heavy")

        fun parse(text: String): HangarArtPackage {
            require(text.length <= 262_144)
            val root = JSONObject(text)
            require(root.getInt("schemaVersion") == 1 && root.getString("packageId") == "pixubi.web-hangar")
            require(root.getString("packageVersion") == "1.0.0")
            val bindings=root.getJSONObject("androidBindings")
            require(bindings.length()==characterIds.size)
            HangarCatalog.bindings.forEach { (webId,series)->
                require(bindings.getString(webId)==series.name) { "Неузгоджена заміна Android ID" }
            }
            require(root.getString("sourceArchiveSha256").matches(Regex("[0-9a-f]{64}")))
            val commit = root.getString("sourceCommit")
            require(commit.matches(Regex("[0-9a-f]{40}")))
            val inventory = root.getJSONArray("files")
            require(inventory.length() == 72)
            val entries = (0 until inventory.length()).map { n ->
                val e = inventory.getJSONObject(n)
                val path = e.getString("path")
                require(path.matches(Regex("images/[a-z]+/MK[1-4]/(?:portrait\\.webp|flight-[0-9]{3}\\.png)")))
                val size = e.getInt("size")
                val hash = e.getString("sha256")
                require(size in 1..1_048_576 && hash.matches(Regex("[0-9a-f]{64}")))
                path to SpriteFile(size, hash)
            }
            val files = entries.toMap()
            require(files.size == entries.size && entries.sumOf { it.second.size } <= 33_554_432)
            val array = root.getJSONArray("characters")
            require(array.length() == characterIds.size)
            val referenced = mutableSetOf<String>()
            val characters = (0 until array.length()).map { n ->
                val c = array.getJSONObject(n)
                val id = c.getString("id")
                require(id in characterIds) { "Невідомий або захищений ID: $id" }
                val motion = c.getString("motion")
                require(motion in motions)
                val formsJson = c.getJSONArray("forms")
                require(formsJson.length() == 4)
                val forms = (0 until formsJson.length()).map { k ->
                    val f = formsJson.getJSONObject(k)
                    val tier = f.getString("tierId")
                    require(tier in tierIds && f.getInt("webStageIndex") == tierIds.indexOf(tier))
                    val width = f.getInt("width")
                    val height = f.getInt("height")
                    require(width in 1..1024 && height in 1..1024)
                    val image = f.getString("image")
                    require(image == "images/$id/$tier/portrait.webp" && referenced.add(image))
                    val flight = if (id == "sova") {
                        val clip = f.getJSONObject("flight")
                        val frames = clip.getJSONArray("frames")
                        val times = clip.getJSONArray("frameMillis")
                        require(frames.length() == 6 && times.length() == 6)
                        (0 until 6).map { index ->
                            val path = frames.getString(index)
                            require(path == "images/$id/$tier/flight-${index.toString().padStart(3, '0')}.png")
                            require(times.getInt(index) == 75 && referenced.add(path))
                            path
                        }
                    } else {
                        require(!f.has("flight"))
                        emptyList()
                    }
                    HangarForm(tier, f.getString("name"), f.getString("description"), image, width, height, flight)
                }
                require(forms.map { it.tierId }.toSet() == tierIds.toSet())
                HangarCharacter(id, c.getString("name"), c.getString("role"), c.getString("trait"), motion, forms)
            }
            require(characters.map { it.id }.toSet() == characterIds)
            require(referenced == files.keys)
            return HangarArtPackage(commit, characters, files)
        }
    }
}

internal data class HangarCharacter(val id: String, val name: String, val role: String, val trait: String,
    val motion: String, val forms: List<HangarForm>) {
    fun form(tierId: String) = forms.single { it.tierId == tierId }
}

internal data class HangarForm(val tierId: String, val name: String, val description: String, val image: String,
    val width: Int, val height: Int, val flight: List<String>) {
    fun framePath(action: String, elapsedMillis: Long): String =
        if (flight.isNotEmpty() && action != "IDLE") flight[((elapsedMillis.coerceAtLeast(0) / 75) % flight.size).toInt()]
        else image
}
