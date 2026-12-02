package io.github.lefsurgith.target.feature.search.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.campaign.BonusSignal
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.campaign.IMMEDIATE_START
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.OrgKind
import io.github.lefsurgith.target.core.model.campaign.ScoreWeights
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.cv.CvParseState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
internal fun CampaignEditorEntry(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CampaignEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(state.closed) { if (state.closed) close() }
    val actions: CampaignEditorActions = viewModel
    CampaignEditorScreen(state = state, actions = actions, onClose = onClose, modifier = modifier)
}

@Composable
internal fun CampaignEditorScreen(
    state: EditorUiState,
    actions: CampaignEditorActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            actions.consumeMessage()
        }
    }
    val draft = state.draft
    when {
        state.loading -> LoadingState("Chargement de la campagne", modifier)

        state.notFound || draft == null -> EmptyState(
            icon = Icons.Filled.Warning,
            title = "Campagne introuvable",
            message = "Elle a peut-être été supprimée.",
            actionLabel = "Retour",
            onAction = onClose,
            modifier = modifier,
        )

        else -> Box(modifier.fillMaxSize()) {
            EditorContent(state, draft, actions)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorContent(state: EditorUiState, draft: Campaign, actions: CampaignEditorActions) {
    val c = draft.criteria
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // The job, the contract, the area and the start date are enough; the rest is tucked away.
    var moreOptions by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { v -> actions.edit { it.copy(name = v) } },
                label = { Text("Nom de la campagne") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.problems.isNotEmpty()) item { ProblemsCard(state.problems) }

        item { SectionHeader("Contrat") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ContractType.entries.forEach { type ->
                    FilterChip(
                        selected = type in c.contracts,
                        onClick = { actions.editCriteria { it.copy(contracts = it.contracts.toggle(type)) } },
                        label = { Text(type.label) },
                    )
                }
            }
        }
        if (ContractType.ALTERNANCE in c.contracts) {
            item {
                OutlinedTextField(
                    value = c.alternanceRhythm,
                    onValueChange = { v -> actions.editCriteria { it.copy(alternanceRhythm = v) } },
                    label = { Text("Rythme de l'alternance") },
                    placeholder = { Text("Ex. 3 semaines en entreprise / 1 semaine à l'école") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item { StartAndDuration(c.startDate, c.durationMonths, actions) }

        item { SectionHeader("Postes visés", hint = "Recherche dans les fiches métiers ROME, ou saisie libre.") }
        item {
            RemovableChips(
                items = c.romeJobs,
                label = { "${it.label} (${it.code})" },
                onRemove = { r -> actions.editCriteria { it.copy(romeJobs = it.romeJobs - r) } },
            )
        }
        item {
            SearchField(
                query = state.romeQuery,
                onQueryChange = actions::searchRome,
                label = "Chercher un métier",
                results = state.romeResults,
                resultTitle = { it.ref.label },
                resultSubtitle = {
                    if (it.ref.label ==
                        it.sheetLabel
                    ) {
                        it.ref.code
                    } else {
                        "${it.ref.code} · ${it.sheetLabel}"
                    }
                },
                onPick = actions::addRome,
            )
        }
        item {
            RemovableChips(
                items = c.freeJobTitles,
                label = { it },
                onRemove = { t -> actions.editCriteria { it.copy(freeJobTitles = it.freeJobTitles - t) } },
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.freeJob,
                    onValueChange = actions::changeFreeJob,
                    label = { Text("Intitulé libre") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = actions::addFreeJob, enabled = state.freeJob.isNotBlank()) { Text("Ajouter") }
            }
        }

        item {
            SectionHeader(
                "Secteurs d'activité",
                hint = "Une section ou une division inclut toutes ses sous-classes NAF.",
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tous les secteurs", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Pour un métier présent dans toute entreprise (réseau, informatique, RH, comptabilité…) : " +
                            "le secteur ne compte pas, l'IA juge si l'entreprise a besoin de ce métier en interne.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = c.allSectors,
                    onCheckedChange = { on -> actions.editCriteria { it.copy(allSectors = on) } },
                )
            }
        }
        if (c.allSectors) {
            item {
                Text(
                    "Conseil : choisissez plutôt des entreprises de 50 salariés et plus, les petites structures " +
                        "ont rarement une équipe interne. Les secteurs exclus plus bas restent exclus.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        } else {
            item {
                RemovableChips(
                    items = c.sectors,
                    label = { "${it.code} ${it.label}" + if (it.fromAi) " (IA)" else "" },
                    onRemove = { r -> actions.editCriteria { it.copy(sectors = it.sectors - r) } },
                    emptyText = "Aucun secteur choisi.",
                )
            }
            item {
                SearchField(
                    query = state.nafQuery,
                    onQueryChange = actions::searchNaf,
                    label = "Chercher un secteur ou un code NAF",
                    results = state.nafResults,
                    resultTitle = { "${it.code} ${it.label}" },
                    resultSubtitle = { levelLabel(it.level) },
                    onPick = actions::addNaf,
                )
            }
            item { FreeSectorMapping(c.freeSectorText, state.mapping, actions) }
        }

        item { SectionHeader("Zone", hint = "Une entreprise située dans l'une des zones est retenue.") }
        item {
            RemovableChips(
                items = c.zones,
                label = { it.label },
                onRemove = actions::removeZone,
                emptyText = "Aucune zone choisie.",
            )
        }
        item { ZonePickers(state, actions) }

        item {
            TextButton(onClick = { moreOptions = !moreOptions }) {
                Text(
                    if (moreOptions) "Moins d'options" else "Plus d'options : taille, exclusions, notation, lettres",
                )
            }
        }
        if (moreOptions) {
            item { SectionHeader("Taille et type de structure") }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmployeeBand.entries.forEach { band ->
                        FilterChip(
                            selected = band in c.sizes,
                            onClick = { actions.editCriteria { it.copy(sizes = it.sizes.toggle(band)) } },
                            label = { Text(band.label) },
                        )
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrgKind.entries.forEach { kind ->
                        FilterChip(
                            selected = kind in c.orgKinds,
                            onClick = { actions.editCriteria { it.copy(orgKinds = it.orgKinds.toggle(kind)) } },
                            label = { Text(kind.label) },
                        )
                    }
                }
            }

            item { SectionHeader("Exclusions", hint = "Jamais proposées ni contactées pour cette campagne.") }
            item {
                RemovableChips(
                    items = c.exclusions,
                    label = { "${exclusionLabel(it.type)} : ${it.value}" },
                    onRemove = { e -> actions.editCriteria { it.copy(exclusions = it.exclusions - e) } },
                )
            }
            item { ExclusionInput(state, actions) }

            item { SectionHeader("Signaux bonus", hint = "Augmentent le score sans jamais exclure une entreprise.") }
            BonusSignal.entries.forEach { signal ->
                item(key = "signal-${signal.name}") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(signal.label, Modifier.weight(1f))
                        Switch(
                            checked = signal in c.bonusSignals,
                            onCheckedChange = {
                                actions.editCriteria { it.copy(bonusSignals = it.bonusSignals.toggle(signal)) }
                            },
                        )
                    }
                }
            }

            item { SectionHeader("Notation", hint = "Poids de chaque critère dans le score sur 100.") }
            item { WeightSliders(draft.weights, onChange = { w -> actions.edit { it.copy(weights = w) } }) }
            item {
                LabeledSlider(
                    label = "Seuil : jamais proposé en dessous de",
                    value = draft.threshold,
                    range = Campaign.MIN_THRESHOLD..95,
                    onChange = { v -> actions.edit { it.copy(threshold = v) } },
                    unit = " / 100",
                )
            }

            item { SectionHeader("Lettres et candidatures") }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LetterTone.entries.forEach { tone ->
                        FilterChip(
                            selected = tone in draft.tones,
                            onClick = { actions.edit { it.copy(tones = it.tones.toggle(tone)) } },
                            label = { Text(tone.label) },
                        )
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.cvId == null,
                        onClick = { actions.edit { it.copy(cvId = null) } },
                        label = { Text("CV par défaut") },
                    )
                    state.cvs.forEach { cv ->
                        FilterChip(
                            selected = draft.cvId == cv.id,
                            onClick = { actions.edit { it.copy(cvId = cv.id) } },
                            label = {
                                Text(
                                    cv.displayName +
                                        if (cv.parseState == CvParseState.VALIDATED) "" else " (non validé)",
                                )
                            },
                        )
                    }
                }
            }
            item {
                LabeledSlider(
                    label = "Pas de nouvelle candidature à la même " +
                        "entreprise avant",
                    value = draft.reapplyAfterMonths,
                    range = 1..36,
                    onChange = { v -> actions.edit { it.copy(reapplyAfterMonths = v) } },
                    unit = " mois",
                )
            }
        }

        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(onClick = actions::markReady, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (draft.status.name == "READY" &&
                            !state.dirty
                        ) {
                            "Campagne prête"
                        } else {
                            "Enregistrer et marquer prête"
                        },
                    )
                }
                OutlinedButton(onClick = actions::save, enabled = state.dirty, modifier = Modifier.fillMaxWidth()) {
                    Text("Enregistrer le brouillon")
                }
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Supprimer la campagne", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer cette campagne ?") },
            text = { Text("Ses critères seront effacés. L'historique des candidatures, lui, est conservé.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.delete()
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun ProblemsCard(problems: List<String>, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Pas encore prête :",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            problems.forEach { Text("• $it", color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartAndDuration(
    startDate: String,
    duration: Int?,
    actions: CampaignEditorActions,
    modifier: Modifier = Modifier,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.weight(1f)) {
                Text(
                    when (startDate) {
                        "" -> "Date de début"
                        IMMEDIATE_START -> "Début : dès maintenant"
                        else -> "Début : ${frenchDate(startDate)}"
                    },
                )
            }
            OutlinedTextField(
                value = duration?.toString().orEmpty(),
                onValueChange = { v ->
                    val months = v.filter(Char::isDigit).take(2).toIntOrNull()
                    actions.editCriteria { it.copy(durationMonths = months) }
                },
                label = { Text("Durée (mois)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        val immediate = startDate == IMMEDIATE_START
        FilterChip(
            selected = immediate,
            onClick = {
                actions.editCriteria {
                    it.copy(
                        startDate = if (immediate) "" else IMMEDIATE_START,
                    )
                }
            },
            label = { Text("Disponible dès maintenant") },
        )
    }
    if (picking) {
        val initial = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    pickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        actions.editCriteria { it.copy(startDate = date.toString()) }
                    }
                }) { Text("Valider") }
            },
            dismissButton = {
                TextButton(onClick = {
                    picking = false
                    actions.editCriteria { it.copy(startDate = "") }
                }) { Text("Effacer") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun FreeSectorMapping(
    text: String,
    mapping: MappingState,
    actions: CampaignEditorActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { v -> actions.editCriteria { it.copy(freeSectorText = v.take(500)) } },
            label = { Text("Ou décrivez les secteurs en quelques mots") },
            placeholder = { Text("Ex. éditeurs de logiciels pour la santé") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        when (mapping) {
            MappingState.Idle, is MappingState.Error -> {
                OutlinedButton(onClick = actions::proposeNafFromText, enabled = text.isNotBlank()) {
                    Text("Proposer des codes NAF avec l'IA")
                }
                if (mapping is MappingState.Error) Text(mapping.message, color = MaterialTheme.colorScheme.error)
            }

            MappingState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("  Recherche des codes…")
            }

            is MappingState.Proposals -> BrandCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Coche les codes à ajouter", style = MaterialTheme.typography.titleMedium)
                    mapping.items.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = p.code in mapping.checked, onCheckedChange = {
                                actions.toggleProposal(p.code)
                            })
                            Column(Modifier.weight(1f)) {
                                Text("${p.code} ${p.label}")
                                Text(
                                    p.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Row {
                        TextButton(onClick = actions::acceptProposals, enabled = mapping.checked.isNotEmpty()) {
                            Text("Ajouter la sélection")
                        }
                        TextButton(onClick = actions::dismissProposals) { Text("Ignorer") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ZonePickers(state: EditorUiState, actions: CampaignEditorActions, modifier: Modifier = Modifier) {
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val city = state.pendingCity
        if (city == null) {
            SearchField(
                query = state.cityQuery,
                onQueryChange = actions::searchCity,
                label = "Ville ou code postal (+ rayon)",
                results = state.cityResults,
                resultTitle = { it.name },
                resultSubtitle = { "${it.postalCodes.firstOrNull().orEmpty()} · département ${it.departmentCode}" },
                onPick = actions::pickCity,
                error = state.cityError,
            )
        } else {
            BrandCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    LabeledSlider(
                        label = "Autour de ${city.name}",
                        value = state.radiusKm,
                        range = 5..Campaign.MAX_RADIUS_KM,
                        onChange = actions::changeRadius,
                        unit = " km",
                    )
                    Row {
                        TextButton(onClick = actions::addPendingCity) { Text("Ajouter cette zone") }
                        TextButton(onClick = actions::cancelPendingCity) { Text("Annuler") }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker = "dep" }) { Text("Département") }
            OutlinedButton(onClick = { picker = "reg" }) { Text("Région") }
            OutlinedButton(onClick = { actions.addZone(Zone.France) }) { Text("Toute la France") }
        }
    }
    when (picker) {
        "dep" -> PickerDialog(
            title = "Département",
            items = state.departements,
            label = { "${it.code} ${it.name}" },
            onPick = {
                picker = null
                actions.addZone(Zone.Department(it.code, it.name))
            },
            onDismiss = { picker = null },
        )

        "reg" -> PickerDialog(
            title = "Région",
            items = state.regions,
            label = { it.name },
            onPick = {
                picker = null
                actions.addZone(Zone.Region(it.code, it.name))
            },
            onDismiss = { picker = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExclusionInput(state: EditorUiState, actions: CampaignEditorActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExclusionType.entries.forEach { type ->
                FilterChip(
                    selected = state.exclusionType == type,
                    onClick = { actions.changeExclusionType(type) },
                    label = { Text(exclusionLabel(type)) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.exclusionInput,
                onValueChange = actions::changeExclusionInput,
                label = { Text(exclusionHint(state.exclusionType)) },
                singleLine = true,
                isError = state.exclusionError != null,
                supportingText = state.exclusionError?.let { { Text(it) } },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = actions::addExclusion, enabled = state.exclusionInput.isNotBlank()) { Text("Exclure") }
        }
    }
}

@Composable
private fun WeightSliders(weights: ScoreWeights, onChange: (ScoreWeights) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        LabeledSlider("Activité / poste visé", weights.activity, 0..60, {
            onChange(weights.copy(activity = it))
        }, unit = " %")
        LabeledSlider("Outils / CV", weights.stack, 0..60, { onChange(weights.copy(stack = it)) }, unit = " %")
        LabeledSlider(
            "Signal de recrutement",
            weights.hiringSignal,
            0..60,
            { onChange(weights.copy(hiringSignal = it)) },
            unit = " %",
        )
        LabeledSlider("Distance", weights.distance, 0..60, { onChange(weights.copy(distance = it)) }, unit = " %")
        LabeledSlider("Taille adaptée au contrat", weights.size, 0..60, {
            onChange(weights.copy(size = it))
        }, unit = " %")
        LabeledSlider("Dynamisme", weights.dynamism, 0..60, { onChange(weights.copy(dynamism = it)) }, unit = " %")
        val total = weights.total
        Text(
            if (total == 100) "Total : 100 %" else "Total : $total %, ramené à 100 % pour le calcul du score.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private fun levelLabel(level: NafLevel) = when (level) {
    NafLevel.SECTION -> "Section (toutes les activités en dessous)"
    NafLevel.DIVISION -> "Division"
    NafLevel.SUBCLASS -> "Sous-classe"
}

private fun exclusionLabel(type: ExclusionType) = when (type) {
    ExclusionType.COMPANY -> "Entreprise"
    ExclusionType.GROUP -> "Groupe"
    ExclusionType.NAF -> "Code NAF"
    ExclusionType.KEYWORD -> "Mot-clé"
    ExclusionType.CITY -> "Ville"
}

private fun exclusionHint(type: ExclusionType) = when (type) {
    ExclusionType.COMPANY -> "SIREN de l'entreprise"
    ExclusionType.GROUP -> "SIREN de la tête de groupe"
    ExclusionType.NAF -> "Code NAF (ex. 47.11A)"
    ExclusionType.KEYWORD -> "Mot-clé (ex. intérim)"
    ExclusionType.CITY -> "Ville"
}

private fun frenchDate(iso: String): String = runCatching {
    val d = LocalDate.parse(iso)
    "%02d/%02d/%d".format(d.dayOfMonth, d.monthValue, d.year)
}.getOrDefault(iso)
