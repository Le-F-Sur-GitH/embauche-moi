package io.github.lefsurgith.target.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import java.security.GeneralSecurityException
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [SecretStore] backed by DataStore, each value sealed with Tink AEAD (AES-256-GCM).
 *
 * The secret name is used as associated data, so a ciphertext copied into another slot does not
 * decrypt. The AEAD key is itself wrapped by an Android Keystore key (see `DataStoreModule`).
 * [aeadProvider] touches the Keystore and disk, so it is resolved lazily on [ioDispatcher].
 */
class TinkSecretStore(
    private val dataStore: DataStore<Preferences>,
    private val ioDispatcher: CoroutineDispatcher,
    private val aeadProvider: () -> Aead,
) : SecretStore {

    private val aeadLock = Mutex()
    private var aead: Aead? = null

    private suspend fun aead(): Aead = aeadLock.withLock {
        aead ?: withContext(ioDispatcher) { aeadProvider() }.also { aead = it }
    }

    override suspend fun put(key: SecretKey, value: String) {
        require(value.isNotBlank()) { "Refusing to store a blank secret" }
        val sealed = withContext(ioDispatcher) {
            aead().encrypt(value.trim().toByteArray(Charsets.UTF_8), key.associatedData())
        }
        dataStore.edit { it[key.prefKey()] = Base64.getEncoder().encodeToString(sealed) }
    }

    override suspend fun get(key: SecretKey): String? {
        val encoded = dataStore.data.first()[key.prefKey()] ?: return null
        return withContext(ioDispatcher) {
            try {
                aead().decrypt(Base64.getDecoder().decode(encoded), key.associatedData()).toString(Charsets.UTF_8)
            } catch (_: GeneralSecurityException) {
                null // Unreadable (key rotated or tampered): behave as "not configured".
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    override suspend fun remove(key: SecretKey) {
        dataStore.edit { it.remove(key.prefKey()) }
    }

    override fun observeStoredKeys(): Flow<Set<SecretKey>> = dataStore.data.map { prefs ->
        prefs.asMap().keys.map { it.name }.filter { it.startsWith(PREFIX) }
            .map { SecretKey(it.removePrefix(PREFIX)) }.toSet()
    }

    override suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith(PREFIX) }.forEach { prefs.remove(it) }
        }
    }

    private fun SecretKey.prefKey() = stringPreferencesKey(PREFIX + name)

    private fun SecretKey.associatedData() = name.toByteArray(Charsets.UTF_8)

    private companion object {
        const val PREFIX = "secret."
    }
}
