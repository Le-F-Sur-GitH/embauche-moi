package io.github.lefsurgith.target.core.model.company

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LearnedTasteTest {

    @Test
    fun `often refused activities sink, welcoming ones rise, unknown ones stay`() {
        val taste = LearnedTaste(
            dismissedNafs = listOf("86.10Z", "86.10Z", "86.22A", null),
            welcomingNafs = listOf("62.02A", "62.01Z"),
        )
        assertThat(taste.factor("86.90A")).isLessThan(1.0)
        assertThat(taste.factor("62.09Z")).isGreaterThan(1.0)
        assertThat(taste.factor("25.62B")).isEqualTo(1.0)
        assertThat(taste.factor(null)).isEqualTo(1.0)
    }

    @Test
    fun `never drops an activity to nothing`() {
        val taste = LearnedTaste(List(50) { "47.11B" }, emptyList())
        assertThat(taste.factor("47.11B")).isAtLeast(0.4)
    }
}
