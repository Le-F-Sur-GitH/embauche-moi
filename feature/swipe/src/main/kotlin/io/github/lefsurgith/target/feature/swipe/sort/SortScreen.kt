package io.github.lefsurgith.target.feature.swipe.sort

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.CompanyLogo
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.HiringMachine
import io.github.lefsurgith.target.core.designsystem.theme.Blue
import io.github.lefsurgith.target.core.designsystem.theme.Ink
import io.github.lefsurgith.target.core.designsystem.theme.InkMuted
import io.github.lefsurgith.target.core.designsystem.theme.InkSoft
import io.github.lefsurgith.target.core.designsystem.theme.MintDeep
import io.github.lefsurgith.target.core.designsystem.theme.MintInk
import io.github.lefsurgith.target.core.designsystem.theme.Navy
import io.github.lefsurgith.target.core.designsystem.theme.NavyCard
import io.github.lefsurgith.target.core.designsystem.theme.NavyLine
import io.github.lefsurgith.target.core.designsystem.theme.NavyRaised
import io.github.lefsurgith.target.core.designsystem.theme.NavySelected
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import kotlin.math.roundToInt

@Composable
internal fun SortEntry(
    onOpenDeck: (Long) -> Unit,
    onOpenDetails: (Long, String) -> Unit,
    onOpenApplications: () -> Unit,
    onOpenHome: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SortViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SortScreen(
        state = state,
        onToggle = viewModel::toggle,
        onToggleAll = viewModel::toggleAll,
        onFilter = viewModel::setFilter,
        onApply = viewModel::apply,
        onConfirmationDismiss = viewModel::consumeApplied,
        onOpenDeck = onOpenDeck,
        onOpenDetails = onOpenDetails,
        onOpenApplications = onOpenApplications,
        onOpenHome = onOpenHome,
        modifier = modifier,
    )
}

@Composable
internal fun SortScreen(
    state: SortUiState,
    onToggle: (SortRow) -> Unit,
    onToggleAll: () -> Unit,
    onFilter: (SortFilter) -> Unit,
    onApply: () -> Unit,
    onConfirmationDismiss: () -> Unit,
    onOpenDeck: (Long) -> Unit,
    onOpenDetails: (Long, String) -> Unit,
    onOpenApplications: () -> Unit,
    onOpenHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val consume by rememberUpdatedState(onConfirmationDismiss)
    LaunchedEffect(state.applied) {
        if (state.applied != null) {
            kotlinx.coroutines.delay(6_000)
            consume()
        }
    }
    Box(modifier.fillMaxSize().background(Navy)) {
        if (!state.loading && state.total == 0 && state.applied == null) {
            Empty(onOpenHome)
            return@Box
        }
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${state.total} entreprises notées",
                        color = InkMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Tri",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics {
                            heading()
                        },
                    )
                }
                TextButton(onClick = onToggleAll) {
                    Text(
                        if (state.rows.isNotEmpty() &&
                            state.rows.all { it.checked }
                        ) {
                            "Tout décocher"
                        } else {
                            "Tout cocher"
                        },
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SortFilter.entries) { f ->
                    val on = f == state.filter
                    Text(
                        f.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (on) Color.White else InkSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) Blue else NavyCard)
                            .border(1.dp, if (on) Blue else NavyLine, RoundedCornerShape(50))
                            .clickable(role = Role.RadioButton) { onFilter(f) }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
                state.deckCampaignId?.let { id ->
                    item {
                        Text(
                            "Une par une",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, NavyLine, RoundedCornerShape(50))
                                .clickable(role = Role.Button) { onOpenDeck(id) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.rows, key = { it.key }) { row ->
                    SortRowItem(
                        row,
                        onToggle = { onToggle(row) },
                        onDetails = { onOpenDetails(row.campaignId, row.card.company.siren) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Navy.copy(alpha = 0f), Navy, Navy)))
                .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = state.applied,
                transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() },
                label = "apply",
            ) { applied ->
                if (applied == null) {
                    GradientButton(
                        onClick = onApply,
                        enabled = state.selected > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                        Text("Postuler aux ${state.selected}")
                    }
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(MintDeep)
                            .clickable(onClick = onOpenApplications)
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "$applied lettres en route, grand fou · Voir",
                            color = MintInk,
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
            Text(
                "Tu relis avant l'envoi. Rien ne part sans toi.",
                color = InkMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SortRowItem(row: SortRow, onToggle: () -> Unit, onDetails: () -> Unit, modifier: Modifier = Modifier) {
    val card = row.card
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val border by animateColorAsState(if (row.checked) Blue else NavyLine, label = "border")
    val bg by animateColorAsState(if (row.checked) Color(0xFF11204A) else NavyCard, label = "bg")
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .combinedClickable(
                role = Role.Checkbox,
                onClickLabel = if (row.checked) "Décocher" else "Cocher",
                onLongClickLabel = "Voir pourquoi elle",
                onLongClick = onDetails,
                onClick = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onToggle()
                },
            )
            .semantics { stateDescription = if (row.checked) "Cochée" else "Décochée" }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CompanyLogo(card.company.siren, card.company.legalName, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                card.company.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    card.establishment.city,
                    card.distanceKm?.let { "${it.roundToInt()} km" },
                    EmployeeBand.fromCode(card.company.sizeBand)?.label,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ScoreBadge(card.score.score)
        CheckBox(row.checked)
    }
}

@Composable
private fun ScoreBadge(score: Int) {
    val (fg, bg) = when {
        score >= 80 -> MintInk to MintDeep
        score >= 60 -> Color(0xFFD6E4FF) to NavySelected
        else -> Color(0xFFC2C9DE) to NavyRaised
    }
    Text(
        "$score",
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        textAlign = TextAlign.Center,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun CheckBox(checked: Boolean) {
    val pop by animateFloatAsState(
        if (checked) 1f else 0.85f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pop",
    )
    Box(
        Modifier
            .size(26.dp)
            .scale(pop)
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) Blue else Color.Transparent)
            .border(1.5.dp, if (checked) Blue else Color(0xFF45527A), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(checked, enter = scaleIn(spring(Spring.DampingRatioMediumBouncy)), exit = fadeOut()) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Empty(onOpenHome: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HiringMachine(Modifier.fillMaxWidth().padding(horizontal = 24.dp).size(220.dp).clip(RoundedCornerShape(24.dp)))
        Text(
            "Rien à trier pour l'instant",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            "Lance la machine depuis l'accueil : les entreprises arrivent ici, déjà cochées.",
            color = InkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        GradientButton(onClick = onOpenHome, modifier = Modifier.padding(top = 20.dp)) { Text("Aller à l'accueil") }
    }
}
