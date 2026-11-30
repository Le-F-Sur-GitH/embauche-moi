package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity
import io.github.lefsurgith.target.core.model.ExclusionType
import kotlinx.coroutines.flow.Flow

@Dao
interface ExclusionDao {

    @Query("SELECT * FROM exclusion ORDER BY created_at DESC")
    fun observeAll(): Flow<List<ExclusionEntity>>

    /**
     * Inserts or keeps the existing row. An exclusion is never downgraded: re-adding a value
     * that is already excluded (e.g. an opt-out) must not overwrite its reason or permanence.
     *
     * @return the new row id, or -1 when the exclusion already existed.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(exclusion: ExclusionEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM exclusion WHERE type = :type AND value = :value)")
    suspend fun exists(type: ExclusionType, value: String): Boolean

    /** Only non-permanent exclusions can be removed; opt-outs stay forever (spec 7.5 / 10). */
    @Query("DELETE FROM exclusion WHERE id = :id AND permanent = 0")
    suspend fun deleteRemovable(id: Long): Int
}
