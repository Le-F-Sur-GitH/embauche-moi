package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.ai.AiFailure
import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.LlmError
import io.github.lefsurgith.target.core.ai.score.ScoreResult
import io.github.lefsurgith.target.core.ai.score.ScoringInput
import io.github.lefsurgith.target.core.ai.score.ScoringService
import io.github.lefsurgith.target.core.ai.score.ScoringSource
import io.github.lefsurgith.target.core.ai.userMessage
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.AiCallLogDao
import io.github.lefsurgith.target.core.database.dao.CandidateWithCompany
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.CompanyScoreEntity
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.campaign.startText
import io.github.lefsurgith.target.core.model.campaign.startsImmediately
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.model.company.ScoreVerdict
import io.github.lefsurgith.target.core.model.company.SourcedReason
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.cv.CvParsed
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Cost forecast shown before scoring starts. */
data class ScoringEstimate(
    /** Companies in the next batch. */
    val companies: Int,
    val perCompany: CostEstimate?,
    val budgetUsd: Double,
    val spentUsd: Double,
    /** Companies still to score, this batch included. */
    val remaining: Int = companies,
) {
    val maxTotalUsd: Double? get() = perCompany?.maxUsd?.let { it * companies }
}

/**
 * Scores the companies kept by a search, then has each score cross-checked.
 * Resumable: companies still `KEPT` are the ones left to score. Stops at the campaign budget.
 */
