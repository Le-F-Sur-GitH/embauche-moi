package io.github.lefsurgith.target.core.designsystem.component

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lefsurgith.target.core.model.company.CompanyLogos
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decoded logos, so lists and the swipe deck do not read the same file twice. */
private object LogoCache {
    private val cache = LruCache<String, ImageBitmap>(64)
    private val missing = HashSet<String>()

    fun peek(siren: String): ImageBitmap? = cache.get(siren)

    fun isMissing(siren: String) = synchronized(missing) { siren in missing }

    fun load(dir: File, siren: String): ImageBitmap? {
        cache.get(siren)?.let { return it }
        if (isMissing(siren)) return null
        val bitmap = File(dir, CompanyLogos.fileName(siren)).takeIf { it.exists() }
            ?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
        if (bitmap == null) synchronized(missing) { missing += siren } else cache.put(siren, bitmap)
        return bitmap
    }
}

/**
 * A company's logo, taken from its official site, or its initials on a colored tile. The logo
 * sits on white so transparent and dark logos stay readable in dark mode too.
 */
@Composable
fun CompanyLogo(siren: String, name: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val context = LocalContext.current
    val logo by produceState(LogoCache.peek(siren), siren) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { LogoCache.load(File(context.filesDir, CompanyLogos.DIR), siren) }
        }
    }
    val shape = RoundedCornerShape(size * 0.28f)
    val image = logo
    if (image != null) {
        Box(
            modifier
                .size(size)
                .clip(shape)
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = image,
                contentDescription = "Logo de $name",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(size * 0.1f),
            )
        }
    } else {
        Monogram(name, size, modifier.size(size).clip(shape))
    }
}

@Composable
private fun Monogram(name: String, size: Dp, modifier: Modifier = Modifier) {
    val (background, foreground) = monogramColors(name)
    Box(modifier.background(background), contentAlignment = Alignment.Center) {
        Text(
            initials(name),
            color = foreground,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.36f).sp,
            letterSpacing = 0.5.sp,
        )
    }
}

private val SMALL_WORDS = setOf("de", "du", "des", "la", "le", "les", "et", "d", "l", "en", "sur", "aux", "au")
private val LEGAL_FORMS = setOf("sa", "sas", "sasu", "sarl", "eurl", "sci", "snc", "scop", "gie", "selarl")

/** Two letters that look like the company: words of the name, without articles or legal form. */
internal fun initials(name: String): String {
    val words = name.split(' ', '-', '\'', '’', '.', '&')
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.lowercase() !in SMALL_WORDS && it.lowercase() !in LEGAL_FORMS }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2)
        else -> "${words[0].first()}${words[1].first()}"
    }.uppercase()
}

private val PALETTE = listOf(
    Color(0xFF4F46E5) to Color.White,
    Color(0xFF0F766E) to Color.White,
    Color(0xFFE0571F) to Color.White,
    Color(0xFF7C3AED) to Color.White,
    Color(0xFF0369A1) to Color.White,
    Color(0xFFBE185D) to Color.White,
    Color(0xFF4D7C0F) to Color.White,
    Color(0xFFB45309) to Color.White,
)

private fun monogramColors(name: String) = PALETTE[Math.floorMod(name.hashCode(), PALETTE.size)]

/** Logo, name and an optional line under it: the header of every company card. */
@Composable
fun CompanyHeader(
    siren: String,
    name: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    logoSize: Dp = 44.dp,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    trailing: @Composable () -> Unit = {},
) {
    androidx.compose.foundation.layout.Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        CompanyLogo(siren, name, size = logoSize)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(
                name,
                style = titleStyle,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}
