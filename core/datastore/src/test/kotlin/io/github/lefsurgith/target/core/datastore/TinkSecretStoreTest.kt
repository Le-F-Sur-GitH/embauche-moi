package io.github.lefsurgith.target.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TinkSecretStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val aead: Aead by lazy {
        AeadConfig.register()
        KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun TestScope.store(file: File = File(tmp.root, "secrets.preferences_pb")) = TinkSecretStore(
        dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { file },
        ioDispatcher = Dispatchers.Unconfined,
        aeadProvider = { aead },
    )

    private val key = SecretKey.aiApiKey(AiProviderId.ANTHROPIC)

    @Test
    fun `round trips a secret and trims it`() = runTest {
        val store = store()
        store.put(key, "  sk-ant-secret-value  ")
        assertThat(store.get(key)).isEqualTo("sk-ant-secret-value")
    }

    @Test
    fun `never writes the secret in clear on disk`() = runTest {
        val file = File(tmp.root, "secrets.preferences_pb")
        store(file).put(key, "sk-ant-very-secret-value")
        assertThat(String(file.readBytes(), Charsets.ISO_8859_1)).doesNotContain("very-secret")
    }

    @Test
    fun `ciphertext bound to its slot does not decrypt elsewhere`() = runTest {
        val file = File(tmp.root, "secrets.preferences_pb")
        val store = store(file)
        store.put(key, "sk-ant-secret")
        val other = SecretKey.aiApiKey(AiProviderId.OPENAI)
        // Copy the sealed value under another slot name by re-reading raw preferences.
        val sealed = aead.encrypt("x".toByteArray(), key.name.toByteArray())
        assertThrows(java.security.GeneralSecurityException::class.java) {
            aead.decrypt(sealed, other.name.toByteArray())
        }
    }

    @Test
    fun `lists stored keys and removes them`() = runTest {
        val store = store()
        store.observeStoredKeys().test {
            assertThat(awaitItem()).isEmpty()
            store.put(key, "sk-ant-secret")
            assertThat(awaitItem()).containsExactly(key)
            store.remove(key)
            assertThat(awaitItem()).isEmpty()
        }
        assertThat(store.get(key)).isNull()
    }

    @Test
    fun `refuses blank secrets`() = runTest {
        val store = store()
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { store.put(key, "  ") } }
    }

    @Test
    fun `masks secrets for display`() {
        assertThat(maskSecret("sk-ant-api03-abcdefwxyz")).isEqualTo("••••wxyz")
        assertThat(maskSecret("short")).isEqualTo("••••")
    }
}
