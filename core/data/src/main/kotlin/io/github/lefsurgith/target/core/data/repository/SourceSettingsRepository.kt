package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.data.search.CompanySearchEngine
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.network.source.SireneClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Keys of optional data sources (spec 3.1). For now: the INSEE Sirene API. */
@Singleton
class SourceSettingsRepository @Inject constructor(
    private val secrets: SecretStore,
    private val sirene: SireneClient,
) {
    val inseeConfigured: Flow<Boolean> = secrets.observeStoredKeys().map { CompanySearchEngine.SECRET_INSEE in it }

    /** Saves the key only if INSEE accepts it. */
    suspend fun testAndSaveInseeKey(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.isEmpty() || !sirene.testKey(trimmed)) return false
        secrets.put(CompanySearchEngine.SECRET_INSEE, trimmed)
        return true
    }

    suspend fun removeInseeKey() = secrets.remove(CompanySearchEngine.SECRET_INSEE)
}
