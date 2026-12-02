package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.lefsurgith.target.core.database.entity.ApplicationHistoryEntity
import io.github.lefsurgith.target.core.database.entity.BriefingEntity
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.database.entity.CompanyScoreEntity
import io.github.lefsurgith.target.core.database.entity.ContactEntity
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.SearchRunEntity
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import kotlinx.coroutines.flow.Flow

data class CandidateWithCompany(
    @Embedded val candidate: CampaignCompanyEntity,
    @Relation(parentColumn = "siren", entityColumn = "siren")
    val company: CompanyEntity,
)

data class ReasonCount(val reasons: String, val count: Int)

data class CampaignCount(val campaignId: Long, val count: Int)

data class StatusCount(val status: String, val count: Int)

data class GroupRow(val siren: String, val legalName: String, val groupSirens: String)

data class DismissRow(val naf: String?, val reason: String)

@Dao
interface CompanyDao {

    /**
     * Inserts or refreshes register data while keeping what later lots learned (validated site,
     * BODACC check): those columns are written by their own queries.
     */
    @Query(
        """
        INSERT INTO company (siren, legal_name, display_name, naf, size_band, legal_form, is_association, is_public,
            active, creation_date, head_office_address, commercial_opt_out, collective_procedure_date, bodacc_checked_at,
            validated_site, group_sirens, updated_at)
        VALUES (:siren, :legalName, :displayName, :naf, :sizeBand, :legalForm, :isAssociation, :isPublic, :active,
            :creationDate, :headOfficeAddress, :commercialOptOut, NULL, NULL, NULL, :groupSirens, :updatedAt)
        ON CONFLICT(siren) DO UPDATE SET legal_name = excluded.legal_name, display_name = excluded.display_name,
            naf = excluded.naf, size_band = excluded.size_band, legal_form = excluded.legal_form,
            is_association = excluded.is_association, is_public = excluded.is_public, active = excluded.active,
            creation_date = excluded.creation_date, head_office_address = excluded.head_office_address,
            commercial_opt_out = excluded.commercial_opt_out, group_sirens = excluded.group_sirens,
            updated_at = excluded.updated_at
        """,
    )
    suspend fun upsertRegisterData(
        siren: String,
        legalName: String,
        displayName: String,
        naf: String?,
        sizeBand: String?,
        legalForm: String?,
        isAssociation: Boolean,
        isPublic: Boolean,
        active: Boolean,
        creationDate: String?,
        headOfficeAddress: String?,
        commercialOptOut: Boolean,
        groupSirens: String,
        updatedAt: Long,
    )

    @Query("SELECT * FROM company WHERE siren = :siren")
    suspend fun get(siren: String): CompanyEntity?

    @Query("UPDATE company SET collective_procedure_date = :date, bodacc_checked_at = :checkedAt WHERE siren = :siren")
    suspend fun setBodacc(siren: String, date: String?, checkedAt: Long)

    @Query("UPDATE company SET active = 0 WHERE siren = :siren")
    suspend fun markInactive(siren: String)

    /** A company already known for the campaign keeps its verdict history; the establishment is refreshed. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCandidate(candidate: CampaignCompanyEntity): Long

    @Query(
        """
        SELECT siren FROM campaign_company
        WHERE campaign_id = :campaignId AND status = 'FOUND'
        """,
    )
    suspend fun pendingSirens(campaignId: Long): List<String>

    @Query(
        """
        SELECT c.siren FROM campaign_company cc JOIN company c ON c.siren = cc.siren
        WHERE cc.campaign_id = :campaignId AND cc.status = 'FOUND' AND (c.bodacc_checked_at IS NULL OR c.bodacc_checked_at < :olderThan)
        """,
    )
    suspend fun sirensNeedingBodacc(campaignId: Long, olderThan: Long): List<String>

    @Query(
        """
        SELECT * FROM campaign_company WHERE campaign_id = :campaignId AND status = 'FOUND'
          AND (latitude IS NULL OR longitude IS NULL)
        """,
    )
    suspend fun candidatesWithoutCoordinates(campaignId: Long): List<CampaignCompanyEntity>

    @Query(
        "UPDATE campaign_company SET latitude = :lat, longitude = :lon WHERE campaign_id = :campaignId AND siren = :siren",
    )
    suspend fun setCoordinates(campaignId: Long, siren: String, lat: Double, lon: Double)

    @Transaction
    @Query("SELECT * FROM campaign_company WHERE campaign_id = :campaignId AND status = 'FOUND'")
    suspend fun pendingWithCompany(campaignId: Long): List<CandidateWithCompany>

    @Query(
        """
        UPDATE campaign_company SET status = :status, rejection_reasons = :reasons, distance_km = :distanceKm
        WHERE campaign_id = :campaignId AND siren = :siren
        """,
    )
    suspend fun setVerdict(
        campaignId: Long,
        siren: String,
        status: CandidateStatus,
        reasons: String,
        distanceKm: Double?,
    )

    @Transaction
    @Query(
        """
        SELECT * FROM campaign_company WHERE campaign_id = :campaignId AND status = 'KEPT'
        ORDER BY priority DESC, CASE WHEN distance_km IS NULL THEN 1 ELSE 0 END, distance_km
        """,
    )
    fun observeKept(campaignId: Long): Flow<List<CandidateWithCompany>>

    @Query(
        """
        SELECT rejection_reasons AS reasons, COUNT(*) AS count FROM campaign_company
        WHERE campaign_id = :campaignId AND status = 'REJECTED' GROUP BY rejection_reasons
        """,
    )
    fun observeRejectionCounts(campaignId: Long): Flow<List<ReasonCount>>

    /** A new search re-applies the hard filters to every company already found (criteria may have changed). */
    @Query(
        "UPDATE campaign_company SET status = 'FOUND', rejection_reasons = '' WHERE campaign_id = :campaignId AND status IN ('KEPT', 'REJECTED')",
    )
    suspend fun resetVerdicts(campaignId: Long)

