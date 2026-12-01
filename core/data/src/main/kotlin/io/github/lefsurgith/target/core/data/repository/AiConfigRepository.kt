package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.ProviderNotConfigured
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class ProviderStatus(val provider: AiProviderId, val configured: Boolean, val baseUrl: String?)

/** Settings facade for the AI section: keys, connection tests, model per task (spec 9.2). */
@Singleton
class AiConfigRepository @Inject constructor(
    private val secrets: SecretStore,
    private val settings: AiSettingsRepository,
    private val providers: LlmProviderFactory,
) {
    val providerStatuses: Flow<List<ProviderStatus>> =
        combine(secrets.observeStoredKeys(), settings.ollamaBaseUrl) { keys, ollamaUrl ->
            AiProviderId.entries.map { provider ->
                ProviderStatus(
                    provider = provider,
                    configured = if (provider.requiresApiKey) {
                        SecretKey.aiApiKey(provider) in keys
                    } else {
                        ollamaUrl !=
                            null
                    },
                    baseUrl = if (provider == AiProviderId.OLLAMA) ollamaUrl else provider.defaultBaseUrl,
                )
            }
        }

    val assignments: Flow<Map<LlmTask, TaskAssignment>> = settings.assignments

    /**
     * Tests [apiKey] (or the Ollama [baseUrl]) by listing models, without saving anything.
     * @return the available model ids.
     */
    suspend fun test(provider: AiProviderId, apiKey: String?, baseUrl: String?): Result<List<String>> = runCatching {
        providers.createWithKey(provider, apiKey?.trim(), baseUrl?.trim()?.trimEnd('/'))
    }.mapCatching { it.listModels().getOrThrow() }

    /** Saves only after a successful test (spec 7.1 applies the same rule to mail accounts). */
    suspend fun saveKey(provider: AiProviderId, apiKey: String) {
        secrets.put(SecretKey.aiApiKey(provider), apiKey)
    }

    suspend fun removeKey(provider: AiProviderId) {
        secrets.remove(SecretKey.aiApiKey(provider))
    }

    suspend fun setOllamaBaseUrl(url: String?) = settings.setOllamaBaseUrl(url)

    suspend fun availableModels(provider: AiProviderId): Result<List<String>> = try {
        providers.create(provider).listModels()
    } catch (e: ProviderNotConfigured) {
        Result.failure(e)
    }

    suspend fun setAssignment(assignment: TaskAssignment) = settings.setAssignment(assignment)

    suspend fun clearAssignment(task: LlmTask) = settings.clearAssignment(task)
}
