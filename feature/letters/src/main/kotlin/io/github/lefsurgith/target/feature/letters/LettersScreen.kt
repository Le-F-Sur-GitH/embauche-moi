package io.github.lefsurgith.target.feature.letters

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.letter.LetterItem
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.CompanyHeader
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.letter.Letter
import io.github.lefsurgith.target.core.model.letter.LetterStatus

@Composable
internal fun LettersEntry(modifier: Modifier = Modifier, viewModel: LettersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val consume by rememberUpdatedState(viewModel::consumeMessage)
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            consume()
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::chooseFolder)
    }
    Box(modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingState("Chargement des lettres")

            state.items.isEmpty() -> EmptyState(
                icon = Icons.Filled.Edit,
                title = "Aucune lettre",
                message = "Les entreprises retenues dans l'onglet Tri apparaîtront ici, prêtes pour leur lettre.",
            )

            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.folderChosen) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Choisis le dossier où ranger tes candidatures (lettre PDF et Word, CV, fiche entreprise).",
                                )
                                OutlinedButton(onClick = { folderPicker.launch(null) }) { Text("Choisir le dossier") }
                            }
                        }
                    }
                }
                items(state.items, key = { "${it.campaign.id}:${it.company.siren}" }) { item ->
                    LetterCard(
                        item = item,
                        busy = state.busy == "${item.campaign.id}:${item.company.siren}",
                        enabled = state.busy == null,
                        onGenerate = { tone -> viewModel.generate(item, tone) },
                        onExport = { tone -> viewModel.export(item, tone) },
                        onBriefing = { viewModel.briefing(item) },
                        onEdit = { letter -> viewModel.openEdit(item, letter) },
                    )
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    state.editing?.let { edit ->
        EditLetterDialog(
            edit = edit,
            onChange = viewModel::changeEdit,
            onSave = viewModel::saveEdit,
            onClose = viewModel::closeEdit,
        )
    }
}

@Composable
private fun EditLetterDialog(
    edit: LetterEdit,
    onChange: (String, String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Modifier : ${edit.legalName}") },
        text = {
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.OutlinedTextField(
                    value = edit.body,
                    onValueChange = { onChange(it, edit.emailBody) },
                    label = { Text("Lettre") },
                    minLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
                androidx.compose.material3.OutlinedTextField(
                    value = edit.emailBody,
                    onValueChange = { onChange(edit.body, it) },
                    label = { Text("Mail d'accompagnement") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                edit.problems.forEach {
                    Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !edit.saving) {
                Text(if (edit.saving) "Contrôle…" else "Enregistrer")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LetterCard(
    item: LetterItem,
    busy: Boolean,
    enabled: Boolean,
    onGenerate: (LetterTone) -> Unit,
    onExport: (LetterTone) -> Unit,
    onBriefing: () -> Unit,
    onEdit: (Letter) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showBriefing by rememberSaveable { mutableStateOf(false) }
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompanyHeader(item.company.siren, item.company.legalName, subtitle = item.campaign.name)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            item.contacts.firstOrNull()?.let { c ->
                Text(
                    "Contact : " + listOfNotNull(c.name, c.email).joinToString(" · ").ifEmpty { "aucune adresse" } +
                        " (niveau ${c.level.name} : ${c.level.label})",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (c.level.sendable) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            val letter = item.letters.firstOrNull()
            if (letter == null) {
                Text("Pas encore de lettre. Choisis un ton :")
            } else {
                LetterSummary(letter, expanded, onToggle = { expanded = !expanded })
                if (item.folderUri != null) Text("Dossier exporté.", style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item.campaign.tones.forEach { tone ->
                    OutlinedButton(onClick = { onGenerate(tone) }, enabled = enabled) {
                        Text(if (item.letters.any { it.tone == tone }) "Régénérer : ${tone.label}" else tone.label)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onBriefing, enabled = enabled) {
                    Text(if (item.briefing == null) "Préparer le briefing" else "Actualiser le briefing")
                }
                if (item.briefing != null) {
                    TextButton(onClick = { showBriefing = !showBriefing }) {
                        Text(if (showBriefing) "Masquer le briefing" else "Lire le briefing")
                    }
                }
                if (letter != null) {
                    TextButton(onClick = { onEdit(letter) }, enabled = enabled) { Text("Modifier la lettre") }
                }
                if (letter?.status == LetterStatus.READY) {
                    TextButton(onClick = { onExport(letter.tone) }, enabled = enabled) {
                        Text("Créer le dossier de candidature")
                    }
                }
            }
            val briefing = item.briefing
            if (showBriefing && briefing != null) Text(briefing, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LetterSummary(letter: Letter, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            when (letter.status) {
                LetterStatus.READY -> "Prête (${letter.tone.label})"
                LetterStatus.BLOCKED -> "Bloquée (${letter.tone.label})"
            },
            color = if (letter.status ==
                LetterStatus.READY
            ) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            style = MaterialTheme.typography.labelLarge,
        )
        if (letter.status == LetterStatus.BLOCKED) {
            letter.blockReasons.take(5).forEach {
                Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("Objet : ${letter.subject}", style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onToggle) { Text(if (expanded) "Masquer la lettre" else "Lire la lettre et le mail") }
        if (expanded) {
            Text(letter.salutation)
            Text(letter.body)
            HorizontalDivider()
            Text("Mail d'accompagnement", style = MaterialTheme.typography.titleSmall)
            Text(letter.emailBody)
        }
    }
}
