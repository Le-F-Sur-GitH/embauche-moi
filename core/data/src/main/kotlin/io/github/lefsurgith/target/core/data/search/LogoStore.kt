package io.github.lefsurgith.target.core.data.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.caverock.androidsvg.SVG
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.model.company.CompanyLogos
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Company logos, kept in the app's private files (excluded from backups like the rest). Every
 * image is decoded, checked and re-encoded as a small PNG: nothing from a site is stored as is.
 * Raster images, icons (ICO) and SVG are accepted.
 */
@Singleton
class LogoStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir: File get() = File(context.filesDir, CompanyLogos.DIR).apply { mkdirs() }

    fun file(siren: String): File? = File(dir, CompanyLogos.fileName(siren)).takeIf { it.exists() }

    /** @return true when the image was a usable logo and is now stored. */
    suspend fun save(siren: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val bitmap = runCatching { decode(bytes) }.getOrNull() ?: return@withContext false
        try {
            val w = bitmap.width
            val h = bitmap.height
            if (w < MIN_PX || h < MIN_PX || w > h * MAX_RATIO || h > w * MAX_RATIO) return@withContext false
            File(dir, CompanyLogos.fileName(siren)).outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            true
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? = when {
        looksLikeSvg(bytes) -> renderSvg(String(bytes, Charsets.UTF_8))
        else -> decodeRaster(bytes) ?: pngInsideIco(bytes)?.let { decodeRaster(it) }
    }

    /** PNG, JPEG, WebP, GIF, and ICO when the system supports it; downscaled to [MAX_PX]. */
    private fun decodeRaster(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PX) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
            },
        )
    }

    /** Modern favicons store their large sizes as PNG inside the ICO file: take the largest one. */
    internal fun pngInsideIco(bytes: ByteArray): ByteArray? {
        if (bytes.size < 6) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getShort(0).toInt() != 0 || buf.getShort(2).toInt() != 1) return null
        val count = buf.getShort(4).toInt() and 0xFFFF
        var best: ByteArray? = null
        var bestSize = 0
        for (i in 0 until count) {
            val entry = 6 + i * 16
            if (entry + 16 > bytes.size) break
            val width = (bytes[entry].toInt() and 0xFF).let { if (it == 0) 256 else it }
            val size = buf.getInt(entry + 8)
            val offset = buf.getInt(entry + 12)
            if (offset < 0 || size <= 8 || offset + size > bytes.size) continue
            val isPng = bytes[offset] == 0x89.toByte() && bytes[offset + 1] == 'P'.code.toByte()
            if (isPng && width > bestSize) {
                bestSize = width
                best = bytes.copyOfRange(offset, offset + size)
            }
        }
        return best
    }

    private fun looksLikeSvg(bytes: ByteArray): Boolean {
        val head = String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8).trimStart().lowercase()
        return head.startsWith("<svg") || (head.startsWith("<?xml") && "<svg" in head) ||
            (head.startsWith("<!--") && "<svg" in head)
    }

    /** SVG drawn on a white tile, scaled to fit [MAX_PX]. No script runs: AndroidSVG only draws shapes. */
    private fun renderSvg(text: String): Bitmap? {
        val svg = SVG.getFromString(text)
        val box = svg.documentViewBox
        val ratio = when {
            box != null && box.height() > 0 -> box.width() / box.height()
            svg.documentWidth > 0 && svg.documentHeight > 0 -> svg.documentWidth / svg.documentHeight
            else -> 1f
        }.coerceIn(1f / MAX_RATIO, MAX_RATIO.toFloat())
        val w = if (ratio >= 1f) MAX_PX else (MAX_PX * ratio).toInt()
        val h = if (ratio >= 1f) (MAX_PX / ratio).toInt() else MAX_PX
        svg.setDocumentWidth("100%")
        svg.setDocumentHeight("100%")
        val bitmap = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)
        svg.renderToCanvas(canvas)
        return bitmap
    }

    private companion object {
        /** Below this, a favicon is too blurry to be worth showing: the initials look better. */
        const val MIN_PX = 48
        const val MAX_PX = 256

        /** Logos written as a wide wordmark are common; thinner strips are banners, not logos. */
        const val MAX_RATIO = 6
    }
}
