package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.database.dao.CampaignDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.entity.CampaignEntity
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignCriteria
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import io.github.lefsurgith.target.core.model.campaign.CampaignValidation
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.campaign.ScoreWeights
import io.github.lefsurgith.target.core.model.cv.CvParseState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.json.Json

sealed interface ReadyResult {
    data object Ready : ReadyResult

    data class Incomplete(val problems: List<String>) : ReadyResult
}

/** Campaigns (spec 2.3): a profile can run several, each with its own criteria and settings. */
@Singleton
class CampaignRepository @Inject constructor(private val dao: CampaignDao, private val cvDao: CvDao) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    var clock: () -> Long = System::currentTimeMillis

    val campaigns: Flow<List<Campaign>> = dao.observeActive().map { list -> list.map { it.toModel() } }

    fun campaign(id: Long): Flow<Campaign?> = dao.observe(id).map { it?.toModel() }

    suspend fun get(id: Long): Campaign? = dao.get(id)?.toModel()

    /** Creates a draft with the spec defaults (weights 3.3, threshold 70, sober tone, 6 months). */
    suspend fun create(name: String): Long {
        val now = clock()
        return dao.insert(
            Campaign(name = name.trim(), createdAtEpochMillis = now, updatedAtEpochMillis = now).toEntity(),
        )
    }

    /**
     * Saves the edits. Any change sends a ready campaign back to draft: it must be checked again
     * before a search uses it.
     */
    suspend fun save(campaign: Campaign) {
        val stored = requireNotNull(dao.get(campaign.id)) { "Unknown campaign ${campaign.id}" }.toModel()
        val changed =
            campaign.copy(status = stored.status, updatedAtEpochMillis = stored.updatedAtEpochMillis) != stored
        if (!changed) return
        val status = if (stored.status == CampaignStatus.READY) CampaignStatus.DRAFT else campaign.status
        dao.update(campaign.copy(status = status, updatedAtEpochMillis = clock()).toEntity())
    }

    suspend fun problems(campaign: Campaign): List<String> =
        CampaignValidation.problems(campaign, hasValidatedCv = hasValidatedCv(campaign.cvId))

    /** Marks the campaign ready only if nothing is missing. */
    suspend fun markReady(id: Long): ReadyResult {
        val campaign = requireNotNull(get(id)) { "Unknown campaign $id" }
        val problems = problems(campaign)
        if (problems.isNotEmpty()) return ReadyResult.Incomplete(problems)
        dao.setStatus(id, CampaignStatus.READY, clock())
        return ReadyResult.Ready
    }

    suspend fun archive(id: Long) = dao.setStatus(id, CampaignStatus.ARCHIVED, clock())

    suspend fun delete(id: Long) = dao.delete(id)

    private suspend fun hasValidatedCv(cvId: Long?): Boolean {
        val doc = if (cvId != null) {
            cvDao.getDocument(cvId)
        } else {
            cvDao.observeDocuments().first().firstOrNull { it.isDefault }
        }
        return doc?.parseState == CvParseState.VALIDATED
    }

    private fun CampaignEntity.toModel() = Campaign(
        id = id,
        name = name,
        status = status,
        criteria = json.decodeFromString(CampaignCriteria.serializer(), criteriaJson),
        weights = json.decodeFromString(ScoreWeights.serializer(), weightsJson),
        threshold = threshold,
        tones = json.decodeFromString(SetSerializer(LetterTone.serializer()), tonesJson),
        cvId = cvId,
        reapplyAfterMonths = reapplyAfterMonths,
        aiBudgetUsd = aiBudgetUsd,
        createdAtEpochMillis = createdAt,
        updatedAtEpochMillis = updatedAt,
    )

    private fun Campaign.toEntity() = CampaignEntity(
        id = id,
        name = name,
        status = status,
        criteriaJson = json.encodeToString(CampaignCriteria.serializer(), criteria),
        weightsJson = json.encodeToString(ScoreWeights.serializer(), weights),
        threshold = threshold,
        tonesJson = json.encodeToString(SetSerializer(LetterTone.serializer()), tones),
        cvId = cvId,
        reapplyAfterMonths = reapplyAfterMonths,
        aiBudgetUsd = aiBudgetUsd,
        createdAt = createdAtEpochMillis,
        updatedAt = updatedAtEpochMillis,
    )
}
