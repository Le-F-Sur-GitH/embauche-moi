package io.github.lefsurgith.target.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.SourceSettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SignalDialog { FRANCE_TRAVAIL, ALTERNANCE }

data class SignalSourcesState(
    val franceTravail: Boolean = false,
    val alternance: Boolean = false,
    val lastError: String? = null,
    val dialog: SignalDialog? = null,
    val first: String = "",
    val second: String = "",
    val testing: Boolean = false,
    val error: String? = null,
)

/** Keys of the hiring signal sources (spec 3.1): France Travail (offers, La Bonne Boîte), La bonne alternance. */
@HiltViewModel
class SignalSourcesViewModel @Inject constructor(private val sources: SourceSettingsRepository) : ViewModel() {
    private val local = MutableStateFlow(SignalSourcesState())

    val state: StateFlow<SignalSourcesState> = combine(
        local,
        sources.franceTravailConfigured,
        sources.alternanceConfigured,
        sources.signalError,
    ) { l, ft, lba, error -> l.copy(franceTravail = ft, alternance = lba, lastError = error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SignalSourcesState())

    fun open(dialog: SignalDialog) = local.update { it.copy(dialog = dialog, first = "", second = "", error = null) }

    fun change(first: String, second: String) = local.update { it.copy(first = first, second = second, error = null) }

    fun close() = local.update { it.copy(dialog = null, testing = false) }

    fun save() {
        val s = local.value
        local.update { it.copy(testing = true) }
        viewModelScope.launch {
            val ok = when (s.dialog) {
                SignalDialog.FRANCE_TRAVAIL -> sources.testAndSaveFranceTravail(s.first, s.second)
                SignalDialog.ALTERNANCE -> sources.saveAlternanceToken(s.first)
                null -> false
            }
            local.update {
                if (ok) {
                    it.copy(dialog = null, testing = false)
                } else {
                    it.copy(testing = false, error = "Identifiants refusés ou réseau indisponible.")
                }
            }
        }
    }

    fun remove(dialog: SignalDialog) = viewModelScope.launch {
        when (dialog) {
            SignalDialog.FRANCE_TRAVAIL -> sources.removeFranceTravail()
            SignalDialog.ALTERNANCE -> sources.removeAlternanceToken()
        }
    }
}

@Composable
internal fun SignalSourcesSection(modifier: Modifier = Modifier, viewModel: SignalSourcesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SourceRow(
            title = "France Travail (facultatif)",
            text = if (state.franceTravail) {
                "Identifiants enregistrés : offres en cours et La Bonne Boîte comptent dans le signal de recrutement."
            } else {
                "Identifiants gratuits sur francetravail.io (API Offres d'emploi et La Bonne Boîte). Sans eux, pas de signal."
            },
            configured = state.franceTravail,
            onConfigure = { viewModel.open(SignalDialog.FRANCE_TRAVAIL) },
            onRemove = { viewModel.remove(SignalDialog.FRANCE_TRAVAIL) },
        )
        SourceRow(
            title = "La bonne alternance (facultatif)",
            text = if (state.alternance) {
                "Jeton enregistré : recruteurs en alternance pris en compte pour les campagnes d'alternance."
            } else {
                "Jeton gratuit sur api.apprentissage.beta.gouv.fr. Sans jeton, cette source est désactivée."
            },
            configured = state.alternance,
            onConfigure = { viewModel.open(SignalDialog.ALTERNANCE) },
            onRemove = { viewModel.remove(SignalDialog.ALTERNANCE) },
        )
        state.lastError?.let {
            Text(
                "Dernier incident : $it",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    state.dialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = viewModel::close,
            title = { Text(if (dialog == SignalDialog.FRANCE_TRAVAIL) "France Travail" else "La bonne alternance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.first,
                        onValueChange = { viewModel.change(it, state.second) },
                        label = { Text(if (dialog == SignalDialog.FRANCE_TRAVAIL) "Identifiant client" else "Jeton") },
                        singleLine = true,
                        visualTransformation = if (dialog ==
                            SignalDialog.ALTERNANCE
                        ) {
                            PasswordVisualTransformation()
                        } else {
                            androidx.compose.ui.text.input.VisualTransformation.None
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (dialog == SignalDialog.FRANCE_TRAVAIL) {
                        OutlinedTextField(
                            value = state.second,
                            onValueChange = { viewModel.change(state.first, it) },
                            label = { Text("Clé secrète") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (state.testing) Text("Vérification…")
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::save, enabled = !state.testing && state.first.isNotBlank()) {
                    Text(if (dialog == SignalDialog.FRANCE_TRAVAIL) "Tester et enregistrer" else "Enregistrer")
                }
            },
            dismissButton = { TextButton(onClick = viewModel::close) { Text("Annuler") } },
        )
    }
}

@Composable
private fun SourceRow(
    title: String,
    text: String,
    configured: Boolean,
    onConfigure: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (configured) TextButton(onClick = onRemove) { Text("Retirer") }
        TextButton(onClick = onConfigure) { Text(if (configured) "Modifier" else "Configurer") }
    }
}
