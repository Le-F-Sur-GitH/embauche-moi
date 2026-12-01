package io.github.lefsurgith.target.core.model.campaign

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.ExclusionType
import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Test

class CampaignTest {

    private val today = LocalDate.of(2026, 12, 1)

    private val complete = Campaign(
        name = "Alternance dev Android Aix",
        criteria = CampaignCriteria(
            contracts = setOf(ContractType.ALTERNANCE),
            alternanceRhythm = "3 semaines entreprise / 1 semaine école",
            startDate = "2027-09-01",
            durationMonths = 24,
            romeJobs = listOf(RomeRef("M1805", "Développeur / Développeuse informatique")),
            sectors = listOf(
                NafRef("62", "Programmation, conseil et autres activités informatiques", NafLevel.DIVISION),
            ),
            zones = listOf(
                Zone.Radius("Aix-en-Provence", "13001", "13100", 43.53, 5.44, 30),
                Zone.Department("84", "Vaucluse"),
            ),
            exclusions = listOf(CampaignExclusion(ExclusionType.COMPANY, "552100554")),
        ),
    )

    @Test
    fun `a complete campaign with a validated CV has no problem`() {
        assertThat(CampaignValidation.problems(complete, hasValidatedCv = true, today = today)).isEmpty()
    }

    @Test
    fun `missing criteria are refused rather than widened`() {
        val empty = Campaign(name = " ", criteria = CampaignCriteria(sizes = emptySet(), orgKinds = emptySet()))
        val problems = CampaignValidation.problems(empty, hasValidatedCv = false, today = today)
        assertThat(problems).hasSize(8)
        assertThat(problems.joinToString()).contains("secteur")
        assertThat(problems.joinToString()).contains("Validez un CV")
    }

    @Test
    fun `all sectors replaces the sector list`() {
        val c = complete.copy(criteria = complete.criteria.copy(sectors = emptyList(), allSectors = true))
        assertThat(CampaignValidation.problems(c, true, today)).isEmpty()
        val none = complete.copy(criteria = complete.criteria.copy(sectors = emptyList()))
        assertThat(CampaignValidation.problems(none, true, today).single()).contains("Tous les secteurs")
    }

    @Test
    fun `free job titles count as jobs`() {
        val c = complete.copy(
            criteria = complete.criteria.copy(romeJobs = emptyList(), freeJobTitles = listOf("Dev Kotlin")),
        )
        assertThat(CampaignValidation.problems(c, true, today)).isEmpty()
    }

    @Test
    fun `rejects past or malformed start dates and bad radius`() {
        val past = complete.copy(criteria = complete.criteria.copy(startDate = "2026-01-01"))
        val bad = complete.copy(criteria = complete.criteria.copy(startDate = "01/09/2027"))
        val radius = complete.copy(
            criteria = complete.criteria.copy(zones = listOf(Zone.Radius("Aix", "13001", "13100", 0.0, 0.0, 0))),
        )
        assertThat(CampaignValidation.problems(past, true, today)).containsExactly("La date de début est passée.")
        assertThat(CampaignValidation.problems(bad, true, today)).containsExactly("Date de début invalide.")
        assertThat(CampaignValidation.problems(radius, true, today)).containsExactly("Rayon invalide autour de Aix.")
    }

    @Test
    fun `weights normalize to exactly 100`() {
        assertThat(ScoreWeights().total).isEqualTo(100)
        val w = ScoreWeights(activity = 50, stack = 50, hiringSignal = 50, distance = 0, size = 0, dynamism = 1)
        assertThat(w.normalized().total).isEqualTo(100)
        assertThat(ScoreWeights(0, 0, 0, 0, 0, 0).normalized().total).isEqualTo(0)
    }

    @Test
    fun `criteria round trip through JSON including polymorphic zones`() {
        val json = Json { encodeDefaults = true }
        val encoded = json.encodeToString(
            Campaign.serializer(),
            complete.copy(
                criteria = complete.criteria.copy(
                    zones =
                        complete.criteria.zones + Zone.France,
                ),
            ),
        )
        assertThat(encoded).contains("\"type\":\"radius\"")
        val decoded = json.decodeFromString(Campaign.serializer(), encoded)
        assertThat(decoded.criteria.zones.last()).isEqualTo(Zone.France)
        assertThat(decoded.criteria.zones.first()).isInstanceOf(Zone.Radius::class.java)
    }

    @Test
    fun `default sizes exclude unknown and zero employees`() {
        assertThat(EmployeeBand.DEFAULT).doesNotContain(EmployeeBand.UNKNOWN)
        assertThat(EmployeeBand.DEFAULT).doesNotContain(EmployeeBand.ZERO)
        assertThat(EmployeeBand.fromCode("12")).isEqualTo(EmployeeBand.B20_49)
    }
}
