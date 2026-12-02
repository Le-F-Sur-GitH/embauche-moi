package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.SearchRunEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.database.entity.establishment
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.HardFilters
import io.github.lefsurgith.target.core.network.source.BodaccClient
import io.github.lefsurgith.target.core.network.source.GeocodingClient
import io.github.lefsurgith.target.core.network.source.RechercheEntreprisesClient
import io.github.lefsurgith.target.core.network.source.SireneClient
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Progress reported to the worker notification. */
data class SearchProgress(val phase: SearchPhase, val collected: Int, val kept: Int, val rejected: Int)

enum class SearchPhase(val label: String) {
    COLLECT("Collecte des entreprises"),
    GEOCODE("Localisation des établissements"),
    BODACC("Vérification des procédures collectives"),
    SIRENE("Vérification au répertoire Sirene"),
    FILTER("Application des filtres"),
    ENRICH("Recherche des sites officiels"),
    SIGNALS("Signaux de recrutement"),
    DONE("Terminé"),
    SCORE("Notation par l'IA"),
}

enum class RunState { RUNNING, DONE, FAILED, CANCELLED }

/** Scoring could not start or had to stop; the message is shown as is. */
class ScoringStopped(message: String) : Exception(message)

/** A failure that a retry later can fix (network, rate limit, server). */
class RetryableSearchException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Runs one campaign search, step by step, saving progress after every page and batch so that a
 * killed process resumes where it stopped. Each step is idempotent.
 */
