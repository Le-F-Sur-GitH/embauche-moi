package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.ai.site.SiteProposalService
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.model.company.DomainCandidates
import io.github.lefsurgith.target.core.model.company.LegalNoticeCheck
import io.github.lefsurgith.target.core.model.company.SiteStatus
import io.github.lefsurgith.target.core.network.crawl.HomePage
import io.github.lefsurgith.target.core.network.crawl.SiteCrawler
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finds and validates a company's official site, then stores excerpts of its useful pages
 *. A site is kept only with evidence from its own legal notice.
 */
@Singleton
class SiteEnricher @Inject constructor(
    private val companies: CompanyDao,
    private val crawler: SiteCrawler,
    private val proposals: SiteProposalService,
    private val logos: LogoStore,
) {
    var clock: () -> Long = System::currentTimeMillis

    /** Candidate home pages derived from names; replaceable in tests. */
    var nameCandidates: (CompanyEntity) -> List<String> = { c ->
        DomainCandidates.fromNames(c.legalName, c.displayName).map { "https://$it" }
    }

    suspend fun enrich(company: CompanyEntity, candidate: CampaignCompanyEntity?, campaignId: Long?): SiteStatus {
        var sawOtherCompany = false
        val tried = mutableSetOf<String>()
        val sources = sequence {
            yieldAll(nameCandidates(company))
            yield(AI_MARKER)
        }
        for (source in sources) {
            val urls = if (source == AI_MARKER) {
                proposals.propose(
                    legalName = company.legalName,
                    displayName = company.displayName,
                    activity = company.naf.orEmpty(),
                    city = candidate?.city.orEmpty(),
                    campaignId = campaignId,
                )
            } else {
                listOf(source)
            }
            for (url in urls) {
                if (!tried.add(url)) continue
                when (val result = tryCandidate(url, company, candidate)) {
                    is Attempt.Validated -> return result.status
                    Attempt.OtherCompany -> sawOtherCompany = true
                    Attempt.Nothing -> Unit
                }
            }
        }
        val status = if (sawOtherCompany) SiteStatus.OTHER_COMPANY else SiteStatus.NOT_FOUND
        companies.setSite(company.siren, null, status.name, null, clock())
        companies.replaceExcerpts(company.siren, emptyList())
        return status
    }

    private sealed interface Attempt {
        data class Validated(val status: SiteStatus) : Attempt

        data object OtherCompany : Attempt

        data object Nothing : Attempt
    }

    private suspend fun tryCandidate(url: String, company: CompanyEntity, candidate: CampaignCompanyEntity?): Attempt {
        val home = crawler.home(url) ?: return Attempt.Nothing
        // Footers often carry the RCS number: the whole home page counts as evidence too.
        val evidencePages = crawler.legalPages(home) + crawler.homeText(home)
        var other = false
        for (page in evidencePages) {
            when (LegalNoticeCheck.check(page.text, company.siren, company.legalName)) {
                LegalNoticeCheck.Verdict.SirenMatch -> return validate(
                    company,
                    SiteStatus.VALIDATED_SIREN,
                    page.url,
                    home,
                )

                is LegalNoticeCheck.Verdict.OtherCompany -> other = true

                LegalNoticeCheck.Verdict.NameMatch -> if (!other &&
                    placeMatches(evidencePages.joinToString(" ") { it.text }, candidate)
                ) {
                    return validate(company, SiteStatus.VALIDATED_NAME, page.url, home)
                }

                LegalNoticeCheck.Verdict.NoEvidence -> Unit
            }
        }
        return if (other) Attempt.OtherCompany else Attempt.Nothing
    }

    private suspend fun validate(
        company: CompanyEntity,
        status: SiteStatus,
        evidenceUrl: String,
        home: HomePage,
    ): Attempt {
        val root = home.finalUrl.newBuilder().encodedPath("/").query(null).fragment(null).build().toString()
        val now = clock()
        val pages = crawler.crawl(home)
        // The logo is only taken from a validated site, never from a candidate that failed.
        crawler.logo(home) { logos.save(company.siren, it) }
        companies.setLogoChecked(company.siren, now)
        companies.setSite(company.siren, root, status.name, evidenceUrl, now)
        companies.replaceExcerpts(
            company.siren,
            pages.map {
                CompanyExcerptEntity(
                    siren = company.siren,
                    url = it.url,
                    category = it.category.name,
                    title = it.title,
                    text = it.text,
                    fetchedAt = now,
                )
            },
        )
        return Attempt.Validated(status)
    }

    /**
     * A name-only match must also show the establishment's postal code or city: protects against a
     * homonym company's site.
     */
    private fun placeMatches(text: String, candidate: CampaignCompanyEntity?): Boolean {
        candidate ?: return false
        val haystack = normalize(text)
        val postal = candidate.postalCode?.takeIf { it.length == 5 }
        val city = candidate.city?.let(::normalize)?.takeIf { it.length >= 3 }
        return (postal != null && postal in haystack) || (city != null && city in haystack)
    }

    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("[^a-z0-9]+"), " ")

    companion object {
        private const val AI_MARKER = "__ai__"
    }
}
