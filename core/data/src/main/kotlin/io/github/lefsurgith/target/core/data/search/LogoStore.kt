package io.github.lefsurgith.target.core.data.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.model.company.CompanyLogos
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Company logos, kept in the app's private files (excluded from backups like the rest). Every
 * image is decoded, checked and re-encoded as a small PNG: nothing from a site is stored as is.
 */
@Singleton
class LogoStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir: File get() = File(context.filesDir, CompanyLogos.DIR).apply { mkdirs() }

    fun file(siren: String): File? = File(dir, CompanyLogos.fileName(siren)).takeIf { it.exists() }

    /** @return true when the image was a usable logo and is now stored. */
    suspend fun save(siren: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w < MIN_PX || h < MIN_PX || w > h * MAX_RATIO || h > w * MAX_RATIO) return@withContext false
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= MAX_PX) sample *= 2
        val bitmap =
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@withContext false
        try {
            File(dir, CompanyLogos.fileName(siren)).outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            true
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        /** Below this, a favicon is too blurry to be worth showing: the initials look better. */
        const val MIN_PX = 32
        const val MAX_PX = 256

        /** Wide banners and thin strips are not logos. */
        const val MAX_RATIO = 4
    }
}
