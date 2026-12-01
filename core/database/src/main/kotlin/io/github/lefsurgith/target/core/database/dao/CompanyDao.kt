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
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.database.entity.SearchRunEntity
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import kotlinx.coroutines.flow.Flow

data class CandidateWithCompany(
    @Embedded val candidate: CampaignCompanyEntity,
    @Relation(parentColumn = "siren", entityColumn = "siren")
    val company: CompanyEntity,
)

data class ReasonCount(val reasons: String, val count: Int)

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
            validated_site, updated_at)
        VALUES (:siren, :legalName, :displayName, :naf, :sizeBand, :legalForm, :isAssociation, :isPublic, :active,
            :creationDate, :headOfficeAddress, :commercialOptOut, NULL, NULL, NULL, :updatedAt)
        ON CONFLICT(siren) DO UPDATE SET legal_name = excluded.legal_name, display_name = excluded.display_name,
            naf = excluded.naf, size_band = excluded.size_band, legal_form = excluded.legal_form,
            is_association = excluded.is_association, is_public = excluded.is_public, active = excluded.active,
            creation_date = excluded.creation_date, head_office_address = excluded.head_office_address,
            commercial_opt_out = excluded.commercial_opt_out, updated_at = excluded.updated_at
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
        ORDER BY CASE WHEN distance_km IS NULL THEN 1 ELSE 0 END, distance_km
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

    // --- Official site and excerpts (L4) ---

    @Query(
        """
        SELECT c.* FROM campaign_company cc JOIN company c ON c.siren = cc.siren
        WHERE cc.campaign_id = :campaignId AND cc.status = 'KEPT' AND (c.site_checked_at IS NULL OR c.site_checked_at < :olderThan)
        """,
    )
    suspend fun keptNeedingSite(campaignId: Long, olderThan: Long): List<CompanyEntity>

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
}
