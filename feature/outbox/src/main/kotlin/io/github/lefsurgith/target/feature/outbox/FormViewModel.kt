package io.github.lefsurgith.target.feature.outbox

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.mail.FormContext
import io.github.lefsurgith.target.core.data.mail.OutboxRepository
import io.github.lefsurgith.target.core.model.form.FormScript
import io.github.lefsurgith.target.feature.outbox.navigation.FormRoute
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FormUiState(
    val loading: Boolean = true,
    val context: FormContext? = null,
    val script: String? = null,
    val cv: File? = null,
    val done: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class FormViewModel @Inject constructor(savedState: SavedStateHandle, private val outbox: OutboxRepository) :
    ViewModel() {
    private val route = savedState.toRoute<FormRoute>()
    private val local = MutableStateFlow(FormUiState())
    val state: StateFlow<FormUiState> = local

    init {
        viewModelScope.launch {
            val ctx = outbox.formContext(route.campaignId, route.siren, route.tone)
            val script = ctx?.let { FormScript.build(outbox.formValues(it)) }
            local.update {
                it.copy(loading = false, context = ctx, script = script, cv = outbox.cvForUpload(route.campaignId))
            }
        }
    }

    /** The user sent the form themselves (spec 7.4). */
    fun markSubmitted() = viewModelScope.launch {
        val error = outbox.formSubmitted(route.campaignId, route.siren, route.tone)
        local.update {
            if (error ==
                null
            ) {
                it.copy(done = true, message = "Candidature par formulaire enregistrée.")
            } else {
                it.copy(message = error)
            }
        }
    }

    fun consumeMessage() = local.update { it.copy(message = null) }
}
