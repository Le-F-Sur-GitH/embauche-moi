package io.github.lefsurgith.target.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.ProviderStatus
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask

@Composable
internal fun SettingsEntry(modifier: Modifier = Modifier, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions: SettingsActions = viewModel
    SettingsScreen(state = state, actions = actions, modifier = modifier)
}

@Composable
internal fun SettingsScreen(state: SettingsUiState, actions: SettingsActions, modifier: Modifier = Modifier) {
    if (state.loading) {
        LoadingState("Chargement des paramètres", modifier)
        return
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            actions.consumeMessage()
        }
    }
    Box(modifier.fillMaxSize()) {
        // Models are chosen automatically: their per-task choice is for the curious only.
        var advanced by rememberSaveable { mutableStateOf(false) }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Heading("Fournisseurs d'IA") }
            item {
                Text(
                    "Tes clés sont chiffrées sur ce téléphone et envoyées uniquement au fournisseur concerné. " +
                        "Une clé n'est enregistrée qu'après un test de connexion réussi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.providers, key = { it.provider }) { status ->
                ProviderRow(
                    status = status,
                    onConfigure = { actions.openKeyDialog(status.provider) },
                    onRemove = { actions.removeProvider(status.provider) },
                )
            }

            item { Heading("Sources de données") }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("INSEE Sirene (facultatif)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (state.inseeConfigured) {
                                "Clé enregistrée : l'état de chaque entreprise est revérifié au répertoire Sirene."
                            } else {
                                "Clé gratuite sur portail-api.insee.fr. Sans clé, l'API Recherche d'entreprises suffit."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.inseeConfigured) TextButton(onClick = actions::removeInsee) { Text("Retirer") }
                    TextButton(onClick = actions::openInseeDialog) {
                        Text(if (state.inseeConfigured) "Modifier" else "Configurer")
                    }
                }
            }
            item { SignalSourcesSection() }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Adresses déduites (niveau C)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Proposer rh@, recrutement@... sur le domaine du site " +
                                "quand aucune adresse n'est publiée. " +
                                "Désactivé par défaut.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.allowDeducedEmails, onCheckedChange = actions::setAllowDeducedEmails)
                }
            }

            item {
                TextButton(onClick = { advanced = !advanced }) {
                    Text(if (advanced) "Masquer les réglages avancés" else "Réglages avancés : modèle d'IA par tâche")
                }
            }
            if (advanced) {
                item { Heading("Modèle par tâche") }
                if (state.configuredProviders.isEmpty()) {
                    item {
                        Text("Configure d'abord au moins un fournisseur.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (state.reviewerSameAsScorer) {
                    item {
                        val warning = MaterialTheme.colorScheme.errorContainer
                        Card(colors = CardDefaults.cardColors(containerColor = warning)) {
                            Text(
                                "La contre-vérification utilise le même modèle que la notation : " +
                                    "choisis-en un autre pour un vrai second avis.",
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
                items(LlmTask.entries, key = { it.name }) { task ->
                    val assignment = state.assignments[task]
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = state.configuredProviders.isNotEmpty()) {
                                actions.openAssignment(task)
                            }
                            .padding(vertical = 8.dp),
                    ) {
                        Text(task.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            assignment?.let { a ->
                                "${a.provider.displayName} · ${a.model}" +
                                    (a.fallback?.let { " (secours : ${it.provider.displayName} · ${it.model})" } ?: "")
                            } ?: "Non choisi",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    state.keyDialog?.let { KeyDialog(it, actions) }
    state.inseeDialog?.let { InseeDialog(it, actions) }
    state.assignmentDialog?.let { AssignmentDialog(it, state.configuredProviders, actions) }
}

@Composable
private fun ProviderRow(
    status: ProviderStatus,
    onConfigure: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(status.provider.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    !status.configured -> "Non configuré"
                    status.provider == AiProviderId.OLLAMA -> "Connecté · ${status.baseUrl}"
                    else -> "Clé enregistrée"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (status.configured) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (status.configured) TextButton(onClick = onRemove) { Text("Retirer") }
        TextButton(onClick = onConfigure) { Text(if (status.configured) "Modifier" else "Configurer") }
    }
}

@Composable
private fun KeyDialog(dialog: KeyDialogState, actions: SettingsActions) {
    val isOllama = dialog.provider == AiProviderId.OLLAMA
    AlertDialog(
        onDismissRequest = { if (!dialog.testing) actions.dismissKeyDialog() },
        title = { Text(dialog.provider.displayName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = dialog.input,
                    onValueChange = actions::changeKeyInput,
                    label = { Text(if (isOllama) "Adresse du serveur" else "Clé API") },
                    placeholder = { if (isOllama) Text("http://192.168.1.20:11434") },
                    singleLine = true,
                    enabled = !dialog.testing,
                    visualTransformation = if (isOllama) {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isOllama) KeyboardType.Uri else KeyboardType.Password,
                    ),
                    isError = dialog.error != null,
                    supportingText = dialog.error?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (dialog.testing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  Test de connexion…")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = actions::testAndSaveKey, enabled = dialog.input.isNotBlank() && !dialog.testing) {
                Text("Tester et enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = actions::dismissKeyDialog, enabled = !dialog.testing) { Text("Annuler") }
        },
    )
}

@Composable
private fun AssignmentDialog(dialog: AssignmentDialogState, providers: List<AiProviderId>, actions: SettingsActions) {
    AlertDialog(
        onDismissRequest = actions::dismissAssignment,
        title = { Text(dialog.task.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderPicker(
                    label = "Fournisseur",
                    selected = dialog.provider,
                    providers = providers,
                    allowNone = false,
                    onSelect = { p ->
                        actions.editAssignment { it.copy(provider = p, model = if (p == it.provider) it.model else "") }
                    },
                )
                ModelPicker(
                    label = "Modèle",
                    value = dialog.model,
                    suggestions = dialog.provider?.let { dialog.models[it] }.orEmpty(),
                    loading = dialog.loadingModels,
                    onChange = { m -> actions.editAssignment { it.copy(model = m) } },
                )
                Text("Secours en cas d'indisponibilité (facultatif)", style = MaterialTheme.typography.titleSmall)
                ProviderPicker(
                    label = "Fournisseur de secours",
                    selected = dialog.fallbackProvider,
                    providers = providers,
                    allowNone = true,
                    onSelect = { p -> actions.editAssignment { it.withFallbackProvider(p) } },
                )
                if (dialog.fallbackProvider != null) {
                    ModelPicker(
                        label = "Modèle de secours",
                        value = dialog.fallbackModel,
                        suggestions = dialog.models[dialog.fallbackProvider].orEmpty(),
                        loading = dialog.loadingModels,
                        onChange = { m -> actions.editAssignment { it.copy(fallbackModel = m) } },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = actions::saveAssignment, enabled = dialog.canSave) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { actions.clearAssignment(dialog.task) }) { Text("Retirer") }
                TextButton(onClick = actions::dismissAssignment) { Text("Annuler") }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderPicker(
    label: String,
    selected: AiProviderId?,
    providers: List<AiProviderId>,
    allowNone: Boolean,
    onSelect: (AiProviderId?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected?.displayName ?: "Aucun",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(),
        ) {
            if (allowNone) {
                DropdownMenuItem(text = { Text("Aucun") }, onClick = {
                    onSelect(null)
                    expanded = false
                })
            }
            providers.forEach { provider ->
                DropdownMenuItem(text = { Text(provider.displayName) }, onClick = {
                    onSelect(provider)
                    expanded = false
                })
            }
        }
    }
}

/** Free text, with the models listed by the provider as suggestions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPicker(
    label: String,
    value: String,
    suggestions: List<String>,
    loading: Boolean,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val filtered = suggestions.filter { value.isBlank() || it.contains(value.trim(), ignoreCase = true) }.take(30)
    ExposedDropdownMenuBox(
        expanded = expanded && filtered.isNotEmpty(),
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onChange(it)
                expanded = true
            },
            singleLine = true,
            label = { Text(label) },
            supportingText = {
                Text(
                    when {
                        loading -> "Chargement des modèles…"
                        suggestions.isEmpty() -> "Saisis l'identifiant exact du modèle."
                        else -> "${suggestions.size} modèle(s) disponible(s)"
                    },
                )
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded && filtered.isNotEmpty()) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        DropdownMenu(
            expanded = expanded && filtered.isNotEmpty(),
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(),
        ) {
            filtered.forEach { model ->
                DropdownMenuItem(text = { Text(model) }, onClick = {
                    onChange(model)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier
            .padding(top = 8.dp)
            .semantics { heading() },
    )
}

/** Changing the backup provider clears its model, which belongs to the previous provider. */
private fun AssignmentDialogState.withFallbackProvider(provider: AiProviderId?) =
    copy(fallbackProvider = provider, fallbackModel = if (provider == fallbackProvider) fallbackModel else "")

@Composable
private fun InseeDialog(dialog: InseeDialogState, actions: SettingsActions) {
    AlertDialog(
        onDismissRequest = { if (!dialog.testing) actions.dismissInseeDialog() },
        title = { Text("Clé API Sirene (INSEE)") },
        text = {
            OutlinedTextField(
                value = dialog.input,
                onValueChange = actions::changeInseeInput,
                label = { Text("Clé d'intégration") },
                singleLine = true,
                enabled = !dialog.testing,
                visualTransformation = PasswordVisualTransformation(),
                isError = dialog.error != null,
                supportingText = {
                    Text(dialog.error ?: if (dialog.testing) "Test en cours…" else "Testée avant d'être enregistrée.")
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = actions::testAndSaveInsee, enabled = dialog.input.isNotBlank() && !dialog.testing) {
                Text("Tester et enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = actions::dismissInseeDialog, enabled = !dialog.testing) { Text("Annuler") }
        },
    )
}
