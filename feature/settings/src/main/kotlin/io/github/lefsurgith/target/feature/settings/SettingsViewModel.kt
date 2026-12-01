package io.github.lefsurgith.target.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.contact.ContactSettingsRepository
import io.github.lefsurgith.target.core.data.repository.AiConfigRepository
import io.github.lefsurgith.target.core.data.repository.ProviderStatus
import io.github.lefsurgith.target.core.data.repository.SourceSettingsRepository
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.ModelRef
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KeyDialogState(
    val provider: AiProviderId,
    /** API key, or the server address for Ollama. Never pre-filled with the stored key. */
    val input: String = "",
    val testing: Boolean = false,
    val error: String? = null,
)

data class AssignmentDialogState(
    val task: LlmTask,
    val provider: AiProviderId?,
    val model: String,
    val fallbackProvider: AiProviderId?,
    val fallbackModel: String,
    val models: Map<AiProviderId, List<String>> = emptyMap(),
    val loadingModels: Boolean = false,
) {
    val canSave: Boolean
        get() = provider != null && model.isNotBlank() && (fallbackProvider == null || fallbackModel.isNotBlank())
}

/** Dialog for the optional INSEE Sirene key. */
data class InseeDialogState(val input: String = "", val testing: Boolean = false, val error: String? = null)

data class SettingsUiState(
    val loading: Boolean = true,
    val inseeConfigured: Boolean = false,
    val allowDeducedEmails: Boolean = false,
    val inseeDialog: InseeDialogState? = null,
    val providers: List<ProviderStatus> = emptyList(),
    val assignments: Map<LlmTask, TaskAssignment> = emptyMap(),
    val keyDialog: KeyDialogState? = null,
    val assignmentDialog: AssignmentDialogState? = null,
    val message: String? = null,
) {
    val configuredProviders: List<AiProviderId> get() = providers.filter { it.configured }.map { it.provider }

    /** Spec 9.2: the reviewer must be able to differ from the scorer. Same model = no real second opinion. */
    val reviewerSameAsScorer: Boolean
        get() {
            val scorer = assignments[LlmTask.SCORING] ?: return false
            val reviewer = assignments[LlmTask.SCORING_REVIEW] ?: return false
            return scorer.provider == reviewer.provider && scorer.model == reviewer.model
        }
}

/** User actions of the settings screen: the screen depends on this interface, not on the ViewModel. */
interface SettingsActions {
    fun openKeyDialog(provider: AiProviderId)

    fun changeKeyInput(value: String)

    fun dismissKeyDialog()

    fun testAndSaveKey()

    fun removeProvider(provider: AiProviderId)

    fun openAssignment(task: LlmTask)

    fun editAssignment(change: (AssignmentDialogState) -> AssignmentDialogState)

    fun saveAssignment()

    fun clearAssignment(task: LlmTask)

    fun dismissAssignment()

    fun consumeMessage()

    fun openInseeDialog()

    fun changeInseeInput(value: String)

    fun dismissInseeDialog()

    fun testAndSaveInsee()

    fun removeInsee()

