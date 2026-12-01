package io.github.lefsurgith.target.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.SearchRunInfo
import io.github.lefsurgith.target.core.data.search.RunState
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus

@Composable
internal fun CampaignListEntry(
    onOpenCampaign: (Long) -> Unit,
    onOpenResults: (Long) -> Unit,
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
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingState("Chargement des campagnes")

            state.campaigns.isEmpty() && state.setupSteps.isNotEmpty() -> Column(Modifier.padding(16.dp)) {
                SetupCard(state.setupSteps)
                EmptyState(
                    icon = Icons.Filled.Search,
                    title = "Aucune campagne",
                    message = "Une campagne réunit vos critères : contrat, postes, secteurs, zone " +
                        "et taille d'entreprise.",
                    actionLabel = "Créer une campagne",
                    onAction = { naming = true },
                )
            }

            state.campaigns.isEmpty() -> EmptyState(
                icon = Icons.Filled.Search,
                title = "Aucune campagne",
                message = "Une campagne réunit vos critères : contrat, postes, secteurs, zone et taille d'entreprise.",
                actionLabel = "Créer une campagne",
                onAction = { naming = true },
            )

            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.setupSteps.isNotEmpty()) item { SetupCard(state.setupSteps) }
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
    Card(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(campaign.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    campaign.status.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (campaign.status == CampaignStatus.READY) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Text(
                summary(campaign),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (c.zones.isNotEmpty()) {
                Text(
                    c.zones.joinToString(" · ") { it.label },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (campaign.status == CampaignStatus.READY || run != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(runLabel(run), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onResults) { Text(if (run == null) "Rechercher" else "Résultats") }
                }
            }
        }
    }
}

private fun runLabel(run: SearchRunInfo?): String = when (run?.state) {
    null -> "Aucune recherche lancée"
    RunState.RUNNING -> "Recherche en cours : ${run.collected} entreprises"
    RunState.DONE -> "${run.kept} entreprises retenues sur ${run.collected}"
    RunState.FAILED -> "Recherche échouée"
    RunState.CANCELLED -> "Recherche arrêtée"
}

private fun summary(campaign: Campaign): String {
    val c = campaign.criteria
    val contracts = c.contracts.joinToString(", ") { it.label }.ifEmpty { "Contrat à choisir" }
    val jobs = c.romeJobs.size + c.freeJobTitles.size
    val sectors = c.sectors.size
    return "$contracts · $jobs poste(s) · $sectors secteur(s)"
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
                placeholder = { Text("Ex. Alternance développeur Aix-Marseille") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text("Créer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Onboarding (spec 9.4): what is left before the first application can leave. */
@Composable
private fun SetupCard(steps: List<String>, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Pour bien démarrer", style = MaterialTheme.typography.titleMedium)
            steps.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
