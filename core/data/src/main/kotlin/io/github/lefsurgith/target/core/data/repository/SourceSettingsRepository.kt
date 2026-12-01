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
    private val franceTravail: io.github.lefsurgith.target.core.network.signal.FranceTravailClient,
    signals: io.github.lefsurgith.target.core.data.search.SignalCollector,
) {
    private val ftId = io.github.lefsurgith.target.core.data.search.SignalCollector.SECRET_FT_ID
    private val ftSecret = io.github.lefsurgith.target.core.data.search.SignalCollector.SECRET_FT_SECRET
    private val lba = io.github.lefsurgith.target.core.data.search.SignalCollector.SECRET_LBA

    val franceTravailConfigured: Flow<Boolean> = secrets.observeStoredKeys().map { ftId in it && ftSecret in it }
    val alternanceConfigured: Flow<Boolean> = secrets.observeStoredKeys().map { lba in it }

    /** Last failure of a hiring signal source, if any. */
    val signalError = signals.lastError

    /** Saved only if francetravail.io issues a token for them. */
    suspend fun testAndSaveFranceTravail(clientId: String, clientSecret: String): Boolean {
        val creds = io.github.lefsurgith.target.core.network.signal.FranceTravailCredentials(
            clientId.trim(),
            clientSecret.trim(),
        )
        if (creds.clientId.isEmpty() || creds.clientSecret.isEmpty()) return false
        franceTravail.forgetTokens()
        if (!franceTravail.test(creds)) return false
        secrets.put(ftId, creds.clientId)
        secrets.put(ftSecret, creds.clientSecret)
        return true
    }

    suspend fun removeFranceTravail() {
        secrets.remove(ftId)
        secrets.remove(ftSecret)
        franceTravail.forgetTokens()
    }

    /** No public test endpoint is documented: the token is checked at the first search (errors shown here). */
    suspend fun saveAlternanceToken(token: String): Boolean {
        val t = token.trim()
        if (t.length < MIN_TOKEN) return false
        secrets.put(lba, t)
        return true
    }

    suspend fun removeAlternanceToken() = secrets.remove(lba)

    private companion object {
        const val MIN_TOKEN = 16
    }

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
