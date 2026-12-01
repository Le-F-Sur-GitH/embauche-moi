package io.github.lefsurgith.target.feature.search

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.SearchRunInfo
import io.github.lefsurgith.target.core.data.search.RunState
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.InfoChip
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.designsystem.component.StatusPill
import io.github.lefsurgith.target.core.designsystem.component.plural
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus

@Composable
internal fun CampaignListEntry(
    onOpenCampaign: (Long) -> Unit,
    onOpenResults: (Long) -> Unit,
    onOpenSetup: (SetupTarget) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CampaignListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val open by rememberUpdatedState(onOpenCampaign)
    LaunchedEffect(state.openCampaign) {
        state.openCampaign?.let {
            viewModel.consumeNavigation()
            open(it)
        }
    }
    CampaignListScreen(
        state = state,
        onCreate = viewModel::create,
        onOpen = onOpenCampaign,
        onOpenResults = onOpenResults,
        onOpenSetup = onOpenSetup,
        modifier = modifier,
    )
}

@Composable
internal fun CampaignListScreen(
    state: CampaignListUiState,
    onCreate: (String) -> Unit,
    onOpen: (Long) -> Unit,
    onOpenResults: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSetup: (SetupTarget) -> Unit = {},
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    val showSetup = state.setupSteps.any { !it.done }
    Box(modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingState("Chargement des campagnes")

            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (showSetup) item(key = "setup") { SetupCard(state.setupSteps, onOpenSetup) }
                if (state.campaigns.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = Icons.Filled.Search,
                            title = "Aucune campagne",
                            message = "Une recherche réunit tes critères : contrat, métier, secteurs, zone et taille " +
                                "d'entreprise. Target cherche ensuite les entreprises qui y répondent.",
                            actionLabel = "Créer une campagne",
                            onAction = { naming = true },
                            modifier = Modifier.padding(top = 32.dp),
                        )
                    }
                }
                items(state.campaigns, key = { it.id }) { campaign ->
                    CampaignCard(
                        campaign = campaign,
                        run = state.runs[campaign.id],
                        onClick = { onOpen(campaign.id) },
                        onResults = { onOpenResults(campaign.id) },
                    )
                }
            }
        }
        if (!state.loading && state.campaigns.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { naming = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Nouvelle campagne") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            )
        }
    }
    if (naming) {
        NameDialog(
            onConfirm = { name ->
                naming = false
                onCreate(name)
            },
            onDismiss = { naming = false },
        )
    }
}

@Composable
private fun CampaignCard(
    campaign: Campaign,
    run: SearchRunInfo?,
    onClick: () -> Unit,
    onResults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = campaign.criteria
    Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Search, contentDescription = null) }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        campaign.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        summary(campaign),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val ready = campaign.status == CampaignStatus.READY
                StatusPill(
                    campaign.status.label,
                    container = if (ready) {
                        TargetTheme.extra.keepContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    content = if (ready) TargetTheme.extra.keep else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (c.zones.isNotEmpty()) {
                InfoChip(c.zones.joinToString(" · ") { it.label }, icon = Icons.Filled.Place)
            }
            if (run != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Trouvées", run.collected, Modifier.weight(1f))
                    Stat("Retenues", run.kept, Modifier.weight(1f))
                    Stat("Écartées", run.rejected, Modifier.weight(1f))
                }
            }
            if (campaign.status == CampaignStatus.READY || run != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        runLabel(run),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onResults) { Text(if (run == null) "Rechercher" else "Résultats") }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 12.dp)) {
            Text("$value", style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun runLabel(run: SearchRunInfo?): String = when (run?.state) {
    null -> "Aucune recherche lancée"
    RunState.RUNNING -> "Recherche en cours…"
    RunState.DONE -> "Recherche terminée"
    RunState.FAILED -> "Recherche interrompue"
    RunState.CANCELLED -> "Recherche arrêtée"
}

private fun summary(campaign: Campaign): String {
    val c = campaign.criteria
    val contracts = c.contracts.joinToString(", ") { it.label }.ifEmpty { "Contrat à choisir" }
    val jobs = c.romeJobs.size + c.freeJobTitles.size
    val sectors = if (c.allSectors) "tous secteurs" else plural(c.sectors.size, "secteur")
    return "$contracts · ${plural(jobs, "métier")} · $sectors"
}

@Composable
private fun NameDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvelle campagne") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nom") },
                placeholder = { Text("Ex. Alternance réseau Aix-Marseille") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text("Créer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** First-run checklist: what is done, what is left, one tap to get there. */
@Composable
private fun SetupCard(steps: List<SetupStep>, onOpen: (SetupTarget) -> Unit, modifier: Modifier = Modifier) {
    val done = steps.count { it.done }
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Pour bien démarrer",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "$done / ${steps.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            LinearProgressIndicator(
                progress = { done.toFloat() / steps.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            )
            steps.forEach { step ->
                Surface(
                    onClick = { onOpen(step.target) },
                    enabled = !step.done,
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (step.done) 0.5f else 1f),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            if (step.done) Icons.Filled.CheckCircle else Icons.Filled.AddCircle,
                            contentDescription = if (step.done) "Fait" else "À faire",
                            tint = if (step.done) TargetTheme.extra.keep else MaterialTheme.colorScheme.primary,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                step.title,
                                style = MaterialTheme.typography.titleSmall,
                                textDecoration = if (step.done) TextDecoration.LineThrough else null,
                            )
                            if (!step.done) {
                                Text(
                                    step.hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!step.done) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}