    fun setAllowDeducedEmails(value: Boolean)
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: AiConfigRepository,
    private val sources: SourceSettingsRepository,
    private val contacts: ContactSettingsRepository,
) : ViewModel(),
    SettingsActions {

    private val local = MutableStateFlow(SettingsUiState())

    val state: StateFlow<SettingsUiState> =
        combine(
            combine(local, sources.inseeConfigured, contacts.allowDeduced) { l, insee, deduced ->
                l.copy(inseeConfigured = insee, allowDeducedEmails = deduced)
            },
            repository.providerStatuses,
            repository.assignments,
        ) { l, providers, assignments ->
            l.copy(loading = false, providers = providers, assignments = assignments)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    override fun openKeyDialog(provider: AiProviderId) {
        val prefill = if (provider == AiProviderId.OLLAMA) {
            state.value.providers.firstOrNull { it.provider == provider }?.baseUrl.orEmpty()
        } else {
            ""
        }
        local.update { it.copy(keyDialog = KeyDialogState(provider, input = prefill)) }
    }

    override fun changeKeyInput(value: String) = local.update { s ->
        s.copy(keyDialog = s.keyDialog?.copy(input = value, error = null))
    }

    override fun dismissKeyDialog() = local.update { it.copy(keyDialog = null) }

    /** Tests the key (lists models) and saves it only if the provider accepted it. */
    override fun testAndSaveKey() {
        val dialog = local.value.keyDialog ?: return
        val input = dialog.input.trim()
        if (input.isEmpty()) return
        local.update { it.copy(keyDialog = dialog.copy(testing = true, error = null)) }
        viewModelScope.launch {
            val isOllama = dialog.provider == AiProviderId.OLLAMA
            val result = repository.test(
                provider = dialog.provider,
                apiKey = if (isOllama) null else input,
                baseUrl = if (isOllama) input else null,
            )
            result.onSuccess { models ->
                if (isOllama) repository.setOllamaBaseUrl(input) else repository.saveKey(dialog.provider, input)
                local.update {
                    it.copy(
                        keyDialog = null,
                        message = "${dialog.provider.displayName} connecté : ${models.size} modèle(s) disponible(s).",
                    )
                }
            }.onFailure {
                local.update { s ->
                    s.copy(
                        keyDialog = s.keyDialog?.copy(
                            testing = false,
                            error = if (isOllama) {
                                "Serveur injoignable. Vérifiez l'adresse (ex. http://192.168.1.20:11434) et le réseau."
                            } else {
                                "Connexion refusée. Vérifiez la clé et votre connexion."
                            },
                        ),
                    )
                }
            }
        }
    }

    override fun removeProvider(provider: AiProviderId) {
        viewModelScope.launch {
            if (provider == AiProviderId.OLLAMA) repository.setOllamaBaseUrl(null) else repository.removeKey(provider)
            local.update { it.copy(message = "${provider.displayName} retiré.") }
        }
    }

    override fun openAssignment(task: LlmTask) {
        val current = state.value.assignments[task]
        val configured = state.value.configuredProviders
        val dialog = AssignmentDialogState(
            task = task,
            provider = current?.provider ?: configured.firstOrNull(),
            model = current?.model.orEmpty(),
            fallbackProvider = current?.fallback?.provider,
            fallbackModel = current?.fallback?.model.orEmpty(),
        )
        local.update { it.copy(assignmentDialog = dialog) }
        dialog.provider?.let(::loadModels)
        dialog.fallbackProvider?.let(::loadModels)
    }

    override fun editAssignment(change: (AssignmentDialogState) -> AssignmentDialogState) {
        val before = local.value.assignmentDialog ?: return
        val after = change(before)
        local.update { it.copy(assignmentDialog = after) }
        if (after.provider != before.provider) after.provider?.let(::loadModels)
        if (after.fallbackProvider != before.fallbackProvider) after.fallbackProvider?.let(::loadModels)
    }

    private fun loadModels(provider: AiProviderId) {
        if (local.value.assignmentDialog?.models?.containsKey(provider) == true) return
        viewModelScope.launch {
            local.update { s -> s.copy(assignmentDialog = s.assignmentDialog?.copy(loadingModels = true)) }
            // Unreachable provider: the model can still be typed by hand.
            val models = repository.availableModels(provider).getOrDefault(emptyList())
            local.update { s ->
                s.copy(
                    assignmentDialog = s.assignmentDialog?.copy(
                        loadingModels = false,
                        models = s.assignmentDialog.models + (provider to models),
                    ),
                )
            }
        }
    }

    override fun saveAssignment() {
        val dialog = local.value.assignmentDialog ?: return
        if (!dialog.canSave) return
        viewModelScope.launch {
            repository.setAssignment(
                TaskAssignment(
                    task = dialog.task,
                    provider = requireNotNull(dialog.provider),
                    model = dialog.model.trim(),
                    fallback = dialog.fallbackProvider?.let { ModelRef(it, dialog.fallbackModel.trim()) },
                ),
            )
            local.update { it.copy(assignmentDialog = null) }
        }
    }

    override fun clearAssignment(task: LlmTask) {
        viewModelScope.launch {
            repository.clearAssignment(task)
            local.update { it.copy(assignmentDialog = null) }
        }
    }

    override fun dismissAssignment() = local.update { it.copy(assignmentDialog = null) }

    override fun consumeMessage() = local.update { it.copy(message = null) }

    override fun openInseeDialog() = local.update { it.copy(inseeDialog = InseeDialogState()) }

    override fun changeInseeInput(value: String) =
        local.update { s -> s.copy(inseeDialog = s.inseeDialog?.copy(input = value, error = null)) }

    override fun dismissInseeDialog() = local.update { it.copy(inseeDialog = null) }

    override fun testAndSaveInsee() {
        val dialog = local.value.inseeDialog ?: return
        if (dialog.input.isBlank()) return
        local.update { it.copy(inseeDialog = dialog.copy(testing = true)) }
        viewModelScope.launch {
            if (sources.testAndSaveInseeKey(dialog.input)) {
                local.update { it.copy(inseeDialog = null, message = "Clé INSEE enregistrée.") }
            } else {
                local.update { s ->
                    s.copy(
                        inseeDialog = s.inseeDialog?.copy(
                            testing = false,
                            error = "Clé refusée par l'INSEE ou réseau indisponible.",
                        ),
                    )
                }
            }
        }
    }

    override fun removeInsee() {
        viewModelScope.launch {
            sources.removeInseeKey()
            local.update { it.copy(message = "Clé INSEE retirée.") }
        }
    }

    override fun setAllowDeducedEmails(value: Boolean) {
        viewModelScope.launch { contacts.setAllowDeduced(value) }
    }
}
