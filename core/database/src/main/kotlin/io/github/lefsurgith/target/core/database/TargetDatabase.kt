package io.github.lefsurgith.target.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import io.github.lefsurgith.target.core.database.dao.AiCallLogDao
import io.github.lefsurgith.target.core.database.dao.CampaignDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.AiCallLogEntity
import io.github.lefsurgith.target.core.database.entity.CampaignEntity
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity
import io.github.lefsurgith.target.core.database.entity.ProfileEntity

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
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [
        // v2 (L1): profile, CV documents, parsed CV, AI call log. New tables only.
        AutoMigration(from = 1, to = 2),
        // v3 (L2): campaigns. New table only.
        AutoMigration(from = 2, to = 3),
    ],
)
abstract class TargetDatabase : RoomDatabase() {
    abstract fun exclusionDao(): ExclusionDao

    abstract fun profileDao(): ProfileDao

    abstract fun cvDao(): CvDao

    abstract fun aiCallLogDao(): AiCallLogDao

    abstract fun campaignDao(): CampaignDao

    companion object {
        const val NAME = "target.db"
    }
}