    @Query("SELECT COUNT(*) FROM campaign_company WHERE campaign_id = :campaignId")
    suspend fun countCandidates(campaignId: Long): Int

    @Query("SELECT COUNT(*) FROM campaign_company WHERE campaign_id = :campaignId AND status = :status")
    suspend fun countByStatus(campaignId: Long, status: CandidateStatus): Int

    // --- Official site and excerpts ---

    @Query(
        """
        SELECT c.* FROM campaign_company cc JOIN company c ON c.siren = cc.siren
        WHERE cc.campaign_id = :campaignId AND cc.status = 'KEPT' AND (c.site_checked_at IS NULL OR c.site_checked_at < :olderThan)
        ORDER BY cc.priority DESC LIMIT :limit
        """,
    )
    suspend fun keptNeedingSite(campaignId: Long, olderThan: Long, limit: Int = Int.MAX_VALUE): List<CompanyEntity>

    @Query(
        """
        UPDATE company SET validated_site = :site, site_status = :status, site_evidence_url = :evidenceUrl,
            site_checked_at = :checkedAt WHERE siren = :siren
        """,
    )
    suspend fun setSite(siren: String, site: String?, status: String, evidenceUrl: String?, checkedAt: Long)

    @Query("DELETE FROM company_excerpt WHERE siren = :siren")
    suspend fun deleteExcerpts(siren: String)

    @Insert
    suspend fun insertExcerpts(excerpts: List<CompanyExcerptEntity>)

    /** Excerpts are replaced as a whole: they always describe one crawl of the validated site. */
    @Transaction
    suspend fun replaceExcerpts(siren: String, excerpts: List<CompanyExcerptEntity>) {
        deleteExcerpts(siren)
        if (excerpts.isNotEmpty()) insertExcerpts(excerpts)
    }

    @Query("SELECT * FROM company_excerpt WHERE siren = :siren ORDER BY id")
    fun observeExcerpts(siren: String): Flow<List<CompanyExcerptEntity>>

    @Query("SELECT * FROM company WHERE siren = :siren")
    fun observeCompany(siren: String): Flow<CompanyEntity?>

    @Query("SELECT * FROM campaign_company WHERE campaign_id = :campaignId AND siren = :siren")
    fun observeCandidate(campaignId: Long, siren: String): Flow<CampaignCompanyEntity?>

    // --- Scoring and swipe ---

    @Transaction
    @Query(
        "SELECT * FROM campaign_company WHERE campaign_id = :campaignId AND status = 'KEPT' ORDER BY priority DESC, siren",
    )
    suspend fun keptWithCompany(campaignId: Long): List<CandidateWithCompany>

    @Query("UPDATE campaign_company SET priority = :priority WHERE campaign_id = :campaignId AND siren = :siren")
    suspend fun setPriority(campaignId: Long, siren: String, priority: Int)

    @Query("SELECT COUNT(*) FROM hiring_signal WHERE siren = :siren AND observed_at >= :since")
    suspend fun signalCount(siren: String, since: Long): Int

    @Upsert
    suspend fun upsertScore(score: CompanyScoreEntity)

    @Query("SELECT * FROM company_score WHERE campaign_id = :campaignId AND siren = :siren")
    suspend fun getScore(campaignId: Long, siren: String): CompanyScoreEntity?

