package io.github.lefsurgith.target.core.model.company

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.Exclusion
import io.github.lefsurgith.target.core.model.ExclusionReason
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignCriteria
import io.github.lefsurgith.target.core.model.campaign.CampaignExclusion
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.campaign.OrgKind
import io.github.lefsurgith.target.core.model.campaign.Zone
import org.junit.Test

class HardFiltersTest {

    private val aix = Zone.Radius("Aix-en-Provence", "13001", "13100", 43.5283, 5.4474, 30)

    private fun campaign(
        zones: List<Zone> = listOf(aix),
        exclusions: List<CampaignExclusion> = emptyList(),
        sizes: Set<EmployeeBand> = EmployeeBand.DEFAULT,
        orgKinds: Set<OrgKind> = setOf(OrgKind.PRIVATE),
    ) = Campaign(
        name = "Test",
        criteria = CampaignCriteria(
            contracts = setOf(ContractType.ALTERNANCE),
            zones = zones,
            exclusions = exclusions,
            sizes = sizes,
            orgKinds = orgKinds,
        ),
    )

    private fun filters(
        campaign: Campaign = campaign(),
        global: List<Exclusion> = emptyList(),
        applied: Set<String> = emptySet(),
    ) = HardFilters(
        campaign = campaign,
        globalExclusions = global,
        nafAllowed = { it.startsWith("62.") },
        regionOfDepartment = { mapOf("13" to "93", "84" to "93", "75" to "11")[it] },
        recentlyApplied = applied,
    )

    private val company = Company(
        siren = "477550370",
        legalName = "SERENSIA",
        displayName = "SERENSIA",
        naf = "62.01Z",
        sizeBand = "12",
        legalForm = "5710",
        isAssociation = false,
        isPublic = false,
        active = true,
        creationDate = "2004-06-25",
        headOfficeAddress = "15 RUE DES MATHURINS 75009 PARIS",
        commercialOptOut = false,
        collectiveProcedureDate = null,
        bodaccCheckedAtEpochMillis = 1L,
    )

    /** Establishment in Aix, about 9 km from the city centre. */
    private val aixEstablishment = Establishment(
        siret = "47755037000084",
        address = "1165 AV JEAN-RENE GUILLIBERT GAUTIER DE LA LAUZIERE",
        postalCode = "13290",
        city = "AIX-EN-PROVENCE",
        departmentCode = "13",
        latitude = 43.4792,
        longitude = 5.3694,
        isHeadOffice = false,
        active = true,
    )

    private val parisHeadOffice = aixEstablishment.copy(
        postalCode = "75009",
        city = "PARIS",
        departmentCode = "75",
        latitude = 48.8730,
        longitude = 2.3275,
        isHeadOffice = true,
    )

    @Test
    fun `a matching company is kept with its distance`() {
        val eval = filters().evaluate(company, aixEstablishment)
        assertThat(eval.reasons).isEmpty()
        assertThat(eval.distanceKm!!).isWithin(1.0).of(9.0)
    }

    @Test
    fun `distance uses the establishment, not the head office (homonym trap)`() {
        assertThat(filters().evaluate(company, parisHeadOffice).reasons).containsExactly(RejectionReason.OUT_OF_ZONE)
    }

    @Test
    fun `temporary work and recruitment agencies are never spontaneous targets`() {
        val agency = company.copy(naf = "78.20Z")
        val eval = HardFilters(
            campaign = campaign(),
            globalExclusions = emptyList(),
            nafAllowed = { true },
            regionOfDepartment = { "93" },
            recentlyApplied = emptySet(),
        ).evaluate(agency, aixEstablishment)
        assertThat(eval.reasons).containsExactly(RejectionReason.RECRUITMENT_AGENCY)
    }

    @Test
    fun `closed companies and collective procedures are rejected`() {
        val closed = filters().evaluate(company.copy(active = false), aixEstablishment)
        val liquidation = filters().evaluate(company.copy(collectiveProcedureDate = "2026-03-01"), aixEstablishment)
        val unchecked = filters().evaluate(company.copy(bodaccCheckedAtEpochMillis = null), aixEstablishment)
        assertThat(closed.reasons).containsExactly(RejectionReason.INACTIVE)
        assertThat(liquidation.reasons).containsExactly(RejectionReason.COLLECTIVE_PROCEDURE)
        assertThat(unchecked.reasons).containsExactly(RejectionReason.BODACC_UNCHECKED)
    }

