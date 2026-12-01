package io.github.lefsurgith.target.feature.swipe.deck

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.SwipeCard
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.company.DismissReason
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun SwipeDeckEntry(
    onOpenDetails: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SwipeDeckViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val campaignId = viewModel.campaignId
    when {
        state.loading -> LoadingState("Chargement des entreprises", modifier)

        state.cards.isEmpty() -> EmptyState(
            icon = Icons.Filled.ThumbUp,
            title = "Tout est trié",
            message = "Les entreprises retenues recevront une lettre à valider dans l'onglet Lettres.",
            actionLabel = if (state.lastSwiped != null) "Annuler le dernier choix" else null,
            onAction = viewModel::undo,
            modifier = modifier,
        )

        else -> Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.suggestions.forEach { suggestion ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(suggestion.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { viewModel.applySuggestion(suggestion) }) { Text("Appliquer") }
                    }
                }
            }
            Text("${state.cards.size} à trier", style = MaterialTheme.typography.labelLarge)
            val card = state.cards.first()
            DraggableCard(
                card = card,
                nafLabel = card.company.naf?.let { state.nafLabels[it] },
                onKeep = { viewModel.keep(card.company.siren) },
                onReject = { viewModel.reject(card.company.siren) },
                onDetails = { onOpenDetails(campaignId, card.company.siren) },
                modifier = Modifier.weight(1f),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                OutlinedButton(onClick = { viewModel.reject(card.company.siren) }) { Text("Écarter") }
                TextButton(onClick = viewModel::undo, enabled = state.lastSwiped != null) { Text("Annuler") }
                TextButton(onClick = { onOpenDetails(campaignId, card.company.siren) }) { Text("Détails") }
                Button(onClick = { viewModel.keep(card.company.siren) }) { Text("Retenir") }
            }
            TextButton(onClick = {
                viewModel.excludeForever(card.company.siren)
            }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Exclure définitivement", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    state.pendingGroup?.let { (_, conflict) ->
        AlertDialog(
            onDismissRequest = viewModel::cancelGroup,
            title = { Text("Même groupe") },
            text = {
                Text(
                    "Vous avez déjà retenu ${conflict.otherLegalName}, du même groupe. Deux candidatures dans un même groupe peuvent arriver au même service RH.",
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmGroup) { Text("Retenir quand même") } },
            dismissButton = { TextButton(onClick = viewModel::cancelGroup) { Text("Annuler") } },
        )
    }
    if (state.pendingDismiss != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelReject,
            title = { Text("Pourquoi l'écarter ? (facultatif)") },
            text = {
                Column {
                    DismissReason.entries.forEach { reason ->
                        Text(
                            reason.label,
                            Modifier.fillMaxWidth().clickable {
                                viewModel.confirmReject(reason)
                            }.padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmReject(null) }) { Text("Sans raison") } },
            dismissButton = { TextButton(onClick = viewModel::cancelReject) { Text("Annuler") } },
        )
    }
}

/** Drag right to keep, left to reject, up for details (spec 4.1); buttons and accessibility actions do the same. */
@Composable
private fun DraggableCard(
    card: SwipeCard,
    nafLabel: String?,
    onKeep: () -> Unit,
    onReject: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SwipeableCard(card.company.siren, onKeep, onReject, onDetails, modifier) { CardContent(card, nafLabel) }
}

/** What a released drag means; a short or diagonal drag means nothing (no accidental choice). */
internal fun swipeDecision(dx: Float, dy: Float, threshold: Float): SwipeDecision? = when {
    dx > threshold -> SwipeDecision.KEEP
    dx < -threshold -> SwipeDecision.REJECT
    dy < -threshold && abs(dx) < threshold -> SwipeDecision.DETAILS
    else -> null
}

internal enum class SwipeDecision { KEEP, REJECT, DETAILS }

@Composable
internal fun SwipeableCard(
    key: Any,
    onKeep: () -> Unit,
    onReject: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember(key) { Animatable(0f) }
    val offsetY = remember(key) { Animatable(0f) }
    val threshold = with(LocalDensity.current) { THRESHOLD_DP.dp.toPx() }
    Card(
        modifier
            .fillMaxWidth()
            .testTag(SWIPE_CARD_TAG)
            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
            .rotate(offsetX.value / 40f)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Retenir") {
                        onKeep()
                        true
                    },
                    CustomAccessibilityAction("Écarter") {
                        onReject()
                        true
                    },
                    CustomAccessibilityAction("Détails") {
                        onDetails()
                        true
                    },
                )
            }
            .pointerInput(key) {
                detectDragGestures(
                    onDragEnd = {
                        scope.launch {
                            when (swipeDecision(offsetX.value, offsetY.value, threshold)) {
                                SwipeDecision.KEEP -> onKeep()
                                SwipeDecision.REJECT -> onReject()
                                SwipeDecision.DETAILS -> onDetails()
                                null -> Unit
                            }
                            launch { offsetX.animateTo(0f) }
                            offsetY.animateTo(0f)
                        }
                    },
                ) { change, drag ->
                    change.consume()
                    scope.launch {
                        offsetX.snapTo(offsetX.value + drag.x)
                        offsetY.snapTo(offsetY.value + drag.y)
                    }
                }
            },
    ) {
        content()
    }
}

internal const val SWIPE_CARD_TAG = "swipe-card"
private const val THRESHOLD_DP = 120

@Composable
private fun CardContent(card: SwipeCard, nafLabel: String?) {
    val uri = LocalUriHandler.current
    val c = card.company
    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(c.legalName.take(2).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(c.legalName, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOfNotNull(
                        card.establishment.city,
                        card.distanceKm?.let {
                            "${it.roundToInt()} km"
                        },
                    ).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "${card.score.score}",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            listOfNotNull(nafLabel ?: c.naf, EmployeeBand.fromCode(c.sizeBand)?.label).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("Pourquoi elle", style = MaterialTheme.typography.titleMedium)
        card.score.reasons.take(3).forEach { reason ->
            Column {
                Text("• ${reason.text}")
                if (reason.sourceUrl.startsWith("https://") || reason.sourceUrl.startsWith("http://")) {
                    Text(
                        reason.sourceUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        maxLines = 1,
                        modifier = Modifier.clickable { uri.openUri(reason.sourceUrl) },
                    )
                }
            }
        }
        if (card.score.redFlags.isNotEmpty()) {
            Text(
                "Points d'attention",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
            )
            card.score.redFlags.forEach { Text("• $it", color = MaterialTheme.colorScheme.error) }
        }
        Text("Interlocuteur visé : ${card.score.targetService}", style = MaterialTheme.typography.bodySmall)
    }
}