@Singleton
class ScoringEngine @Inject constructor(
    private val campaigns: CampaignRepository,
    private val companies: CompanyDao,
    private val cvs: CvDao,
    private val profiles: ProfileDao,
    private val calls: AiCallLogDao,
    private val referential: ReferentialRepository,
    private val scoring: ScoringService,
    /** Sites of companies outside the first batch are read just before their scoring. */
    private val sites: javax.inject.Provider<SiteEnricher>,
) {
    private val json = Json { encodeDefaults = true }
    var clock: () -> Long = System::currentTimeMillis

    suspend fun estimate(campaignId: Long): ScoringEstimate {
        val campaign = requireNotNull(campaigns.get(campaignId))
        companies.requeueFailedScores(campaignId)
        val kept = companies.keptWithCompany(campaignId)
        val sample = kept.firstOrNull()?.let { input(campaign, it, candidateText(campaign)) }
        return ScoringEstimate(
            companies = minOf(kept.size, BATCH_SIZE),
            remaining = kept.size,
            perCompany = sample?.let { scoring.estimateCostPerCompany(it) },
            budgetUsd = campaign.aiBudgetUsd,
            spentUsd = calls.costForCampaign(campaignId),
        )
    }

    /** @throws ScoringStopped when configuration or budget prevents scoring. */
    suspend fun run(campaignId: Long, onProgress: suspend (scored: Int, proposed: Int, left: Int) -> Unit) {
        val campaign = requireNotNull(campaigns.get(campaignId)) { "Unknown campaign $campaignId" }
        scoring.missingConfiguration()?.let { throw ScoringStopped(it) }
        val candidate = candidateText(campaign)
        companies.requeueFailedScores(campaignId)
        setRun(campaignId, RunState.RUNNING, null)
        // Best pre-ranked companies first, so the sort fills up with the most promising ones early.
        val todo = companies.keptWithCompany(campaignId).take(BATCH_SIZE)
        val lock = kotlinx.coroutines.sync.Mutex()
        val spentAtStart = calls.costForCampaign(campaignId)
        var scored = 0
        var proposed = 0
        var inFlight = 0

        // Strict budget with parallel scoring: a company starts only if what is spent plus what the
        // companies in progress will probably cost stays under the budget.
        suspend fun reserveOrStop() = lock.withLock {
            val spent = calls.costForCampaign(campaignId)
            val perCompany = if (scored == 0) 0.0 else (spent - spentAtStart) / scored
            if (spent + inFlight * perCompany >= campaign.aiBudgetUsd) {
                val message = "Budget IA de la campagne atteint (${"%.2f".format(campaign.aiBudgetUsd)} \$). " +
                    "Augmente-le dans ta recherche pour noter les ${todo.size - scored} entreprises restantes."
                setRun(campaignId, RunState.FAILED, message)
                throw ScoringStopped(message)
            }
            inFlight++
        }

        suspend fun process(row: io.github.lefsurgith.target.core.database.dao.CandidateWithCompany) {
            reserveOrStop()
            val fresh = if (row.company.siteCheckedAt == null) {
                try {
                    sites.get().enrich(row.company, row.candidate, campaignId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No site: scored on the register data alone, and rejected if that is too thin.
                }
                companies.get(row.candidate.siren)?.let { row.copy(company = it) } ?: row
            } else {
                row
            }
            val status = scoreOne(campaign, input(campaign, fresh, candidate))
            lock.withLock {
                inFlight--
                scored++
                if (status == CandidateStatus.PROPOSED) proposed++
                onProgress(scored, proposed, todo.size - scored)
            }
        }

        // The first company alone, to learn what one costs; then several at once (AI calls and site reads
        // of different companies wait on the network, not on each other).
        todo.firstOrNull()?.let { process(it) }
        val slots = kotlinx.coroutines.sync.Semaphore(PARALLEL_COMPANIES)
        kotlinx.coroutines.coroutineScope {
            todo.drop(1).forEach { row -> launch { slots.withPermit { process(row) } } }
        }
        setRun(campaignId, RunState.DONE, null)
    }

    private suspend fun scoreOne(campaign: Campaign, input: ScoringInput): CandidateStatus {
        val scored = when (val outcome = scoring.score(input, campaign.id)) {
            is AiOutcome.Success -> outcome
            is AiOutcome.Failure -> return failed(campaign, input.siren, outcome.reason)
        }
        val result = scored.value
        // The review can only block a proposal: a company already below the threshold or rejected is
        // not proposed anyway, so it is not sent to the second model (half the time and cost for it).
        if (result.verdict != ScoreVerdict.KEEP || result.score < campaign.threshold) {
            save(
                campaign.id,
                input.siren,
                result,
                false,
                emptyList(),
                model = "${scored.model.provider.name}/${scored.model.model}",
                reviewerModel = null,
            )
            companies.setStatus(campaign.id, input.siren, CandidateStatus.SCORED, null, null)
            return CandidateStatus.SCORED
        }
        val reviewed = when (val outcome = scoring.review(input, result, campaign.id)) {
            is AiOutcome.Success -> outcome
            is AiOutcome.Failure -> return failed(campaign, input.siren, outcome.reason, result)
        }
        val review = reviewed.value
        save(
            campaign.id,
            input.siren,
            result,
            review.agrees,
            review.issues,
            model = "${scored.model.provider.name}/${scored.model.model}",
            reviewerModel = "${reviewed.model.provider.name}/${reviewed.model.model}",
        )
        val proposable = result.verdict == ScoreVerdict.KEEP && review.agrees && result.score >= campaign.threshold
        val status = if (proposable) CandidateStatus.PROPOSED else CandidateStatus.SCORED
        companies.setStatus(campaign.id, input.siren, status, null, null)
        return status
    }

    /**
     * A transient failure leaves the company to score later; anything else (invalid output, refusal)
     * means "not proposed", with the reason kept.
     */
    private suspend fun failed(
        campaign: Campaign,
        siren: String,
        reason: AiFailure,
        partial: ScoreResult? = null,
    ): CandidateStatus {
        when (reason) {
            is AiFailure.NotConfigured -> throw ScoringStopped(reason.userMessage())

            is AiFailure.Provider -> when {
                // No credit, a refused key or a rejected request (retired model, bad parameter) concerns
                // every company: stop and say why, instead of marking each company as unscorable.
                reason.error == LlmError.QuotaExhausted || reason.error == LlmError.Unauthorized ||
                    reason.error is LlmError.InvalidRequest -> {
                    setRun(campaign.id, RunState.FAILED, reason.userMessage())
                    throw ScoringStopped(reason.userMessage())
                }

                reason.error.retryable -> throw RetryableSearchException(reason.userMessage())
            }

            is AiFailure.InvalidOutput -> Unit
        }
        save(
            campaignId = campaign.id,
            siren = siren,
            result = partial ?: ScoreResult(0, ScoreVerdict.REJECT, emptyList(), emptyList(), ""),
            agrees = false,
            issues = listOf("Notation impossible : ${reason.userMessage()}"),
        )
        companies.setStatus(campaign.id, siren, CandidateStatus.SCORED, null, null)
        return CandidateStatus.SCORED
    }

    private suspend fun save(
        campaignId: Long,
        siren: String,
        result: ScoreResult,
        agrees: Boolean,
        issues: List<String>,
        model: String = "",
        reviewerModel: String? = null,
    ) {
        companies.upsertScore(
            CompanyScoreEntity(
                campaignId = campaignId,
                siren = siren,
                score = result.score,
                verdict = result.verdict.name,
                reasonsJson = json.encodeToString(ListSerializer(SourcedReason.serializer()), result.reasons),
                redFlagsJson = json.encodeToString(ListSerializer(String.serializer()), result.redFlags),
                targetService = result.targetService,
                reviewConfirmed = agrees,
                reviewIssuesJson = json.encodeToString(ListSerializer(String.serializer()), issues),
                model = model,
                reviewerModel = reviewerModel,
                scoredAt = clock(),
            ),
        )
    }

    private suspend fun input(campaign: Campaign, row: CandidateWithCompany, candidate: String): ScoringInput {
        val c = row.company
        val e = row.candidate
        val nafLabel = c.naf?.let { referential.nafByCode(it)?.label }
        val size = EmployeeBand.fromCode(c.sizeBand)?.label ?: "inconnu"
        val distance = e.distanceKm?.let { "${it.roundToInt()} km de la zone choisie" }
        val registerUrl = "https://annuaire-entreprises.data.gouv.fr/entreprise/${c.siren}"
        val register = ScoringSource(
            url = registerUrl,
            label = "Registre officiel",
            text = listOfNotNull(
                "Raison sociale : ${c.legalName}",
                "Activité principale (NAF) : ${c.naf.orEmpty()} ${nafLabel.orEmpty()}",
                "Effectif : $size",
                c.creationDate?.let { "Date de création : $it" },
                "Établissement : ${e.address.orEmpty()}",
            ).joinToString("\n"),
        )
        val excerpts = companies.observeExcerpts(c.siren).first().map {
            val label = runCatching { ExcerptCategory.valueOf(it.category).label }.getOrDefault(it.category)
            ScoringSource(url = it.url, label = "Site : $label", text = it.text)
        }
        // Hiring signals, sourced like the site excerpts.
        val signalSources = companies.signals(c.siren, since = clock() - SignalCollector.SIGNAL_TTL_MS).map {
            val label = runCatching { SignalSource.valueOf(it.source).label }.getOrDefault(it.source)
            ScoringSource(url = it.url, label = "Signal de recrutement : $label", text = it.text)
        }
        val companyText = listOfNotNull(
            "Raison sociale : ${c.legalName}",
            if (c.displayName != c.legalName) "Nom d'usage : ${c.displayName}" else null,
            "Activité : ${nafLabel ?: c.naf.orEmpty()}",
            "Effectif : $size",
            "Ville : ${e.city.orEmpty()}" + (distance?.let { " ($it)" } ?: ""),
            "Site officiel : " + (c.validatedSite ?: "aucun site validé"),
        ).joinToString("\n")
        return ScoringInput(
            siren = c.siren,
            candidate = candidate,
            company = companyText,
            weights = weightsText(campaign),
            sources = listOf(register) + excerpts + signalSources,
        )
    }

    /** What the scorer knows of the candidate: the validated CV and the campaign, nothing else. */
    private suspend fun candidateText(campaign: Campaign): String {
        val doc =
            campaign.cvId?.let { cvs.getDocument(it) } ?: cvs.observeDocuments().first().firstOrNull { it.isDefault }
        if (doc?.parseState !=
            CvParseState.VALIDATED
        ) {
            throw ScoringStopped("Valide un CV dans ton profil avant de lancer la machine.")
        }
        val parsed =
            cvs.getParsed(doc.id)?.json?.let {
                Json { ignoreUnknownKeys = true }.decodeFromString(CvParsed.serializer(), it)
            }
                ?: throw ScoringStopped("Valide un CV dans ton profil avant de lancer la machine.")
        val criteria = campaign.criteria
        val strengths = profiles.get()?.strengths.orEmpty()
        return buildString {
            appendLine("Contrat recherché : ${criteria.contracts.joinToString { it.label }}")
            if (criteria.alternanceRhythm.isNotBlank()) appendLine("Rythme : ${criteria.alternanceRhythm}")
            criteria.startText()?.let { appendLine("Début : $it") }
            criteria.durationMonths?.let { appendLine("Durée : $it mois") }
            appendLine(
                "Postes visés : " + (
                    criteria.romeJobs.map {
                        it.label
                    } + criteria.freeJobTitles
                    ).joinToString(" ; "),
            )
            if (criteria.allSectors) {
                appendLine(
                    "Recherche tous secteurs : le poste visé existe dans toute structure d'une certaine taille. " +
                        "Le secteur de l'entreprise n'est pas un critère ; juge si elle a besoin de ce métier en interne.",
                )
            }
            appendLine("Compétences : ${parsed.skills.joinToString(", ")}")
            appendLine("Outils : ${parsed.tools.joinToString(", ")}")
            appendLine(
                "Expériences : " + parsed.experiences.joinToString(" ; ") {
                    listOf(it.title, it.company, listOf(it.start, it.end).filter(String::isNotBlank).joinToString("-"))
                        .filter(String::isNotBlank).joinToString(", ")
                },
            )
            appendLine(
                "Formation : " + parsed.education.joinToString(" ; ") {
                    "${it.degree} ${it.school} ${it.year}".trim()
                },
            )
            if (parsed.languages.isNotEmpty()) appendLine("Langues : ${parsed.languages.joinToString(", ")}")
            if (strengths.isNotBlank()) appendLine("Points forts : $strengths")
        }.trim()
    }

    private fun weightsText(campaign: Campaign): String {
        val w = campaign.weights.normalized()
        return """
            Adéquation activité / poste visé : ${w.activity} %
            Adéquation outils / CV : ${w.stack} %
            Signal de recrutement : ${w.hiringSignal} %
            Distance : ${w.distance} %
            Taille adaptée au contrat : ${w.size} %
            Dynamisme (actualités, croissance) : ${w.dynamism} %
            Seuil de proposition : ${campaign.threshold} / 100
        """.trimIndent()
    }

    private suspend fun setRun(campaignId: Long, state: RunState, error: String?) {
        val run = companies.getRun(campaignId) ?: return
        companies.upsertRun(
            run.copy(
                phase = SearchPhase.SCORE.name,
                state = state.name,
                error = error,
                kept = companies.countByStatus(campaignId, CandidateStatus.KEPT),
                updatedAt = clock(),
            ),
        )
    }

    companion object {
        /** Companies scored per run, best ranked first; "100 de plus" scores the next ones. */
        const val BATCH_SIZE = 100

        /** Companies scored at the same time. The budget is checked before each one starts. */
        const val PARALLEL_COMPANIES = 8
    }
}