@Singleton
class CompanySearchEngine @Inject constructor(
    private val campaigns: CampaignRepository,
    private val referential: ReferentialRepository,
    private val companies: CompanyDao,
    private val exclusions: ExclusionDao,
    private val recherche: RechercheEntreprisesClient,
    private val bodacc: BodaccClient,
    private val geocoding: GeocodingClient,
    private val sirene: SireneClient,
    private val signals: SignalCollector,
    private val secrets: SecretStore,
    private val sites: SiteEnricher,
    private val jobs: JobProfiles,
) {
    private val json = Json { ignoreUnknownKeys = true }
    var clock: () -> Long = System::currentTimeMillis

    /** Creates a fresh run (a new search replaces the previous run of the campaign). */
    suspend fun prepare(campaignId: Long) {
        val campaign = requireNotNull(campaigns.get(campaignId)) { "Unknown campaign $campaignId" }
        require(campaign.status == CampaignStatus.READY) { "Campaign $campaignId is not ready" }
        val plan = SearchPlanner(referential).plan(campaign)
        companies.resetVerdicts(campaignId)
        companies.upsertRun(
            SearchRunEntity(
                campaignId = campaignId,
                state = RunState.RUNNING.name,
                planJson = json.encodeToString(ListSerializer(PlannedQuery.serializer()), plan),
                phase = SearchPhase.COLLECT.name,
                collected = companies.countCandidates(campaignId),
                kept = 0,
                rejected = 0,
                error = null,
                startedAt = clock(),
                updatedAt = clock(),
            ),
        )
    }

    /**
     * Runs or resumes the search. Throws [RetryableSearchException] when the network or an API
     * fails, so that the worker retries later from the saved point.
     */
    suspend fun run(campaignId: Long, onProgress: suspend (SearchProgress) -> Unit) {
        val run = companies.getRun(campaignId) ?: run {
            prepare(campaignId)
            requireNotNull(companies.getRun(campaignId))
        }
        if (run.state != RunState.RUNNING.name) return
        try {
            var phase = SearchPhase.valueOf(run.phase)
            if (phase == SearchPhase.COLLECT) {
                prioritizePlan(campaignId)
                collect(campaignId, onProgress)
                phase = advance(campaignId, SearchPhase.GEOCODE)
            }
            if (phase == SearchPhase.GEOCODE) {
                report(campaignId, SearchPhase.GEOCODE, onProgress)
                geocodeMissing(campaignId)
                phase = advance(campaignId, SearchPhase.BODACC)
            }
            if (phase == SearchPhase.BODACC) {
                report(campaignId, SearchPhase.BODACC, onProgress)
                checkBodacc(campaignId)
                phase = advance(campaignId, SearchPhase.SIRENE)
            }
            if (phase == SearchPhase.SIRENE) {
                report(campaignId, SearchPhase.SIRENE, onProgress)
                checkSirene(campaignId)
                phase = advance(campaignId, SearchPhase.FILTER)
            }
            if (phase == SearchPhase.FILTER) {
                report(campaignId, SearchPhase.FILTER, onProgress)
                applyFilters(campaignId)
                phase = advance(campaignId, SearchPhase.SIGNALS)
            }
            if (phase == SearchPhase.SIGNALS) {
                report(campaignId, SearchPhase.SIGNALS, onProgress)
                signals.collect(campaignId)
                rankKept(campaignId)
                phase = advance(campaignId, SearchPhase.ENRICH)
            }
            if (phase == SearchPhase.ENRICH) {
                // Only the best-ranked companies now; the others are read when their scoring batch comes.
                report(campaignId, SearchPhase.ENRICH, onProgress)
                enrichSites(campaignId, onProgress, limit = ScoringEngine.BATCH_SIZE)
                advance(campaignId, SearchPhase.DONE, RunState.DONE)
                report(campaignId, SearchPhase.DONE, onProgress)
            }
        } catch (e: IOException) {
            throw RetryableSearchException("Réseau ou service indisponible", e)
        } catch (e: kotlinx.serialization.SerializationException) {
            fail(campaignId, "Réponse inattendue d'une source de données.")
            throw e
        }
    }

    suspend fun cancel(campaignId: Long) {
        companies.getRun(campaignId)?.let {
            companies.upsertRun(it.copy(state = RunState.CANCELLED.name, updatedAt = clock()))
        }
    }

    suspend fun fail(campaignId: Long, message: String) {
        companies.getRun(campaignId)?.let {
            companies.upsertRun(it.copy(state = RunState.FAILED.name, error = message, updatedAt = clock()))
        }
    }

    // --- Steps ---

    private suspend fun collect(campaignId: Long, onProgress: suspend (SearchProgress) -> Unit) {
        var plan = loadPlan(campaignId)
        for (index in plan.indices) {
            var query = plan[index]
            while (!query.done) {
                if (companies.countCandidates(campaignId) >= MAX_CANDIDATES) {
                    query = query.copy(done = true)
                    break
                }
                val page = recherche.search(query.toQuery(), query.nextPage)
                val now = clock()
                page.hits.forEach { hit ->
                    val c = hit.company
                    companies.upsertRegisterData(
                        c.siren, c.legalName, c.displayName, c.naf, c.sizeBand, c.legalForm, c.isAssociation,
                        c.isPublic, c.active, c.creationDate, c.headOfficeAddress, c.commercialOptOut,
                        c.groupSirens.joinToString(","), now,
                    )
                    val e = hit.establishment
                    companies.insertCandidate(
                        CampaignCompanyEntity(
                            campaignId = campaignId,
                            siren = c.siren,
                            siret = e.siret,
                            address = e.address,
                            postalCode = e.postalCode,
                            city = e.city,
                            departmentCode = e.departmentCode,
                            latitude = e.latitude,
                            longitude = e.longitude,
                            isHeadOffice = e.isHeadOffice,
                            establishmentActive = e.active,
                            distanceKm = null,
                            status = CandidateStatus.FOUND,
                            rejectionReasons = "",
                            foundAt = now,
                        ),
                    )
                }
                val last = page.page >= page.totalPages || page.hits.isEmpty() ||
                    query.nextPage >= RechercheEntreprisesClient.MAX_PAGE
                query = query.copy(nextPage = query.nextPage + 1, totalPages = page.totalPages, done = last)
                plan = plan.toMutableList().also { it[index] = query }
                savePlan(campaignId, plan)
                report(campaignId, SearchPhase.COLLECT, onProgress)
            }
            plan = plan.toMutableList().also { it[index] = query }
            savePlan(campaignId, plan)
        }
    }

    /** Before the first page: in "all sectors" mode, the plan follows the job's employer profile. */
    private suspend fun prioritizePlan(campaignId: Long) {
        val plan = loadPlan(campaignId)
        if (plan.any { it.nextPage > 1 || it.done }) return
        val campaign = requireNotNull(campaigns.get(campaignId))
        if (!campaign.criteria.allSectors) return
        val profile = jobs.profile(campaign) ?: return
        val planner = SearchPlanner(referential)
        savePlan(
            campaignId,
            planner.plan(
                campaign,
                profile,
                jobs.subclasses(profile.coreDivisions),
                jobs.subclasses(profile.hostDivisions),
            ),
        )
    }

    private suspend fun geocodeMissing(campaignId: Long) {
        companies.candidatesWithoutCoordinates(campaignId).forEach { candidate ->
            val address = listOfNotNull(candidate.address).joinToString(" ")
            val found = geocoding.geocode(address) ?: return@forEach
            companies.setCoordinates(campaignId, candidate.siren, found.latitude, found.longitude)
        }
    }

    private suspend fun checkBodacc(campaignId: Long) {
        val sirens = companies.sirensNeedingBodacc(campaignId, olderThan = clock() - BODACC_TTL_MS)
        val since = LocalDate.now(ZoneId.of("Europe/Paris")).minusMonths(BODACC_LOOKBACK_MONTHS).toString()
        sirens.chunked(BodaccClient.BATCH).forEach { batch ->
            val procedures = bodacc.collectiveProcedures(batch, since)
            val now = clock()
            batch.forEach { siren -> companies.setBodacc(siren, procedures[siren], now) }
        }
    }

    private suspend fun checkSirene(campaignId: Long) {
        val key = secrets.get(SECRET_INSEE) ?: return
        companies.pendingSirens(campaignId).forEach { siren ->
            if (sirene.isActive(siren, key) == false) companies.markInactive(siren)
        }
    }

    private suspend fun applyFilters(campaignId: Long) {
        val campaign = requireNotNull(campaigns.get(campaignId))
        val selection = campaign.criteria.sectors
        val nafCache = mutableMapOf<String, Boolean>()
        val regionOf = referential.regionOfDepartment()
        val since = clock() - campaign.reapplyAfterMonths * MONTH_MS
        val globalExclusions = exclusions.observeAll().first().map { it.asModel() }
        val pending = companies.pendingWithCompany(campaignId)
        // NAF matching needs the reference lists: precomputed so the filter itself stays pure.
        if (!campaign.criteria.allSectors) {
            pending.mapNotNull { it.company.naf }.distinct().forEach { naf ->
                nafCache[naf] = referential.nafMatches(selection, naf)
            }
        }
        val profile = jobs.profile(campaign)
        val filters = HardFilters(
            jobProfile = profile,
            campaign = campaign,
            globalExclusions = globalExclusions,
            nafAllowed = { campaign.criteria.allSectors || nafCache[it] == true },
            regionOfDepartment = { regionOf[it] },
            recentlyApplied = companies.appliedSince(since).toSet(),
        )
        pending.forEach { row ->
            val eval = filters.evaluate(row.company.asModel(), row.candidate.establishment())
            companies.setVerdict(
                campaignId = campaignId,
                siren = row.candidate.siren,
                status = if (eval.kept) CandidateStatus.KEPT else CandidateStatus.REJECTED,
                reasons = eval.reasons.joinToString(",") { it.name },
                distanceKm = eval.distanceKm,
            )
        }
    }

    /** Free ranking of the kept companies: fit with the job, distance, size, hiring signals. */
    private suspend fun rankKept(campaignId: Long) {
        val kept = companies.keptWithCompany(campaignId)
        val campaign = requireNotNull(campaigns.get(campaignId))
        val profile = jobs.profile(campaign)
        val alternance =
            io.github.lefsurgith.target.core.model.campaign.ContractType.ALTERNANCE in campaign.criteria.contracts
        // What the user's own refusals and replies taught, across every search.
        val taste = io.github.lefsurgith.target.core.model.company.LearnedTaste(
            companies.allDismissals().map { it.naf },
            companies.welcomingNafs(),
        )
        val maxDistance = kept.mapNotNull { it.candidate.distanceKm }.maxOrNull()
        val since = clock() - SignalCollector.SIGNAL_TTL_MS
        kept.forEach { row ->
            val priority = io.github.lefsurgith.target.core.model.company.Priority.of(
                sizeBand = row.company.sizeBand,
                distanceKm = row.candidate.distanceKm,
                maxDistanceKm = maxDistance,
                hiringSignals = companies.signalCount(row.candidate.siren, since),
                affinity = ((profile?.affinity(row.company.naf) ?: NEUTRAL_AFFINITY) * taste.factor(row.company.naf))
                    .coerceAtMost(1.0),
                alternance = alternance,
            )
            companies.setPriority(campaignId, row.candidate.siren, priority)
        }
    }

    /**
     * Official sites of the best-ranked kept companies, a few domains at a time (each host keeps its
     * 1 request per second). A company is checked again only after [SITE_TTL_MS]; an interrupted run
     * resumes.
     */
    private suspend fun enrichSites(campaignId: Long, onProgress: suspend (SearchProgress) -> Unit, limit: Int) {
        val todo = companies.keptNeedingSite(campaignId, olderThan = clock() - SITE_TTL_MS, limit = limit)
        val semaphore = kotlinx.coroutines.sync.Semaphore(SITE_PARALLELISM)
        kotlinx.coroutines.coroutineScope {
            todo.forEach { company ->
                launch {
                    semaphore.withPermit {
                        val candidate = companies.observeCandidate(campaignId, company.siren).first()
                        sites.enrich(company, candidate, campaignId)
                    }
                }
            }
        }
        report(campaignId, SearchPhase.ENRICH, onProgress)
    }

    // --- Run bookkeeping ---

    private suspend fun loadPlan(campaignId: Long): List<PlannedQuery> = json.decodeFromString(
        ListSerializer(PlannedQuery.serializer()),
        requireNotNull(companies.getRun(campaignId)).planJson,
    )

    private suspend fun savePlan(campaignId: Long, plan: List<PlannedQuery>) {
        val run = requireNotNull(companies.getRun(campaignId))
        companies.upsertRun(
            run.copy(
                planJson = json.encodeToString(ListSerializer(PlannedQuery.serializer()), plan),
                collected = companies.countCandidates(campaignId),
                updatedAt = clock(),
            ),
        )
    }

    private suspend fun advance(campaignId: Long, phase: SearchPhase, state: RunState = RunState.RUNNING): SearchPhase {
        val run = requireNotNull(companies.getRun(campaignId))
        companies.upsertRun(
            run.copy(
                phase = phase.name,
                state = state.name,
                collected = companies.countCandidates(campaignId),
                kept = companies.countByStatus(campaignId, CandidateStatus.KEPT),
                rejected = companies.countByStatus(campaignId, CandidateStatus.REJECTED),
                updatedAt = clock(),
            ),
        )
        return phase
    }

    private suspend fun report(campaignId: Long, phase: SearchPhase, onProgress: suspend (SearchProgress) -> Unit) {
        onProgress(
            SearchProgress(
                phase = phase,
                collected = companies.countCandidates(campaignId),
                kept = companies.countByStatus(campaignId, CandidateStatus.KEPT),
                rejected = companies.countByStatus(campaignId, CandidateStatus.REJECTED),
            ),
        )
    }

    companion object {
        /** Upper bound per search: well above the spec's 500 (O4), bounded for phone resources. */
        const val MAX_CANDIDATES = 1_500

        /** Ranking weight of the job fit when no profile could be built. */
        private const val NEUTRAL_AFFINITY = 0.45

        /** BODACC notices younger than this exclude a company (DECISIONS.md D-032). */
        const val BODACC_LOOKBACK_MONTHS = 36L
        private const val BODACC_TTL_MS = 7L * 24 * 3600 * 1000
        private const val MONTH_MS = 30L * 24 * 3600 * 1000

        val SECRET_INSEE = SecretKey("source.insee")
        private const val SITE_TTL_MS = 30L * 24 * 3600 * 1000
        private const val SITE_PARALLELISM = 4
    }
}
