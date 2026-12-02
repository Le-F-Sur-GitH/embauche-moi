package io.github.lefsurgith.target.core.model.company

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class JobProfileTest {

    /** Network infrastructure apprentice, as the AI is asked to describe it. */
    private val network = JobProfile(
        coreDivisions = setOf("62", "63", "61"),
        coreMinBand = "11",
        hostDivisions = setOf("86", "92", "64", "84", "70"),
        hostMinBand = "22",
        excludedDivisions = setOf("47", "56", "96"),
    )

    @Test
    fun `a neighbourhood shop never hosts a network job, a big chain head office does`() {
        assertThat(network.feasible("47.11B", "03")).isFalse()
        assertThat(network.feasible("47.11B", "22")).isFalse()
        assertThat(network.feasible("47.11B", "42")).isTrue()
    }

    @Test
    fun `hospitals, casinos and IT firms fit when big enough`() {
        assertThat(network.feasible("86.10Z", "32")).isTrue()
        assertThat(network.feasible("92.00Z", "41")).isTrue()
        assertThat(network.feasible("62.02A", "11")).isTrue()
        assertThat(network.feasible("62.02A", "NN")).isTrue()
        assertThat(network.feasible("86.10Z", "12")).isFalse()
    }

    @Test
    fun `any other activity needs the in-house size and a known size`() {
        assertThat(network.feasible("25.62B", "12")).isFalse()
        assertThat(network.feasible("25.62B", "22")).isTrue()
        assertThat(network.feasible("25.62B", "NN")).isFalse()
    }

    @Test
    fun `the job's own trade ranks first, then its usual hosts`() {
        assertThat(network.affinity("62.01Z")).isGreaterThan(network.affinity("86.10Z"))
        assertThat(network.affinity("86.10Z")).isGreaterThan(network.affinity("25.62B"))
        assertThat(network.affinity("25.62B")).isGreaterThan(network.affinity("47.11B"))
    }
}
