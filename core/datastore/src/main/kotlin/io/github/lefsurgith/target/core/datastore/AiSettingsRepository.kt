package io.github.lefsurgith.target.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Non-secret AI preferences: which model runs which task, and the Ollama LAN address (spec 9.2). */
class AiSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    val assignments: Flow<Map<LlmTask, TaskAssignment>> = dataStore.data.map { prefs ->
        LlmTask.entries.mapNotNull { task ->
            prefs[task.prefKey()]?.let { raw -> decode(raw)?.takeIf { it.task == task }?.let { task to it } }
        }.toMap()
    }

    val ollamaBaseUrl: Flow<String?> = dataStore.data.map { it[OLLAMA_URL]?.takeIf(String::isNotBlank) }

    suspend fun assignment(task: LlmTask): TaskAssignment? = assignments.first()[task]

    suspend fun setAssignment(assignment: TaskAssignment) {
        require(assignment.model.isNotBlank()) { "A model is required" }
        dataStore.edit { it[assignment.task.prefKey()] = json.encodeToString(TaskAssignment.serializer(), assignment) }
    }

    suspend fun clearAssignment(task: LlmTask) {
        dataStore.edit { it.remove(task.prefKey()) }
    }

    suspend fun setOllamaBaseUrl(url: String?) {
        dataStore.edit { prefs ->
            val cleaned = url?.trim()?.trimEnd('/')
            if (cleaned.isNullOrEmpty()) prefs.remove(OLLAMA_URL) else prefs[OLLAMA_URL] = cleaned
        }
    }

    private fun decode(raw: String): TaskAssignment? = try {
        json.decodeFromString(TaskAssignment.serializer(), raw)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun LlmTask.prefKey() = stringPreferencesKey("assignment.$name")

    private companion object {
        val OLLAMA_URL = stringPreferencesKey("ollama.base_url")
    }
}
