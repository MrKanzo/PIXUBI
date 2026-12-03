package com.pixubi.game

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import java.security.MessageDigest

/** Read-only bundled import; never opens SharedPreferences, storage or a device bridge. */
internal class KageSpriteAssets(private val assets: AssetManager) {
    private val root = "character_packs/pixubi.kage/0.2.0"

    fun loadPackage(): CharacterSpritePackage {
        val manifest = assets.open("$root/manifest.json").bufferedReader().use { it.readText() }
        val locale = assets.open("$root/locales/uk.json").use { it.readBytes() }
        return CharacterSpritePackage.parse(manifest, locale.toString(Charsets.UTF_8)).also {
            verify("locales/uk.json", locale, it.files.getValue("locales/uk.json"))
        }
    }

    fun loadClip(pack: CharacterSpritePackage, clip: SpriteClip): List<Bitmap> = clip.frames.map { path ->
        val bytes = assets.open("$root/$path").use { it.readBytes() }
        verify(path, bytes, pack.files.getValue(path))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth == pack.form.width && bounds.outHeight == pack.form.height) { "Розмір кадру: $path" }
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inSampleSize = 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)).also {
            require(it.hasAlpha()) { "Кадр без прозорості: $path" }
        }
    }

    private fun verify(path: String, bytes: ByteArray, expected: SpriteFile) {
        require(bytes.size == expected.size) { "Неповний файл: $path" }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        require(hash == expected.sha256) { "Контрольна сума: $path" }
    }
}

/** Exact Android preview raster, shared by the DEV screen and device acceptance tests. */
internal class SpriteRasterizer(form: SpriteForm, private val preview: SpritePreview) {
    val bitmap: Bitmap = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val placement = SpritePlacement.fit(form, preview)
    private val destination = RectF(placement.left, placement.top, placement.left + placement.width, placement.top + placement.height)

    fun render(frame: Bitmap): Bitmap {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.save()
        canvas.clipRect(preview.left, preview.top, preview.left + preview.width, preview.top + preview.height)
        canvas.drawBitmap(frame, null, destination, paint)
        canvas.restore()
        return bitmap
    }
}
