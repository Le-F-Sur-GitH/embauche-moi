package io.github.lefsurgith.target.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import io.github.lefsurgith.target.core.database.dao.AiCallLogDao
import io.github.lefsurgith.target.core.database.dao.CampaignDao
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.AiCallLogEntity
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.ApplicationHistoryEntity
import io.github.lefsurgith.target.core.database.entity.BriefingEntity
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CampaignEntity
import io.github.lefsurgith.target.core.database.entity.CompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.database.entity.CompanyPhoneEntity
import io.github.lefsurgith.target.core.database.entity.CompanyScoreEntity
import io.github.lefsurgith.target.core.database.entity.ContactEntity
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.MailAccountEntity
import io.github.lefsurgith.target.core.database.entity.ProfileEntity
import io.github.lefsurgith.target.core.database.entity.ReplyEntity
import io.github.lefsurgith.target.core.database.entity.SearchRunEntity

/**
 * Single encrypted database of the app (Room + SQLCipher).
 *
 * Schema changes require a new version, an exported schema in `schemas/` and a migration test.
 * Destructive migrations are forbidden: the application history backs the anti-duplicate rule.
 */
@Database(
    entities = [
        ExclusionEntity::class,
        ProfileEntity::class,
        CvDocumentEntity::class,
        CvParsedEntity::class,
        AiCallLogEntity::class,
        CampaignEntity::class,
        CompanyEntity::class,
        CampaignCompanyEntity::class,
        SearchRunEntity::class,
        ApplicationHistoryEntity::class,
        CompanyExcerptEntity::class,
        CompanyScoreEntity::class,
        LetterEntity::class,
        BriefingEntity::class,
        ContactEntity::class,
        MailAccountEntity::class,
        ApplicationEntity::class,
        ReplyEntity::class,
        CompanyPhoneEntity::class,
        io.github.lefsurgith.target.core.database.entity.HiringSignalEntity::class,
    ],
    version = 13,
    exportSchema = true,
    autoMigrations = [
        // v2: profile, CV documents, parsed CV, AI call log. New tables only.
        AutoMigration(from = 1, to = 2),
        // v3: campaigns. New table only.
        AutoMigration(from = 2, to = 3),
        // v4: companies, campaign results, search runs, application history. New tables only.
        AutoMigration(from = 3, to = 4),
        // v5: official site columns on company, company_excerpt table.
        AutoMigration(from = 4, to = 5),
        // v6: company_score, swipe columns, company groups, campaign AI budget.
        AutoMigration(from = 5, to = 6),
        // v7: letters and briefings.
        AutoMigration(from = 6, to = 7),
        // v8: contacts.
        AutoMigration(from = 7, to = 8),
        // v9: mail accounts and applications.
        AutoMigration(from = 8, to = 9),
        // v10: replies, published phone numbers, IMAP polling mark, interview prep.
        AutoMigration(from = 9, to = 10),
        // v11: hiring signals from France Travail and La bonne alternance.
        AutoMigration(from = 10, to = 11),
        // v12: pre-ranking of companies.
        AutoMigration(from = 11, to = 12),
        // v13: logo lookups.
        AutoMigration(from = 12, to = 13),
    ],
)
abstract class TargetDatabase : RoomDatabase() {
    abstract fun exclusionDao(): ExclusionDao

    abstract fun profileDao(): ProfileDao

    abstract fun cvDao(): CvDao

    abstract fun aiCallLogDao(): AiCallLogDao

    abstract fun campaignDao(): CampaignDao

    abstract fun companyDao(): CompanyDao

    abstract fun mailDao(): MailDao

    companion object {
        const val NAME = "target.db"
    }
}
