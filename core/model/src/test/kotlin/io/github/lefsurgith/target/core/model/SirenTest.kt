package io.github.lefsurgith.target.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class SirenTest {

    @Test
    fun `accepts valid SIRENs`() {
        // Public, well-known companies.
        listOf("552100554", "542051180", "732829320").forEach { raw ->
            assertThat(Siren.parse(raw)?.value).isEqualTo(raw)
        }
    }

    @Test
    fun `strips spaces and non-breaking spaces`() {
        assertThat(Siren.parse("552 100 554")?.value).isEqualTo("552100554")
        assertThat(Siren.parse("552 100 554")?.value).isEqualTo("552100554")
    }

    @Test
    fun `rejects wrong checksum`() {
        assertThat(Siren.parse("552100555")).isNull()
    }

    @Test
    fun `rejects wrong length and non digits`() {
        assertThat(Siren.parse("55210055")).isNull()
        assertThat(Siren.parse("5521005540")).isNull()
        assertThat(Siren.parse("55210055A")).isNull()
        assertThat(Siren.parse("")).isNull()
    }

    @Test
    fun `of throws on invalid input`() {
        assertThrows(IllegalArgumentException::class.java) { Siren.of("123456789") }
    }
}
