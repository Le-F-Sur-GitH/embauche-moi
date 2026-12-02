package io.github.lefsurgith.target.core.model.company

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PriorityTest {

    @Test
    fun `bigger, hiring and closer companies come first`() {
        val big = Priority.of("41", distanceKm = 10.0, maxDistanceKm = 30.0, hiringSignals = 0)
        val small = Priority.of("21", distanceKm = 10.0, maxDistanceKm = 30.0, hiringSignals = 0)
        val smallHiring = Priority.of("21", distanceKm = 10.0, maxDistanceKm = 30.0, hiringSignals = 2)
        val far = Priority.of("41", distanceKm = 29.0, maxDistanceKm = 30.0, hiringSignals = 0)
        assertThat(big).isGreaterThan(small)
        assertThat(smallHiring).isGreaterThan(small)
        assertThat(big).isGreaterThan(far)
    }

    @Test
    fun `a company of the job's sector beats a bigger one of an unrelated sector`() {
        val itFirm = Priority.of("21", distanceKm = 10.0, maxDistanceKm = 30.0, hiringSignals = 0, affinity = 1.0)
        val bigBakery = Priority.of("51", distanceKm = 10.0, maxDistanceKm = 30.0, hiringSignals = 0, affinity = 0.0)
        assertThat(itFirm).isGreaterThan(bigBakery)
    }

    @Test
    fun `stays between 0 and 100 with unknown data`() {
        assertThat(Priority.of(null, null, null, 0)).isIn(0..100)
        assertThat(Priority.of("53", 0.0, 50.0, 5, affinity = 1.0)).isEqualTo(100)
        assertThat(Priority.of("NN", 80.0, 50.0, 0)).isEqualTo(0)
    }
}
