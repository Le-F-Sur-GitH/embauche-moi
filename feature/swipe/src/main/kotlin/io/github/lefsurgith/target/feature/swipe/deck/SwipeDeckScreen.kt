package io.github.lefsurgith.target.feature.swipe.deck

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.SwipeCard
import io.github.lefsurgith.target.core.designsystem.component.CompanyLogo
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.InfoChip
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.designsystem.component.ScoreRing
import io.github.lefsurgith.target.core.designsystem.component.plural
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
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
    // Number of cards when the deck opened, for the progress bar.
    var initial by rememberSaveable { mutableIntStateOf(0) }
    if (state.cards.size > initial) initial = state.cards.size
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

        else -> Column(
            modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.suggestions.forEach { suggestion ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(suggestion.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { viewModel.applySuggestion(suggestion) }) { Text("Appliquer") }
                    }
                }
            }
            DeckProgress(left = state.cards.size, total = initial)
            val card = state.cards.first()
            val swipeState = rememberSwipeCardState(card.company.siren)
            val scope = rememberCoroutineScope()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // The next company waits underneath: the deck has depth and the next card is no surprise.
                state.cards.getOrNull(1)?.let { next ->
                    key(next.company.siren) {
                        Card(
                            Modifier.fillMaxSize().padding(top = 40.dp).scale(0.94f).alpha(0.85f),
                            shape = MaterialTheme.shapes.extraLarge,
                        ) { CardContent(next, next.company.naf?.let { state.nafLabels[it] }, scrollable = false) }
                    }
                }
                key(card.company.siren) {
                    SwipeableCard(
                        key = card.company.siren,
                        onKeep = { viewModel.keep(card.company.siren) },
                        onReject = { viewModel.reject(card.company.siren) },
                        onDetails = { onOpenDetails(campaignId, card.company.siren) },
                        state = swipeState,
                        modifier = Modifier.fillMaxSize().padding(bottom = 24.dp),
                    ) {
                        CardContent(card, card.company.naf?.let { state.nafLabels[it] })
                    }
                }
            }
            ActionBar(
                canUndo = state.lastSwiped != null,
                onReject = {
                    scope.launch {
                        swipeState.fling(SwipeDecision.REJECT)
                        viewModel.reject(card.company.siren)
                    }
                },
                onKeep = {
                    scope.launch {
                        swipeState.fling(SwipeDecision.KEEP)
                        viewModel.keep(card.company.siren)
                    }
                },
                onUndo = viewModel::undo,
                onDetails = { onOpenDetails(campaignId, card.company.siren) },
                onExclude = { viewModel.excludeForever(card.company.siren) },
            )
            Spacer(Modifier.size(4.dp))
        }
    }
    state.pendingGroup?.let { (_, conflict) ->
        AlertDialog(
            onDismissRequest = viewModel::cancelGroup,
            title = { Text("Même groupe") },
            text = {
                Text(
                    "Vous avez déjà retenu ${conflict.otherLegalName}, du même groupe. " +
                        "Deux candidatures dans un même " +
                        "groupe peuvent arriver au même service RH.",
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

@Composable
private fun DeckProgress(left: Int, total: Int, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "${plural(left, "entreprise")} à trier",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (total > 1) {
            LinearProgressIndicator(
                progress = { (total - left).toFloat() / total },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
        }
    }
}

/** Big round buttons, the same decisions as the gestures. */
@Composable
private fun ActionBar(
    canUndo: Boolean,
    onReject: () -> Unit,
    onKeep: () -> Unit,
    onUndo: () -> Unit,
    onDetails: () -> Unit,
    onExclude: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundAction(Icons.Filled.Refresh, "Annuler le dernier choix", 48.dp, enabled = canUndo, onClick = onUndo)
        RoundAction(
            Icons.Filled.Close,
            "Écarter",
            68.dp,
            tint = TargetTheme.extra.discard,
            border = TargetTheme.extra.discard,
            onClick = onReject,
        )
        RoundAction(
            Icons.Filled.Check,
            "Retenir",
            68.dp,
            tint = TargetTheme.extra.onKeep,
            container = TargetTheme.extra.keep,
            onClick = onKeep,
        )
        Box {
            RoundAction(Icons.Filled.MoreVert, "Plus d'actions", 48.dp, onClick = { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Voir la fiche détaillée") },
                    leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                    onClick = {
                        menu = false
                        onDetails()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Exclure définitivement", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    onClick = {
                        menu = false
                        onExclude()
                    },
                )
            }
        }
    }
}

@Composable
private fun RoundAction(
    icon: ImageVector,
    label: String,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    border: Color? = null,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = container,
        contentColor = tint,
        shadowElevation = if (enabled) 3.dp else 0.dp,
        border = border?.let { BorderStroke(2.dp, it) },
        modifier = modifier.size(size).alpha(if (enabled) 1f else 0.4f).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.45f))
        }
    }
}

