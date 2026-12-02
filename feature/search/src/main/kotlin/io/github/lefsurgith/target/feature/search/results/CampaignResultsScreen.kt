package io.github.lefsurgith.target.feature.search.results

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.KeptCompany
import io.github.lefsurgith.target.core.data.repository.ScoredOutCompany
import io.github.lefsurgith.target.core.data.search.CompanySearchEngine
import io.github.lefsurgith.target.core.data.search.RunState
import io.github.lefsurgith.target.core.data.search.ScoringEngine
import io.github.lefsurgith.target.core.data.search.SearchPhase
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.CompanyHeader
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import kotlin.math.roundToInt

@Composable
internal fun CampaignResultsEntry(
    onOpenCompany: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CampaignResultsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CampaignResultsScreen(
        state = state,
        onStart = viewModel::start,
        onCancel = viewModel::cancel,
        onLoadEstimate = viewModel::loadEstimate,
        onScore = viewModel::startScoring,
        onMessageConsume = viewModel::consumeMessage,
        onOpenCompany = { siren -> state.campaign?.let { onOpenCompany(it.id, siren) } },
        modifier = modifier,
    )
}

@Composable
internal fun CampaignResultsScreen(
    state: ResultsUiState,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onLoadEstimate: () -> Unit,
    onScore: () -> Unit,
    onMessageConsume: () -> Unit,
    onOpenCompany: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val consume by rememberUpdatedState(onMessageConsume)
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            consume()
        }
    }
    // Notifications report progress and the result; the search runs even if refused.
    val notificationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onStart() }
    val launch = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onStart()
        }
    }
    when {
        state.loading -> LoadingState("Chargement des résultats", modifier)

        state.campaign == null -> EmptyState(
            icon = Icons.Filled.Warning,
            title = "Campagne introuvable",
            message = "Elle a peut-être été supprimée.",
            modifier = modifier,
        )

        else -> Box(modifier.fillMaxSize()) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { RunCard(state, onStart = launch, onCancel = onCancel) }
                // Shown after the search and between scoring batches (not while a job runs).
                if (state.run != null && state.run.state != RunState.RUNNING && state.kept.isNotEmpty() &&
                    (state.run.phase == SearchPhase.DONE || state.run.phase == SearchPhase.SCORE)
                ) {
                    item { ScoringCard(state, onLoadEstimate = onLoadEstimate, onScore = onScore) }
                }
                if (state.scoredOut.isNotEmpty()) {
                    item { ScoredOutCard(state.scoredOut) }
                }
                if (state.rejections.isNotEmpty()) {
                    item { RejectionsCard(state.rejections) }
                }
                if (state.kept.isNotEmpty()) {
                    item {
                        Text(
                            "${state.kept.size} entreprises retenues",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .semantics { heading() },
                        )
                    }
                    items(state.kept, key = {
                        it.company.siren
                    }) { KeptRow(it, onClick = { onOpenCompany(it.company.siren) }) }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun RunCard(state: ResultsUiState, onStart: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val run = state.run
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                run == null -> Text(
                    if (state.canSearch) {
                        "Lance la recherche : les entreprises correspondant aux critères seront collectées dans les " +
                            "registres officiels puis filtrées."
                    } else {
                        "Marque d'abord la recherche comme prête."
                    },
                )

                run.state == RunState.RUNNING -> {
                    Text(run.phase.label, style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("${run.collected} entreprises collectées")
                }

                run.state == RunState.DONE -> Text(
                    "${run.collected} entreprises analysées, ${run.kept} retenues, ${run.rejected} écartées.",
                    style = MaterialTheme.typography.titleMedium,
                )

                run.state == RunState.FAILED -> Text(
                    run.error ?: "La recherche a échoué.",
                    color = MaterialTheme.colorScheme.error,
                )

                run.state == RunState.CANCELLED -> Text("Recherche arrêtée.")
            }
            if (run != null && run.collected >= CompanySearchEngine.MAX_CANDIDATES) {
                Text(
                    "Limite de ${CompanySearchEngine.MAX_CANDIDATES} entreprises atteinte : les plus grandes ont été " +
                        "gardées. Pour une liste complète, réduisez la zone ou augmentez la taille minimale.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (run?.state == RunState.RUNNING) {
                    OutlinedButton(onClick = onCancel) { Text("Arrêter") }
                } else {
                    Button(onClick = onStart, enabled = state.canSearch) {
                        Text(if (run == null) "Lancer la recherche" else "Relancer la recherche")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoringCard(
    state: ResultsUiState,
    onLoadEstimate: () -> Unit,
    onScore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val load by rememberUpdatedState(onLoadEstimate)
    LaunchedEffect(state.kept.size) { load() }
    val estimate = state.estimate
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Noter avec l'IA", style = MaterialTheme.typography.titleMedium)
            val batch = estimate?.companies ?: minOf(state.kept.size, ScoringEngine.BATCH_SIZE)
            Text(
                "${state.kept.size} entreprises restent à noter. L'IA note d'abord les $batch plus prometteuses " +
                    "(taille, recrutement en cours, distance), chaque note étant contre-vérifiée. Trie-les, puis " +
                    "lance la suite seulement si tu le souhaites.",
            )
            if (estimate != null) {
                Text(
                    estimate.maxTotalUsd?.let {
                        "Coût estimé : au plus ${"%.2f".format(
                            it,
                        )} \$ (budget ${"%.2f".format(estimate.budgetUsd)} \$, " +
                            "déjà dépensé ${"%.2f".format(estimate.spentUsd)} \$)."
                    }
                        ?: "Coût inconnu pour ce modèle : le budget de la campagne ne peut pas être contrôlé. " +
                        "Surveille ta consommation chez ton fournisseur d'IA.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(onClick = onScore) {
                Text(
                    if (state.run?.phase ==
                        SearchPhase.SCORE
                    ) {
                        "Noter les $batch suivantes"
                    } else {
                        "Noter les $batch meilleures"
                    },
                )
            }
        }
    }
}

@Composable
private fun RejectionsCard(
    rejections: Map<io.github.lefsurgith.target.core.model.company.RejectionReason, Int>,
    modifier: Modifier = Modifier,
) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Écartées par les filtres", style = MaterialTheme.typography.titleMedium)
            rejections.forEach { (reason, count) ->
                Row {
                    Text(reason.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("$count", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ScoredOutCard(items: List<ScoredOutCompany>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Écartées par l'IA (${items.size})", style = MaterialTheme.typography.titleMedium)
            items.groupingBy { it.cause }.eachCount().entries.sortedByDescending { it.value }.forEach { (cause, n) ->
                Row {
                    Text(cause.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("$n", style = MaterialTheme.typography.bodyMedium)
                }
            }
            TextButton(onClick = { open = !open }) { Text(if (open) "Masquer le détail" else "Voir le détail") }
            if (open) {
                items.forEach { item ->
                    HorizontalDivider()
                    Text(
                        "${item.company.legalName} · ${item.score}/100 · ${item.cause.label}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    item.why.take(3).forEach {
                        Text("- $it", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun KeptRow(item: KeptCompany, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val place = listOfNotNull(item.establishment.city, item.distanceKm?.let { "${it.roundToInt()} km" })
                .joinToString(" · ")
            CompanyHeader(item.company.siren, item.company.legalName, subtitle = place, logoSize = 40.dp)
            Text(
                listOfNotNull(
                    item.company.naf,
                    EmployeeBand.fromCode(item.company.sizeBand)?.label,
                    "SIREN ${item.company.siren}",
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
    }
}
