package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.asEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.model.profile.Profile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class ProfileRepository @Inject constructor(private val dao: ProfileDao) {
    val profile: Flow<Profile> = dao.observe().map { it?.asModel() ?: Profile() }

    suspend fun save(profile: Profile) {
        dao.upsert(profile.asEntity(updatedAt = System.currentTimeMillis()))
    }
}
