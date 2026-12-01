package io.github.lefsurgith.target.core.datastore

import io.github.lefsurgith.target.core.model.ai.AiProviderId
import kotlinx.coroutines.flow.Flow

/** Name of a stored secret. Values are never logged nor displayed back in full. */
@JvmInline
value class SecretKey(val name: String) {
    companion object {
        fun aiApiKey(provider: AiProviderId) = SecretKey("ai.${provider.name.lowercase()}")
    }
}

/** Encrypted storage for API keys and, later, mail passwords (spec 9.1, 10). */
interface SecretStore {
    suspend fun put(key: SecretKey, value: String)

    suspend fun get(key: SecretKey): String?

    suspend fun remove(key: SecretKey)

    /** Names of the secrets currently stored, to show "configured" states without decrypting. */
    fun observeStoredKeys(): Flow<Set<SecretKey>>

    suspend fun clear()
}

/** `sk-ant-...wxyz` -> `••••wxyz`. Safe to display. */
fun maskSecret(value: String): String = if (value.length <= 8) "••••" else "••••" + value.takeLast(4)
