package io.github.lefsurgith.target.core.data.referential

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.NafRef
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Runs against the real bundled reference files. */
class ReferentialRepositoryTest {

    private val repo = ReferentialRepository(
        readAsset = { File("src/main/assets/$it").readText() },
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun `bundled NAF has the official counts`() = runTest {
        assertThat(repo.searchNaf("")).hasSize(21)
        assertThat(repo.nafSubclasses()).hasSize(732)
        assertThat(repo.nafSubclasses()["62.01Z"]).isEqualTo("Programmation informatique")
    }

    @Test
    fun `NAF search ignores accents and ranks codes first`() = runTest {
        assertThat(repo.searchNaf("62.01").first().code).isEqualTo("62.01Z")
        val labels = repo.searchNaf("electricite").map { it.label }
        assertThat(labels.any { it.contains("lectricité") }).isTrue()
        assertThat(repo.searchNaf("programmation informatique").map { it.code }).contains("62.01Z")
    }

    @Test
    fun `NAF hard filter covers sections and divisions`() = runTest {
        val section = NafRef("J", "Information et communication", NafLevel.SECTION)
        val division = NafRef("62", "Programmation, conseil et autres activités informatiques", NafLevel.DIVISION)
        val subclass = NafRef("62.02A", "Conseil en systèmes et logiciels informatiques", NafLevel.SUBCLASS)

        assertThat(repo.nafMatches(listOf(section), "62.01Z")).isTrue()
        assertThat(repo.nafMatches(listOf(division), "62.09Z")).isTrue()
        assertThat(repo.nafMatches(listOf(subclass), "62.01Z")).isFalse()
        assertThat(repo.nafMatches(listOf(division), "47.11A")).isFalse()
        // Unknown or malformed codes never pass (spec 3.2, hard filters).
        assertThat(repo.nafMatches(listOf(section), "99.99Z")).isFalse()
        assertThat(repo.nafMatches(listOf(section), "62")).isFalse()
    }

    @Test
    fun `ROME search finds sheets through their job titles`() = runTest {
        val hits = repo.searchRome("programmeur")
        assertThat(hits.map { it.ref.code }).contains("M1805")
        val dev = repo.searchRome("developpeur informatique").first()
        assertThat(dev.ref.code).isEqualTo("M1805")
        assertThat(repo.searchRome("M1805").first().ref.code).isEqualTo("M1805")
        assertThat(repo.searchRome("a")).isEmpty()
    }

    @Test
    fun `geo lists regions and departments`() = runTest {
        assertThat(repo.regions()).hasSize(18)
        assertThat(repo.departements()).hasSize(101)
        assertThat(repo.departements().first { it.code == "13" }.name).isEqualTo("Bouches-du-Rhône")
    }
}
