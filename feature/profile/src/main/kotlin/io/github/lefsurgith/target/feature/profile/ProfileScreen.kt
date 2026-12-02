package io.github.lefsurgith.target.feature.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.cv.CvDocument
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.profile.Profile

@Composable
internal fun ProfileEntry(
    onOpenCvReview: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openReview by rememberUpdatedState(onOpenCvReview)
    LaunchedEffect(state.openReviewFor) {
        state.openReviewFor?.let {
            viewModel.consumeReviewNavigation()
            openReview(it)
        }
    }
    ProfileScreen(
        state = state,
        onEdit = viewModel::edit,
        onSave = viewModel::save,
        onImport = viewModel::importCv,
        onAnalyze = viewModel::analyze,
        onReview = onOpenCvReview,
        onSetDefault = viewModel::setDefault,
        onDelete = viewModel::delete,
        onMessageConsume = viewModel::consumeMessage,
        modifier = modifier,
    )
}

@Composable
internal fun ProfileScreen(
    state: ProfileUiState,
    onEdit: ((Profile) -> Profile) -> Unit,
    onSave: () -> Unit,
    onImport: (android.net.Uri) -> Unit,
    onAnalyze: (Long) -> Unit,
    onReview: (Long) -> Unit,
    onSetDefault: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onMessageConsume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.loading) {
        LoadingState(label = "Chargement du profil", modifier = modifier)
        return
    }
    val snackbar = remember { SnackbarHostState() }
    val consumeMessage by rememberUpdatedState(onMessageConsume)
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            consumeMessage()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImport)
    }
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle("Mes CV") }
            item {
                Text(
                    "Le PDF est joint tel quel à tes candidatures. Les lettres n'utilisent que les informations " +
                        "que tu as vérifiées et validées.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.cvs, key = { it.id }) { cv ->
                CvCard(
                    cv = cv,
                    analyzing = state.busy == ProfileUiState.Busy.Analyzing(cv.id),
                    actionsEnabled = state.busy == null,
                    onAnalyze = { onAnalyze(cv.id) },
                    onReview = { onReview(cv.id) },
                    onSetDefault = { onSetDefault(cv.id) },
                    onDelete = { pendingDelete = cv.id },
                )
            }
            item {
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("application/pdf")) },
                    enabled = state.busy == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.busy == ProfileUiState.Busy.Importing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  Import en cours")
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("  Importer un CV (PDF)")
                    }
                }
            }

            item { SectionTitle("Identité") }
            item {
                ProfileField("Prénom", state.draft.firstName, onChange = { v -> onEdit { it.copy(firstName = v) } })
            }
            item { ProfileField("Nom", state.draft.lastName, onChange = { v -> onEdit { it.copy(lastName = v) } }) }
            item {
                ProfileField(
                    label = "Téléphone",
                    value = state.draft.phone,
                    onChange = { v -> onEdit { it.copy(phone = v) } },
                    keyboardType = KeyboardType.Phone,
                )
            }
            item {
                ProfileField(
                    label = "Email affiché dans les lettres",
                    value = state.draft.displayEmail,
                    onChange = { v -> onEdit { it.copy(displayEmail = v) } },
                    keyboardType = KeyboardType.Email,
                )
            }
            item { ProfileField("Ville", state.draft.city, onChange = { v -> onEdit { it.copy(city = v) } }) }
            item {
                SwitchRow(
                    label = "Permis de conduire",
                    checked = state.draft.hasDrivingLicence,
                    onChange = { v -> onEdit { it.copy(hasDrivingLicence = v) } },
                )
            }
            item {
                SwitchRow("Véhicule", state.draft.hasVehicle, onChange = { v -> onEdit { it.copy(hasVehicle = v) } })
            }
            item {
                ProfileField(
                    label = "Lien portfolio",
                    value = state.draft.portfolioUrl,
                    onChange = { v -> onEdit { it.copy(portfolioUrl = v) } },
                    keyboardType = KeyboardType.Uri,
                )
            }
            item {
                ProfileField(
                    label = "Lien LinkedIn (signature uniquement)",
                    value = state.draft.linkedinUrl,
                    onChange = { v -> onEdit { it.copy(linkedinUrl = v) } },
                    keyboardType = KeyboardType.Uri,
                )
            }

            item { SectionTitle("Pour les lettres") }
            item {
                ProfileField(
                    label = "Points forts à mettre en avant",
                    value = state.draft.strengths,
                    onChange = { v -> onEdit { it.copy(strengths = v) } },
                    singleLine = false,
                )
            }
            item {
                ProfileField(
                    label = "À ne jamais mentionner",
                    value = state.draft.neverMention,
                    onChange = { v -> onEdit { it.copy(neverMention = v) } },
                    singleLine = false,
                )
            }
            item {
                ProfileField(
                    label = "Signature",
                    value = state.draft.signature,
                    onChange = { v -> onEdit { it.copy(signature = v) } },
                    singleLine = false,
                )
            }
            item {
                GradientButton(onClick = onSave, enabled = state.dirty, modifier = Modifier.fillMaxWidth()) {
                    Text("Enregistrer le profil")
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    pendingDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Supprimer ce CV ?") },
            text = { Text("Le fichier et les informations extraites seront effacés de l'application.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    onDelete(id)
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun CvCard(
    cv: CvDocument,
    analyzing: Boolean,
    actionsEnabled: Boolean,
    onAnalyze: () -> Unit,
    onReview: () -> Unit,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(cv.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stateLabel(cv) + if (cv.isDefault) " · CV par défaut" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!cv.isDefault) {
                    IconButton(onClick = onSetDefault, enabled = actionsEnabled) {
                        Icon(Icons.Filled.Star, contentDescription = "Définir comme CV par défaut")
                    }
                }
                IconButton(onClick = onDelete, enabled = actionsEnabled) {
                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer le CV ${cv.displayName}")
                }
            }
            when {
                analyzing -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("  Analyse par l'IA en cours…")
                }

                cv.parseState == CvParseState.PARSED || cv.parseState == CvParseState.VALIDATED ->
                    Button(onClick = onReview, enabled = actionsEnabled) {
                        Text(
                            if (cv.parseState ==
                                CvParseState.PARSED
                            ) {
                                "Vérifier et valider"
                            } else {
                                "Voir les informations"
                            },
                        )
                    }

                cv.parseState == CvParseState.TEXT_EXTRACTED ->
                    Button(onClick = onAnalyze, enabled = actionsEnabled) { Text("Analyser avec l'IA") }

                else -> Unit
            }
        }
    }
}

private fun stateLabel(cv: CvDocument): String = when (cv.parseState) {
    CvParseState.IMPORTED -> "Importé"
    CvParseState.TEXT_EXTRACTED -> "Texte lu, à analyser"
    CvParseState.NO_TEXT -> "PDF sans texte (scan) : non exploitable"
    CvParseState.PARSED -> "À vérifier"
    CvParseState.VALIDATED -> "Validé"
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier
            .padding(top = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun ProfileField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
