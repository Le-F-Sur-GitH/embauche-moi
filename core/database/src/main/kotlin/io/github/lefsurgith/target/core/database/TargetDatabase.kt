package io.github.lefsurgith.target.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity

/**
 * Single encrypted database of the app (Room + SQLCipher).
 *
 * Schema changes require a new version, an exported schema in `schemas/` and a migration test.
 * Destructive migrations are forbidden: the application history backs the anti-duplicate rule.
 */
@Database(
    entities = [
        ExclusionEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TargetDatabase : RoomDatabase() {
    abstract fun exclusionDao(): ExclusionDao

    companion object {
        const val NAME = "target.db"
    }
}