    @Test
    fun `NAF outside the sectors is rejected even when the activity looks close`() {
        val eval = filters().evaluate(company.copy(naf = "58.29C"), aixEstablishment)
        assertThat(eval.reasons).containsExactly(RejectionReason.NAF_NOT_ALLOWED)
        assertThat(filters().evaluate(company.copy(naf = null), aixEstablishment).reasons)
            .containsExactly(RejectionReason.NAF_NOT_ALLOWED)
    }

    @Test
    fun `size, unknown size and organization kind are checked`() {
        assertThat(filters().evaluate(company.copy(sizeBand = "00"), aixEstablishment).reasons)
            .containsExactly(RejectionReason.SIZE_NOT_ALLOWED)
        assertThat(filters().evaluate(company.copy(sizeBand = null), aixEstablishment).reasons)
            .containsExactly(RejectionReason.SIZE_NOT_ALLOWED)
        assertThat(filters().evaluate(company.copy(isAssociation = true), aixEstablishment).reasons)
            .containsExactly(RejectionReason.ORG_KIND_NOT_ALLOWED)
        val withAssociations = filters(campaign(orgKinds = setOf(OrgKind.PRIVATE, OrgKind.ASSOCIATION)))
        assertThat(withAssociations.evaluate(company.copy(isAssociation = true), aixEstablishment).reasons).isEmpty()
    }

    @Test
    fun `department and region zones use the establishment department`() {
        val dep = filters(campaign(zones = listOf(Zone.Department("13", "Bouches-du-Rhône"))))
        val region = filters(campaign(zones = listOf(Zone.Region("93", "PACA"))))
        val france = filters(campaign(zones = listOf(Zone.France)))
        assertThat(dep.evaluate(company, aixEstablishment).kept).isTrue()
        assertThat(dep.evaluate(company, parisHeadOffice).reasons).containsExactly(RejectionReason.OUT_OF_ZONE)
        assertThat(region.evaluate(company, aixEstablishment.copy(departmentCode = "84")).kept).isTrue()
        assertThat(france.evaluate(company, parisHeadOffice).kept).isTrue()
    }

    @Test
    fun `an establishment without location fails a radius zone`() {
        val unknown = aixEstablishment.copy(latitude = null, longitude = null, postalCode = null, departmentCode = null)
        assertThat(filters().evaluate(company, unknown).reasons).containsExactly(RejectionReason.NO_LOCATION)
    }

    @Test
    fun `campaign and global exclusions apply`() {
        val c = campaign(
            exclusions = listOf(
                CampaignExclusion(ExclusionType.KEYWORD, "interim"),
                CampaignExclusion(ExclusionType.CITY, "aix-en-provence"),
                CampaignExclusion(ExclusionType.NAF, "62.01"),
            ),
        )
        val optOut = Exclusion(
            type = ExclusionType.COMPANY,
            value = "477550370",
            reason = ExclusionReason.OPT_OUT,
            permanent = true,
            createdAtEpochMillis = 0,
        )
        val eval = filters(c, global = listOf(optOut))
            .evaluate(company.copy(displayName = "SERENSIA INTÉRIM"), aixEstablishment)
        assertThat(eval.reasons).containsExactly(
            RejectionReason.NAF_EXCLUDED,
            RejectionReason.EXCLUDED_COMPANY,
            RejectionReason.EXCLUDED_KEYWORD,
            RejectionReason.EXCLUDED_CITY,
        )
    }

    @Test
    fun `a group exclusion covers subsidiaries of the holding`() {
        val c = campaign(exclusions = listOf(CampaignExclusion(ExclusionType.GROUP, "542051180")))
        val subsidiary = company.copy(groupSirens = listOf("542051180"))
        assertThat(
            filters(c).evaluate(subsidiary, aixEstablishment).reasons,
        ).containsExactly(RejectionReason.EXCLUDED_GROUP)
    }

    @Test
    fun `a recent application blocks the company`() {
        assertThat(filters(applied = setOf("477550370")).evaluate(company, aixEstablishment).reasons)
            .containsExactly(RejectionReason.ALREADY_APPLIED)
    }

    @Test
    fun `geo helpers`() {
        assertThat(distanceKm(48.8566, 2.3522, 43.2965, 5.3698)).isWithin(5.0).of(661.0)
        assertThat(departmentFromPostalCode("13290")).isEqualTo("13")
        assertThat(departmentFromPostalCode("97411")).isEqualTo("974")
        assertThat(departmentFromPostalCode("20000")).isNull()
        assertThat(departmentFromPostalCode("1329")).isNull()
    }
}