/** Position of the top card; buttons use [fling] so a decision always looks the same. */
@Stable
internal class SwipeCardState {
    val offsetX = Animatable(0f)
    val offsetY = Animatable(0f)
    var width = 1000f

    suspend fun fling(decision: SwipeDecision) {
        when (decision) {
            SwipeDecision.KEEP -> offsetX.animateTo(width * 1.4f, tween(FLING_MS))
            SwipeDecision.REJECT -> offsetX.animateTo(-width * 1.4f, tween(FLING_MS))
            SwipeDecision.DETAILS -> Unit
        }
    }

    suspend fun reset() {
        offsetX.animateTo(0f)
        offsetY.animateTo(0f)
    }
}

@Composable
internal fun rememberSwipeCardState(key: Any): SwipeCardState = remember(key) { SwipeCardState() }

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
    state: SwipeCardState = rememberSwipeCardState(key),
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { THRESHOLD_DP.dp.toPx() }
    BoxWithConstraints(modifier) {
        state.width = constraints.maxWidth.toFloat()
        val progress = (state.offsetX.value / threshold).coerceIn(-1f, 1f)
        Card(
            Modifier
                .fillMaxSize()
                .testTag(SWIPE_CARD_TAG)
                .offset { IntOffset(state.offsetX.value.roundToInt(), state.offsetY.value.roundToInt()) }
                .graphicsLayer { rotationZ = state.offsetX.value / 30f }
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
                                when (
                                    val decision = swipeDecision(
                                        state.offsetX.value,
                                        state.offsetY.value,
                                        threshold,
                                    )
                                ) {
                                    SwipeDecision.KEEP, SwipeDecision.REJECT -> {
                                        state.fling(decision)
                                        if (decision == SwipeDecision.KEEP) onKeep() else onReject()
                                    }

                                    SwipeDecision.DETAILS -> {
                                        state.reset()
                                        onDetails()
                                    }

                                    null -> state.reset()
                                }
                            }
                        },
                        onDragCancel = { scope.launch { state.reset() } },
                    ) { change, drag ->
                        change.consume()
                        scope.launch {
                            state.offsetX.snapTo(state.offsetX.value + drag.x)
                            state.offsetY.snapTo(state.offsetY.value + drag.y)
                        }
                    }
                },
            shape = MaterialTheme.shapes.extraLarge,
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        ) {
            Box {
                content()
                if (progress > 0f) Stamp("GARDER", TargetTheme.extra.keep, -12f, progress)
                if (progress < 0f) Stamp("ÉCARTER", TargetTheme.extra.discard, 12f, -progress)
            }
        }
    }
}

@Composable
private fun BoxScope.Stamp(text: String, color: Color, angle: Float, strength: Float) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Black,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 190.dp)
            .alpha(strength)
            .rotate(angle)
            .border(3.dp, color, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

internal const val SWIPE_CARD_TAG = "swipe-card"
private const val THRESHOLD_DP = 120
private const val FLING_MS = 220

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardContent(card: SwipeCard, nafLabel: String?, scrollable: Boolean = true) {
    val uri = LocalUriHandler.current
    val c = card.company
    val scroll = rememberScrollState()
    Column(
        Modifier.padding(20.dp).let { if (scrollable) it.verticalScroll(scroll) else it },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CompanyLogo(c.siren, c.legalName, size = 64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    c.legalName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                (nafLabel ?: c.naf)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ScoreRing(card.score.score, size = 58.dp)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val place = listOfNotNull(card.establishment.city, card.distanceKm?.let { "${it.roundToInt()} km" })
                .joinToString(" · ")
            if (place.isNotEmpty()) InfoChip(place, icon = Icons.Filled.Place)
            EmployeeBand.fromCode(c.sizeBand)?.let { InfoChip(it.label, icon = Icons.Filled.AccountBox) }
            if (c.isPublic) InfoChip("Public", icon = Icons.Filled.Build)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Pourquoi elle", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        card.score.reasons.take(4).forEach { reason ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = TargetTheme.extra.keep,
                    modifier = Modifier.size(20.dp).padding(top = 2.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(reason.text, style = MaterialTheme.typography.bodyMedium)
                    sourceLabel(reason.sourceUrl)?.let { label ->
                        Text(
                            "Source : $label",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { uri.openUri(reason.sourceUrl) },
                        )
                    }
                }
            }
        }
        if (card.score.redFlags.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            "Points d'attention",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    card.score.redFlags.forEach {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                Icons.Filled.Person,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Interlocuteur visé : ${card.score.targetService}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "exemple.fr/carrieres" instead of a long raw URL. */
private fun sourceLabel(url: String): String? {
    if (!url.startsWith("https://") && !url.startsWith("http://")) return null
    return url.substringAfter("://").removePrefix("www.").trimEnd('/').take(48)
}
