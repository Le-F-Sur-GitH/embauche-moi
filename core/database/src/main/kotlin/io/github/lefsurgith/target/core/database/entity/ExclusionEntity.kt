package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.lefsurgith.target.core.model.Exclusion
import io.github.lefsurgith.target.core.model.ExclusionReason
import io.github.lefsurgith.target.core.model.ExclusionType

@Entity(
    tableName = "exclusion",
    indices = [Index(value = ["type", "value"], unique = true)],
)
data class ExclusionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: ExclusionType,
    /** Normalized value (SIREN digits, NAF code, lowercase keyword...). */
    val value: String,
    val reason: ExclusionReason,
    val permanent: Boolean,
    val note: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

fun ExclusionEntity.asModel() = Exclusion(
    id = id,
    type = type,
    value = value,
    reason = reason,
    permanent = permanent,
    note = note,
    createdAtEpochMillis = createdAt,
)

fun Exclusion.asEntity() = ExclusionEntity(
    id = id,
    type = type,
    value = value,
    reason = reason,
    permanent = permanent,
    note = note,
    createdAt = createdAtEpochMillis,
)
