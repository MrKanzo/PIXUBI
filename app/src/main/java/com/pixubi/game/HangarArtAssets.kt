package com.pixubi.game

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.security.MessageDigest

/** Asset reads only. No player store, Genesis state or ESP32 bridge is reachable here. */
internal class HangarArtAssets(private val assets: AssetManager) {
    private val root = "character_packs/pixubi.web-hangar/1.0.0"
    fun loadPackage(): HangarArtPackage = assets.open("$root/manifest.json").bufferedReader().use {
        HangarArtPackage.parse(it.readText())
    }

    fun decode(pack: HangarArtPackage, form: HangarForm, path: String): Bitmap {
        require(path == form.image || path in form.flight)
        val expected = pack.files.getValue(path)
        val bytes = assets.open("$root/$path").use { it.readBytes() }
        require(bytes.size == expected.size) { "Неповний файл: $path" }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        require(hash == expected.sha256) { "Контрольна сума: $path" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth == form.width && bounds.outHeight == form.height)
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)).also {
            require(it.hasAlpha()) { "Очікується прозорий фон: $path" }
        }
    }
}
