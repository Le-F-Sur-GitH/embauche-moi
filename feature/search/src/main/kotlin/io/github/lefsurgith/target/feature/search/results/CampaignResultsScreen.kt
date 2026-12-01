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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.KeptCompany
import io.github.lefsurgith.target.core.data.search.CompanySearchEngine
import io.github.lefsurgith.target.core.data.search.RunState
import io.github.lefsurgith.target.core.data.search.SearchPhase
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
        onProposeAnyway = viewModel::proposeAnyway,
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
    onProposeAnyway: (String) -> Unit = {},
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
                val scoredAtAll = state.proposed + state.scored.size
                if (scoredAtAll > 0) {
                    item(key = "scoring-summary") {
                        ScoringSummary(state.proposed, state.scored, state.campaign?.threshold ?: 70)
                    }
                }
                if (state.scored.isNotEmpty()) {
                    item(key = "scored-title") {
                        Text(
                            "Notées, mais pas proposées au tri",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                        )
                    }
                    items(state.scored, key = { "scored-${it.company.siren}" }) { card ->
                        ScoredRow(card, state.campaign?.threshold ?: 70, onOpen = {
                            onOpenCompany(card.company.siren)
                        }, onPropose = {
                            onProposeAnyway(card.company.siren)
                        })
                    }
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
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                run == null -> Text(
                    if (state.canSearch) {
                        "Lancez la recherche : les entreprises correspondant aux critères seront collectées dans les " +
                            "registres officiels puis filtrées."
                    } else {
                        "Marquez d'abord la campagne comme prête."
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
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Noter avec l'IA", style = MaterialTheme.typography.titleMedium)
            val batch = estimate?.companies ?: minOf(state.kept.size, 100)
            Text(
                "${state.kept.size} entreprises restent à noter. L'IA note d'abord les $batch plus prometteuses " +
                    "(taille, recrutement en cours, distance), chaque note étant contre-vérifiée. Triez-les, puis " +
                    "lancez le paquet suivant seulement si vous le souhaitez.",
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
                        "Surveillez votre consommation chez votre fournisseur d'IA.",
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
    Card(modifier.fillMaxWidth()) {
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

/** Why the sorting deck has what it has: proposed, below the threshold, refused by the check, failed. */
@Composable
private fun ScoringSummary(
    proposed: Int,
    scored: List<io.github.lefsurgith.target.core.data.repository.SwipeCard>,
    threshold: Int,
    modifier: Modifier = Modifier,
) {
    val failed = scored.count { s -> s.score.reviewIssues.any { it.startsWith("Notation impossible") } }
    val refused = scored.count { s ->
        s.score.score >= threshold && s.score.reviewerModel != null && !s.score.reviewConfirmed &&
            s.score.reviewIssues.none { it.startsWith("Notation impossible") }
    }
    val below = scored.size - failed - refused
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Bilan de la notation", style = MaterialTheme.typography.titleMedium)
            Text(
                "• ${io.github.lefsurgith.target.core.designsystem.component.plural(
                    proposed,
                    "entreprise proposée",
                    "entreprises proposées",
                )} au tri",
            )
            if (below > 0) Text("• $below sous le seuil de $threshold / 100")
            if (refused > 0) Text("• $refused refusée(s) par la contre-vérification")
            if (failed > 0) {
                Text(
                    "• $failed impossible(s) à noter (voir la raison sur chaque entreprise)",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (proposed == 0 && scored.isNotEmpty()) {
                Text(
                    "Aucune entreprise n'est arrivée dans le tri. Regardez leurs notes ci-dessous : " +
                        "vous pouvez en ajouter " +
                        "au tri vous-même, ou baisser le seuil de la campagne pour les prochaines notations.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScoredRow(
    card: io.github.lefsurgith.target.core.data.repository.SwipeCard,
    threshold: Int,
    onOpen: () -> Unit,
    onPropose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val score = card.score
    val failure = score.reviewIssues.firstOrNull { it.startsWith("Notation impossible") }
    val why = when {
        failure != null -> failure

        score.score < threshold -> "Note sous le seuil de $threshold."

        !score.reviewConfirmed && score.reviewerModel != null ->
            "Refusée par la contre-vérification : " + score.reviewIssues.firstOrNull().orEmpty()

        else -> "Non retenue par l'IA."
    }
    Card(onClick = onOpen, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            io.github.lefsurgith.target.core.designsystem.component.CompanyHeader(
                card.company.siren,
                card.company.legalName,
                subtitle = why,
                logoSize = 40.dp,
            ) {
                if (failure ==
                    null
                ) {
                    io.github.lefsurgith.target.core.designsystem.component.ScoreRing(score.score, size = 44.dp)
                }
            }
            score.reasons.firstOrNull()?.let {
                Text(
                    it.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (failure == null) {
                TextButton(onClick = onPropose) { Text("Ajouter au tri") }
            }
        }
    }
}
