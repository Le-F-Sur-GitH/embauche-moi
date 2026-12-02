package io.github.lefsurgith.target.core.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.data.search.ScoringEngine
import io.github.lefsurgith.target.core.data.search.ScoringEstimate
import io.github.lefsurgith.target.core.data.work.CompanySearchWorker
import io.github.lefsurgith.target.core.data.work.ScoringWorker
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.entity.CompanyScoreEntity
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.database.entity.establishment
import io.github.lefsurgith.target.core.model.ExclusionReason
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.campaign.CampaignExclusion
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.Company
import io.github.lefsurgith.target.core.model.company.CompanyScore
import io.github.lefsurgith.target.core.model.company.DismissReason
import io.github.lefsurgith.target.core.model.company.Establishment
import io.github.lefsurgith.target.core.model.company.ScoreVerdict
import io.github.lefsurgith.target.core.model.company.SourcedReason
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** One card of the company swipe. */
data class SwipeCard(
    val company: Company,
    val establishment: Establishment,
    val distanceKm: Double?,
    val score: CompanyScore,
)

/** Another selected company of the same group. */
data class GroupConflict(val otherLegalName: String)

/** A criteria change learned from left swipes, applied only if the user accepts. */
sealed interface SwipeSuggestion {
    val text: String

    data class ExcludeNaf(val naf: String, val count: Int) : SwipeSuggestion {
        override val text get() = "Tu as écarté $count entreprises du code NAF $naf pour leur secteur : l'exclure ?"
    }

    data class MoreWeightOnDistance(val count: Int) : SwipeSuggestion {
        override val text get() = "$count entreprises écartées car trop loin : donner plus de poids à la distance ?"
    }
}

