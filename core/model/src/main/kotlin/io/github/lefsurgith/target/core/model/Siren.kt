package io.github.lefsurgith.target.core.model

import kotlin.jvm.JvmInline
import kotlinx.serialization.Serializable

/**
 * French company identifier (9 digits, Luhn checksum).
 *
 * SIREN is the primary key of every company in Target (spec 9.3). It is validated at construction,
 * so a [Siren] instance is always well formed. Use [parse] for untrusted input.
 */
@Serializable
@JvmInline
value class Siren private constructor(val value: String) {
    override fun toString(): String = value

    companion object {
        const val LENGTH = 9

        /** Returns a [Siren] when [raw] (spaces allowed) is a valid SIREN, `null` otherwise. */
        fun parse(raw: String): Siren? {
            val digits = raw.filterNot { it == ' ' || it == ' ' }
            return if (isValid(digits)) Siren(digits) else null
        }

        /** Strict variant of [parse] for trusted sources (API payloads already validated). */
        fun of(raw: String): Siren = requireNotNull(parse(raw)) { "Invalid SIREN: '$raw'" }

        /** 9 digits and a valid Luhn checksum. */
        fun isValid(digits: String): Boolean =
            digits.length == LENGTH && digits.all(Char::isDigit) && luhnChecksum(digits) % 10 == 0

        private fun luhnChecksum(digits: String): Int = digits.reversed().foldIndexed(0) { index, sum, char ->
            val digit = char.digitToInt()
            val weighted = if (index % 2 == 1) digit * 2 else digit
            sum + if (weighted > 9) weighted - 9 else weighted
        }
    }
}
