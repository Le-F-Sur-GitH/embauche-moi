package io.github.lefsurgith.target.core.data.referential

import java.text.Normalizer

/** Lowercase, no accents, punctuation as spaces: "Électricité, gaz" -> "electricite gaz". */
internal fun normalizeForSearch(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(DIACRITICS, "")
    .lowercase()
    .replace(NON_ALNUM, " ")
    .trim()
    .replace(SPACES, " ")

private val DIACRITICS = Regex("\\p{Mn}+")
private val NON_ALNUM = Regex("[^a-z0-9.]+")
private val SPACES = Regex("\\s+")