    @Query("SELECT * FROM company_score WHERE campaign_id = :campaignId AND siren = :siren")
    fun observeScore(campaignId: Long, siren: String): Flow<CompanyScoreEntity?>

    @Query(
        """
        UPDATE campaign_company SET status = :status, swipe_reason = :swipeReason, swiped_at = :swipedAt
        WHERE campaign_id = :campaignId AND siren = :siren
        """,
    )
    suspend fun setStatus(
        campaignId: Long,
        siren: String,
        status: CandidateStatus,
        swipeReason: String?,
        swipedAt: Long?,
    )

    /**
     * Companies whose scoring failed on a provider error (retired model, no credit...) go back to the
     * queue: such a failure says nothing about the company. Unusable answers stay judged. Returns how many were requeued.
     */
    @Transaction
    suspend fun requeueFailedScores(campaignId: Long): Int {
        val sirens = failedScoreSirens(campaignId)
        sirens.forEach {
            setStatus(campaignId, it, CandidateStatus.KEPT, null, null)
            deleteScore(campaignId, it)
        }
        return sirens.size
    }

    @Query(
        """
        SELECT s.siren FROM company_score s JOIN campaign_company cc ON cc.campaign_id = s.campaign_id AND cc.siren = s.siren
        WHERE s.campaign_id = :campaignId AND cc.status = 'SCORED' AND s.review_issues_json LIKE '%Notation impossible%' AND s.review_issues_json NOT LIKE '%inexploitable%'
        """,
    )
    suspend fun failedScoreSirens(campaignId: Long): List<String>

    @Query("DELETE FROM company_score WHERE campaign_id = :campaignId AND siren = :siren")
    suspend fun deleteScore(campaignId: Long, siren: String)

    /** Proposed companies, best score first. */
    @Transaction
    @Query(
        """
        SELECT cc.* FROM campaign_company cc JOIN company_score s ON s.campaign_id = cc.campaign_id AND s.siren = cc.siren
        WHERE cc.campaign_id = :campaignId AND cc.status = 'PROPOSED' ORDER BY s.score DESC, cc.siren
        """,
    )
    fun observeProposed(campaignId: Long): Flow<List<CandidateWithCompany>>

    /** Companies the AI scored but did not propose, best score first. */
    @Transaction
    @Query(
        """
        SELECT cc.* FROM campaign_company cc JOIN company_score s ON s.campaign_id = cc.campaign_id AND s.siren = cc.siren
        WHERE cc.campaign_id = :campaignId AND cc.status = 'SCORED' ORDER BY s.score DESC, cc.siren
        """,
    )
    fun observeScoredOut(campaignId: Long): Flow<List<CandidateWithCompany>>

    @Query("SELECT * FROM company_score WHERE campaign_id = :campaignId")
    fun observeScores(campaignId: Long): Flow<List<CompanyScoreEntity>>

    @Query(
        "SELECT campaign_id AS campaignId, COUNT(*) AS count FROM campaign_company WHERE status = 'PROPOSED' GROUP BY campaign_id",
    )
    fun observeProposedCounts(): Flow<List<CampaignCount>>

    @Query("SELECT status, COUNT(*) AS count FROM campaign_company WHERE campaign_id = :campaignId GROUP BY status")
    fun observeStatusCounts(campaignId: Long): Flow<List<StatusCount>>

    @Query(
        """
        SELECT c.siren, c.legal_name AS legalName, c.group_sirens AS groupSirens FROM campaign_company cc
        JOIN company c ON c.siren = cc.siren WHERE cc.status = 'SELECTED'
        """,
    )
    suspend fun selectedGroups(): List<GroupRow>

    @Query(
        """
        SELECT c.naf AS naf, cc.swipe_reason AS reason FROM campaign_company cc JOIN company c ON c.siren = cc.siren
        WHERE cc.campaign_id = :campaignId AND cc.status = 'DISMISSED' AND cc.swipe_reason IS NOT NULL
        """,
    )
    fun observeDismissals(campaignId: Long): Flow<List<DismissRow>>

    /** Every company the user turned down, in any search: what the ranking learns from. */
    @Query(
        """
        SELECT c.naf AS naf, COALESCE(cc.swipe_reason, 'OTHER') AS reason FROM campaign_company cc
        JOIN company c ON c.siren = cc.siren WHERE cc.status = 'DISMISSED'
        """,
    )
    suspend fun allDismissals(): List<DismissRow>

    /** Activities of the companies that answered with interest or an interview. */
    @Query(
        """
        SELECT c.naf FROM reply r JOIN application a ON a.id = r.application_id JOIN company c ON c.siren = a.siren
        WHERE r.classification IN ('POSITIVE', 'INTERVIEW') AND c.naf IS NOT NULL
        """,
    )
    suspend fun welcomingNafs(): List<String>

