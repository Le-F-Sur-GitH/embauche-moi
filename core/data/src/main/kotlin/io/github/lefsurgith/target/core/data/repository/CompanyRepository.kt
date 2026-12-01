package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.database.entity.establishment
import io.github.lefsurgith.target.core.model.company.Company
import io.github.lefsurgith.target.core.model.company.CompanyExcerpt
import io.github.lefsurgith.target.core.model.company.Establishment
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.model.company.SiteStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Enriched company sheet (spec 3.2 step 4, "fiche enrichie"). */
data class CompanyDetail(
    val company: Company,
    val establishment: Establishment?,
    val distanceKm: Double?,
    val siteStatus: SiteStatus?,
    val site: String?,
    val siteEvidenceUrl: String?,
    val excerpts: List<CompanyExcerpt>,
)

@Singleton
class CompanyRepository @Inject constructor(private val dao: CompanyDao) {

    fun detail(campaignId: Long, siren: String): Flow<CompanyDetail?> = combine(
        dao.observeCompany(siren),
        dao.observeCandidate(campaignId, siren),
        dao.observeExcerpts(siren),
    ) { company, candidate, excerpts ->
        company ?: return@combine null
        CompanyDetail(
            company = company.asModel(),
            establishment = candidate?.establishment(),
            distanceKm = candidate?.distanceKm,
            siteStatus = company.siteStatus?.let { runCatching { SiteStatus.valueOf(it) }.getOrNull() },
            site = company.validatedSite,
            siteEvidenceUrl = company.siteEvidenceUrl,
            excerpts = excerpts.map {
                CompanyExcerpt(
                    id = it.id,
                    siren = it.siren,
                    url = it.url,
                    category = runCatching { ExcerptCategory.valueOf(it.category) }.getOrDefault(ExcerptCategory.HOME),
                    title = it.title,
                    text = it.text,
                    fetchedAtEpochMillis = it.fetchedAt,
                )
            },
        )
    }
}
