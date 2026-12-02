package io.github.lefsurgith.target.feature.letters

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.letter.LetterItem
import io.github.lefsurgith.target.core.data.letter.LettersRepository
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LettersUiState(
    val loading: Boolean = true,
    val items: List<LetterItem> = emptyList(),
    val folderChosen: Boolean = false,
    /** Company being processed ("campaignId:siren"). */
    val busy: String? = null,
    val message: String? = null,
    /** Letter open in the editor. */
    val editing: LetterEdit? = null,
)

data class LetterEdit(
    val campaignId: Long,
    val siren: String,
    val legalName: String,
    val tone: LetterTone,
    val body: String,
    val emailBody: String,
    val problems: List<String> = emptyList(),
    val saving: Boolean = false,
)

@HiltViewModel
class LettersViewModel @Inject constructor(private val repository: LettersRepository) : ViewModel() {

    private val local = MutableStateFlow(LettersUiState())

    val state: StateFlow<LettersUiState> = combine(local, repository.items, repository.folderRoot) { l, items, root ->
        l.copy(loading = false, items = items, folderChosen = root != null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LettersUiState())

    fun generate(item: LetterItem, tone: LetterTone) = run(item) {
        repository.generate(item.campaign.id, item.company.siren, tone) ?: "Lettre « ${tone.label} » prête."
    }

    fun export(item: LetterItem, tone: LetterTone) = run(item) {
        repository.export(item.campaign.id, item.company.siren, tone) ?: "Dossier créé pour ${item.company.legalName}."
    }

    fun briefing(item: LetterItem) = run(item) {
        repository.briefing(item.campaign.id, item.company.siren) ?: "Briefing prêt pour ${item.company.legalName}."
    }

    fun openEdit(item: LetterItem, letter: io.github.lefsurgith.target.core.model.letter.Letter) = local.update {
        it.copy(
            editing = LetterEdit(
                item.campaign.id,
                item.company.siren,
                item.company.legalName,
                letter.tone,
                letter.body,
                letter.emailBody,
                letter.blockReasons,
            ),
        )
    }

    fun changeEdit(body: String, emailBody: String) =
        local.update { s -> s.copy(editing = s.editing?.copy(body = body, emailBody = emailBody)) }

    fun closeEdit() = local.update { it.copy(editing = null) }

    /** Saves the edit; the checks run again and a refused edit stays open with its reasons. */
    fun saveEdit() {
        val e = local.value.editing ?: return
        local.update { it.copy(editing = e.copy(saving = true)) }
        viewModelScope.launch {
            val problems = repository.edit(e.campaignId, e.siren, e.tone, e.body.trim(), e.emailBody.trim())
            local.update {
                if (problems.isEmpty()) {
                    it.copy(editing = null, message = "Lettre enregistrée et prête à partir.")
                } else {
                    it.copy(editing = e.copy(problems = problems, saving = false))
                }
            }
        }
    }

    fun chooseFolder(uri: Uri) {
        viewModelScope.launch {
            repository.setFolderRoot(uri)
            local.update { it.copy(message = "Dossier enregistré.") }
        }
    }

    fun consumeMessage() = local.update { it.copy(message = null) }

    private fun run(item: LetterItem, block: suspend () -> String) {
        if (local.value.busy != null) return
        local.update { it.copy(busy = "${item.campaign.id}:${item.company.siren}") }
        viewModelScope.launch {
            val message = block()
            local.update { it.copy(busy = null, message = message) }
        }
    }
}