    // --- Letters ---

    @Upsert
    suspend fun upsertLetter(letter: LetterEntity)

    @Query("SELECT * FROM letter WHERE campaign_id = :campaignId AND siren = :siren ORDER BY generated_at DESC")
    fun observeLetters(campaignId: Long, siren: String): Flow<List<LetterEntity>>

    @Query("SELECT * FROM letter WHERE campaign_id = :campaignId AND siren = :siren AND tone = :tone")
    suspend fun getLetter(campaignId: Long, siren: String, tone: String): LetterEntity?

    @Query("UPDATE letter SET folder_uri = :folderUri WHERE campaign_id = :campaignId AND siren = :siren")
    suspend fun setFolder(campaignId: Long, siren: String, folderUri: String)

    /** Selected companies of every campaign, for the Letters tab. */
    @Transaction
    @Query("SELECT * FROM campaign_company WHERE status = 'SELECTED' ORDER BY swiped_at DESC")
    fun observeSelected(): Flow<List<CandidateWithCompany>>

    @Query("SELECT * FROM letter")
    fun observeAllLetters(): Flow<List<LetterEntity>>

    @Query("SELECT legal_name FROM company WHERE siren != :siren")
    suspend fun otherLegalNames(siren: String): List<String>

    @Upsert
    suspend fun upsertBriefing(briefing: BriefingEntity)

    @Query("SELECT * FROM briefing WHERE campaign_id = :campaignId AND siren = :siren")
    suspend fun getBriefing(campaignId: Long, siren: String): BriefingEntity?

    @Query("SELECT * FROM briefing")
    fun observeBriefings(): Flow<List<BriefingEntity>>

    // --- Contacts ---

    @Query("DELETE FROM contact WHERE siren = :siren")
    suspend fun deleteContacts(siren: String)

    @Insert
    suspend fun insertContacts(contacts: List<ContactEntity>)

    @Transaction
    suspend fun replaceContacts(siren: String, contacts: List<ContactEntity>) {
        deleteContacts(siren)
        if (contacts.isNotEmpty()) insertContacts(contacts)
    }

    /** Best first: level A before B, C, D. */
    @Query("SELECT * FROM contact WHERE siren = :siren ORDER BY level, id")
    suspend fun contacts(siren: String): List<ContactEntity>

    @Query("SELECT * FROM contact ORDER BY level, id")
    fun observeAllContacts(): Flow<List<ContactEntity>>

    // --- Search run ---

    @Query("SELECT * FROM search_run WHERE campaign_id = :campaignId")
    suspend fun getRun(campaignId: Long): SearchRunEntity?

    @Query("SELECT * FROM search_run WHERE campaign_id = :campaignId")
    fun observeRun(campaignId: Long): Flow<SearchRunEntity?>

    @Query("SELECT * FROM search_run")
    fun observeRuns(): Flow<List<SearchRunEntity>>

    @Upsert
    suspend fun upsertRun(run: SearchRunEntity)

    // --- Anti-duplicate history ---

    @Query("SELECT siren FROM application_history WHERE last_applied_at >= :since")
    suspend fun appliedSince(since: Long): List<String>

    @Upsert
    suspend fun recordApplication(entry: ApplicationHistoryEntity)

    @androidx.room.Upsert
    suspend fun upsertSignals(signals: List<io.github.lefsurgith.target.core.database.entity.HiringSignalEntity>)

    @Query("SELECT * FROM hiring_signal WHERE siren = :siren AND observed_at >= :since ORDER BY observed_at DESC")
    suspend fun signals(
        siren: String,
        since: Long,
    ): List<io.github.lefsurgith.target.core.database.entity.HiringSignalEntity>

    @Query("DELETE FROM hiring_signal WHERE observed_at < :before")
    suspend fun purgeSignals(before: Long)

    /** Companies with a validated site whose logo was never looked for. */
    @Query(
        """
        SELECT * FROM company WHERE validated_site IS NOT NULL AND site_status LIKE 'VALIDATED%'
        AND logo_checked_at IS NULL LIMIT :limit
        """,
    )
    suspend fun companiesNeedingLogo(limit: Int): List<CompanyEntity>

    /** Every company not looked up yet, with or without a validated site: Wikidata needs only the SIREN. */
    @Query("SELECT * FROM company WHERE logo_checked_at IS NULL LIMIT :limit")
    suspend fun companiesWithoutLogoCheck(limit: Int): List<CompanyEntity>

    @Query("UPDATE company SET logo_checked_at = :at WHERE siren = :siren")
    suspend fun setLogoChecked(siren: String, at: Long)
}