@Singleton
class SwipeRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val companies: CompanyDao,
    private val exclusions: ExclusionDao,
    private val campaigns: CampaignRepository,
    private val scoring: ScoringEngine,
) {
    private val json = Json { ignoreUnknownKeys = true }
    var clock: () -> Long = System::currentTimeMillis

    val proposedCounts: Flow<Map<Long, Int>> = companies.observeProposedCounts().map { rows ->
        rows.associate {
            it.campaignId to
                it.count
        }
    }

    fun cards(campaignId: Long): Flow<List<SwipeCard>> =
        combine(companies.observeProposed(campaignId), companies.observeScores(campaignId)) { rows, scores ->
            val bySiren = scores.associateBy { it.siren }
            rows.mapNotNull { row ->
                val score = bySiren[row.candidate.siren] ?: return@mapNotNull null
                SwipeCard(
                    row.company.asModel(),
                    row.candidate.establishment(),
                    row.candidate.distanceKm,
                    score.toModel(),
                )
            }
        }

    fun score(campaignId: Long, siren: String): Flow<CompanyScore?> =
        companies.observeScore(campaignId, siren).map { it?.toModel() }

    suspend fun estimate(campaignId: Long): ScoringEstimate = scoring.estimate(campaignId)

    /** Starts scoring in the background, after the user saw the cost estimate. */
    fun startScoring(campaignId: Long) {
        val request = OneTimeWorkRequestBuilder<ScoringWorker>()
            .setInputData(workDataOf(CompanySearchWorker.KEY_CAMPAIGN_ID to campaignId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(
            context,
        ).enqueueUniqueWork(ScoringWorker.uniqueName(campaignId), ExistingWorkPolicy.KEEP, request)
    }

    /** Checks the group rule before a right swipe; `null` means no conflict. */
    suspend fun groupConflict(siren: String): GroupConflict? {
        val company = companies.get(siren) ?: return null
        val mine = company.groupSirens.split(',').filter(String::isNotBlank).toSet() + siren
        return companies.selectedGroups().filter { it.siren != siren }.firstOrNull { other ->
            val theirs = other.groupSirens.split(',').filter(String::isNotBlank).toSet() + other.siren
            (mine intersect theirs).isNotEmpty()
        }?.let { GroupConflict(it.legalName) }
    }

    /**
     * Bulk "Postuler": every chosen company is selected and its letter written in the background.
     * Nothing is sent: letters wait in Candidatures for a read.
     */
    suspend fun applyAll(choices: Map<Long, List<String>>, declined: Map<Long, List<String>> = emptyMap()) {
        // Unchecked companies are turned down: they leave the list and teach the next ranking.
        declined.forEach { (campaignId, sirens) -> sirens.forEach { dismiss(campaignId, it, null) } }
        choices.forEach { (campaignId, sirens) ->
            sirens.forEach { select(campaignId, it) }
            val request = OneTimeWorkRequestBuilder<io.github.lefsurgith.target.core.data.work.LetterBatchWorker>()
                .setInputData(workDataOf(CompanySearchWorker.KEY_CAMPAIGN_ID to campaignId))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                io.github.lefsurgith.target.core.data.work.LetterBatchWorker.uniqueName(campaignId),
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            )
        }
    }

    /** Right swipe: a letter will be prepared. Never sends anything by itself. */
    suspend fun select(campaignId: Long, siren: String) =
        companies.setStatus(campaignId, siren, CandidateStatus.SELECTED, null, clock())

    suspend fun dismiss(campaignId: Long, siren: String, reason: DismissReason?) =
        companies.setStatus(campaignId, siren, CandidateStatus.DISMISSED, reason?.name, clock())

    /** Undo of the last swipe: the card comes back. */
    suspend fun undo(campaignId: Long, siren: String) =
        companies.setStatus(campaignId, siren, CandidateStatus.PROPOSED, null, null)

    /** "Exclure définitivement": never proposed again, in any campaign. */
    suspend fun excludeForever(campaignId: Long, siren: String) {
        exclusions.insert(
            ExclusionEntity(
                type = ExclusionType.COMPANY,
                value = siren,
                reason = ExclusionReason.USER,
                permanent = true,
                note = "Exclue depuis le tri",
                createdAt = clock(),
            ),
        )
        companies.setStatus(campaignId, siren, CandidateStatus.DISMISSED, null, clock())
    }

    fun suggestions(campaignId: Long): Flow<List<SwipeSuggestion>> =
        combine(companies.observeDismissals(campaignId), campaigns.campaign(campaignId)) { rows, campaign ->
            val excluded = campaign?.criteria?.exclusions.orEmpty().filter {
                it.type == ExclusionType.NAF
            }.map { it.value }.toSet()
            val bySector = rows.filter { it.reason == DismissReason.SECTOR.name && it.naf != null }
                .groupingBy { it.naf!! }.eachCount()
                .filter { (naf, count) -> count >= SUGGESTION_THRESHOLD && naf !in excluded }
                .map { (naf, count) -> SwipeSuggestion.ExcludeNaf(naf, count) }
            val tooFar = rows.count { it.reason == DismissReason.TOO_FAR.name }
            bySector + listOfNotNull(
                SwipeSuggestion.MoreWeightOnDistance(tooFar).takeIf {
                    tooFar >= SUGGESTION_THRESHOLD &&
                        (campaign?.weights?.distance ?: 0) < MAX_DISTANCE_WEIGHT
                },
            )
        }

    /** Applies an accepted suggestion. The campaign goes back to draft, as after any edit. */
    suspend fun apply(campaignId: Long, suggestion: SwipeSuggestion) {
        val campaign = campaigns.get(campaignId) ?: return
        val updated = when (suggestion) {
            is SwipeSuggestion.ExcludeNaf -> campaign.copy(
                criteria = campaign.criteria.copy(
                    exclusions = campaign.criteria.exclusions + CampaignExclusion(ExclusionType.NAF, suggestion.naf),
                ),
            )

            is SwipeSuggestion.MoreWeightOnDistance -> campaign.copy(
                weights = campaign.weights.copy(distance = minOf(campaign.weights.distance + 5, MAX_DISTANCE_WEIGHT)),
            )
        }
        campaigns.save(updated)
        // Already proposed companies of an excluded sector leave the swipe.
        if (suggestion is SwipeSuggestion.ExcludeNaf) {
            companies.observeProposed(campaignId).first()
                .filter { it.company.naf?.uppercase()?.startsWith(suggestion.naf.uppercase()) == true }
                .forEach {
                    companies.setStatus(
                        campaignId,
                        it.candidate.siren,
                        CandidateStatus.DISMISSED,
                        DismissReason.SECTOR.name,
                        clock(),
                    )
                }
        }
    }

    private fun CompanyScoreEntity.toModel() = CompanyScore(
        siren = siren,
        score = score,
        verdict = runCatching { ScoreVerdict.valueOf(verdict) }.getOrDefault(ScoreVerdict.REJECT),
        reasons = json.decodeFromString(ListSerializer(SourcedReason.serializer()), reasonsJson),
        redFlags = json.decodeFromString(ListSerializer(String.serializer()), redFlagsJson),
        targetService = targetService,
        reviewConfirmed = reviewConfirmed,
        reviewIssues = json.decodeFromString(ListSerializer(String.serializer()), reviewIssuesJson),
        model = model,
        reviewerModel = reviewerModel,
        scoredAtEpochMillis = scoredAt,
    )

    companion object {
        const val SUGGESTION_THRESHOLD = 3
        private const val MAX_DISTANCE_WEIGHT = 40
    }
}
