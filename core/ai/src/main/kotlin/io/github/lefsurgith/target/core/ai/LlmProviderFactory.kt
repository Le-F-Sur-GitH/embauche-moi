package io.github.lefsurgith.target.core.ai

import io.github.lefsurgith.target.core.ai.provider.AnthropicProvider
import io.github.lefsurgith.target.core.ai.provider.GeminiProvider
import io.github.lefsurgith.target.core.ai.provider.OpenAiCompatibleProvider
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** Why a provider cannot be built. Shown to the user as is (French). */
class ProviderNotConfigured(val provider: AiProviderId, message: String) : Exception(message)

/** Builds providers from the user's stored keys and settings. */
interface LlmProviderFactory {
    /** @throws ProviderNotConfigured when the key or the address is missing. */
    suspend fun create(provider: AiProviderId): LlmProvider

    /** Builds a provider from a key typed in Settings, before it is saved (connection test). */
    fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String? = null): LlmProvider
}

@Singleton
class DefaultLlmProviderFactory @Inject constructor(
    private val secrets: SecretStore,
    private val settings: AiSettingsRepository,
    private val http: OkHttpClient,
    private val json: Json,
) : LlmProviderFactory {

    override suspend fun create(provider: AiProviderId): LlmProvider {
        val key = if (provider.requiresApiKey) {
            secrets.get(SecretKey.aiApiKey(provider))
                ?: throw ProviderNotConfigured(provider, "Aucune clé API enregistrée pour ${provider.displayName}.")
        } else {
            null
        }
        val baseUrl = if (provider == AiProviderId.OLLAMA) {
            settings.ollamaBaseUrl.first()
                ?: throw ProviderNotConfigured(provider, "Adresse du serveur Ollama non renseignée.")
        } else {
            null
        }
        return createWithKey(provider, key, baseUrl)
    }

    override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?): LlmProvider =
        when (provider) {
            AiProviderId.ANTHROPIC -> AnthropicProvider(apiKey = requireNotNull(apiKey), baseUrl = baseUrl)

            AiProviderId.GEMINI -> GeminiProvider(
                apiKey = requireNotNull(apiKey),
                baseUrl = baseUrl ?: requireNotNull(provider.defaultBaseUrl),
                http = http,
                json = json,
            )

            AiProviderId.OLLAMA -> OpenAiCompatibleProvider(
                provider = provider,
                baseUrl = requireNotNull(baseUrl) { "Ollama needs a base URL" }.trimEnd('/') + "/v1",
                apiKey = null,
                http = http,
                json = json,
            )

            else -> OpenAiCompatibleProvider(
                provider = provider,
                baseUrl = baseUrl ?: requireNotNull(provider.defaultBaseUrl),
                apiKey = requireNotNull(apiKey),
                http = http,
                json = json,
            )
        }
}
