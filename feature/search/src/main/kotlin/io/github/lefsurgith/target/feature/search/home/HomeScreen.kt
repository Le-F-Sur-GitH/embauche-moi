package io.github.lefsurgith.target.feature.search.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.BrandMark
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.SunTag
import io.github.lefsurgith.target.core.designsystem.component.Wordmark
import io.github.lefsurgith.target.core.designsystem.theme.BlueDeep
import io.github.lefsurgith.target.core.designsystem.theme.BlueLight
import io.github.lefsurgith.target.core.designsystem.theme.BlueSky
import io.github.lefsurgith.target.core.designsystem.theme.Bricolage
import io.github.lefsurgith.target.core.designsystem.theme.Coral
import io.github.lefsurgith.target.core.designsystem.theme.Ink
import io.github.lefsurgith.target.core.designsystem.theme.InkMuted
import io.github.lefsurgith.target.core.designsystem.theme.Mint
import io.github.lefsurgith.target.core.designsystem.theme.Navy
import io.github.lefsurgith.target.core.designsystem.theme.NavyCard
import io.github.lefsurgith.target.core.designsystem.theme.NavyLine
import io.github.lefsurgith.target.core.designsystem.theme.NavyRaised
import io.github.lefsurgith.target.core.designsystem.theme.Sun
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import io.github.lefsurgith.target.feature.search.SetupStep
import io.github.lefsurgith.target.feature.search.SetupTarget

@Composable
internal fun HomeEntry(
    onOpenOnboarding: () -> Unit,
    onOpenProgress: (Long) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenSort: () -> Unit,
    onOpenApplications: () -> Unit,
    onOpenSearches: () -> Unit,
    onOpenSetup: (SetupTarget) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigate by viewModel.navigate.collectAsStateWithLifecycle()
    val progress by rememberUpdatedState(onOpenProgress)
    val onboarding by rememberUpdatedState(onOpenOnboarding)
    var setupShown by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(false)
    }
    LaunchedEffect(state.needsSetup) {
        if (state.needsSetup && !setupShown) {
            setupShown = true
            onboarding()
        }
    }
    val editor by rememberUpdatedState(onOpenEditor)
    LaunchedEffect(navigate) {
        when (val n = navigate) {
            is HomeNavigation.Progress -> progress(n.campaignId)
            is HomeNavigation.Editor -> editor(n.campaignId)
            null -> return@LaunchedEffect
        }
        viewModel.consumeNavigation()
    }
    HomeScreen(
        state = state,
        onLaunch = viewModel::launch,
        onMore = viewModel::more,
        onOpenProgress = viewModel::openProgress,
        onEditSearch = viewModel::editSearch,
        onOpenSort = onOpenSort,
        onOpenApplications = onOpenApplications,
        onOpenSearches = onOpenSearches,
        onOpenSetup = onOpenSetup,
        onOpenProfile = onOpenProfile,
        onOpenSettings = onOpenSettings,
        onMessageConsume = viewModel::consumeMessage,
        modifier = modifier,
    )
}

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    onLaunch: () -> Unit,
    onMore: () -> Unit,
    onOpenProgress: () -> Unit,
    onEditSearch: () -> Unit,
    onOpenSort: () -> Unit,
    onOpenApplications: () -> Unit,
    onOpenSearches: () -> Unit,
    onOpenSetup: (SetupTarget) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onMessageConsume: () -> Unit,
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
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF16306E), Navy), radius = 1400f)),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Enter(0) { Header(onOpenProfile, onOpenSettings) } }
            item {
                Enter(1) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            buildAnnotatedString {
                                append("Prêt à te faire ")
                                withStyle(SpanStyle(color = Sun)) { append("embaucher") }
                                append(" ?")
                            },
                            style = MaterialTheme.typography.headlineLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text("Un appui, on s'occupe du reste.", color = InkMuted)
                    }
                }
            }
            item { Enter(2) { SearchCard(state, onLaunch, onMore, onOpenProgress, onEditSearch, onOpenSearches) } }
            if (state.counts.toSort > 0) {
                item { Enter(3) { ReadyCard(state.counts.toSort, onOpenSort) } }
            }
            item { Enter(4) { Stats(state.counts, onOpenApplications) } }
            state.missing.forEachIndexed { i, step ->
                item(key = step.title) { Enter(5 + i) { MissingRow(step, onClick = { onOpenSetup(step.target) }) } }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** Items slide up and fade in, one after the other. */
@Composable
private fun Enter(index: Int, content: @Composable () -> Unit) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60L * index)
        anim.animateTo(1f, tween(500))
    }
    Box(
        Modifier.graphicsLayer {
            alpha = anim.value
            translationY = (1 - anim.value) * 40f
        },
    ) { content() }
}

@Composable
private fun Header(onOpenProfile: () -> Unit, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BrandMark(36.dp)
        Spacer(Modifier.width(10.dp))
        Wordmark(Modifier.weight(1f))
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Paramètres", tint = InkMuted)
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(NavyRaised)
                .border(1.dp, NavyLine, CircleShape)
                .clickable(onClickLabel = "Ouvrir le profil", onClick = onOpenProfile),
            contentAlignment = Alignment.Center,
        ) {
            Text("Moi", style = MaterialTheme.typography.labelSmall, color = Ink)
        }
    }
}

@Composable
private fun SearchCard(
    state: HomeUiState,
    onLaunch: () -> Unit,
    onMore: () -> Unit,
    onOpenProgress: () -> Unit,
    onEditSearch: () -> Unit,
    onOpenSearches: () -> Unit,
) {
    val campaign = state.campaign
    val pipeline = state.pipeline
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(NavyCard)
            .border(1.dp, NavyLine, RoundedCornerShape(28.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "MA RECHERCHE",
                    style = MaterialTheme.typography.labelMedium,
                    color = BlueLight,
                    letterSpacing = 1.sp,
                )
                Text(
                    campaign?.let(::jobsTitle) ?: "Dis-moi ce que tu cherches",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(campaign?.let(::whereText) ?: "Contrat, métier, zone : 1 minute.", color = InkMuted)
            }
            IconButton(onClick = onEditSearch) {
                Icon(Icons.Filled.Edit, contentDescription = "Modifier la recherche", tint = Ink)
            }
        }
        when {
            campaign == null -> GradientButton(onClick = onEditSearch, modifier = Modifier.fillMaxWidth()) {
                Text("Créer ma recherche")
            }

            pipeline?.running == true -> {
                val fraction by animateFloatAsState(pipeline.fraction, tween(600), label = "fraction")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = BlueSky,
                        trackColor = NavyRaised,
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "La machine tourne : ${(pipeline.fraction * 100).toInt()} %",
                            color = InkMuted,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenProgress) { Text("Voir") }
                    }
                }
            }

            campaign.status != CampaignStatus.READY -> GradientButton(
                onClick = onEditSearch,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Finir de régler ma recherche") }

            (pipeline?.remaining ?: 0) > 0 && (pipeline?.scored ?: 0) > 0 -> Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GradientButton(onClick = onMore, modifier = Modifier.fillMaxWidth(), breathing = true) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                    Text("100 de plus")
                }
                Text(
                    "${pipeline?.remaining} entreprises encore en réserve, les meilleures d'abord.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                )
                TextButton(onClick = onLaunch) { Text("Nouvelle recherche", color = BlueLight) }
            }

            else -> GradientButton(onClick = onLaunch, modifier = Modifier.fillMaxWidth(), breathing = true) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                Text("C'est parti")
            }
        }
        pipeline?.error?.let { Text(it, color = Coral, style = MaterialTheme.typography.bodyMedium) }
        TextButton(onClick = onOpenSearches, contentPadding = PaddingValues(0.dp)) {
            Text("Toutes mes recherches", color = BlueLight)
        }
    }
}

@Composable
private fun ReadyCard(count: Int, onClick: () -> Unit) {
    val shown by animateIntAsState(count, tween(900), label = "count")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(BlueDeep, BlueSky)))
            .clickable(onClickLabel = "Ouvrir le tri", onClick = onClick)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("$shown", fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold, fontSize = 46.sp, color = Color.White)
        Column(Modifier.weight(1f)) {
            Text("prêtes au tri", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text("Déjà cochées pour toi", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFE4EEFF))
        }
        SunTag("Go !", tilt = 6f)
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.White)
    }
}

@Composable
private fun Stats(counts: HomeCounts, onOpen: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stat(counts.toSend, "À envoyer", Ink, onOpen, Modifier.weight(1f))
        Stat(counts.sent, "Envoyées", Ink, onOpen, Modifier.weight(1f))
        Stat(counts.replies, "Réponses", Sun, onOpen, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(value: Int, label: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shown by animateIntAsState(value, tween(900), label = label)
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(NavyCard)
            .border(1.dp, NavyLine, RoundedCornerShape(20.dp))
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("$shown", fontFamily = Bricolage, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkMuted)
    }
}

@Composable
private fun MissingRow(step: SetupStep, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(NavyCard)
            .border(1.dp, NavyLine, RoundedCornerShape(20.dp))
            .clickable(onClickLabel = step.title, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFF8A3D)))
        Column(Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.titleSmall)
            Text(step.hint, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        }
        Text("Faire", color = Mint, style = MaterialTheme.typography.labelLarge)
    }
}

private fun jobsTitle(campaign: Campaign): String {
    val c = campaign.criteria
    val jobs = c.romeJobs.map { it.label.substringBefore(" / ").substringBefore(" (") } + c.freeJobTitles
    val contract = c.contracts.joinToString(", ") { it.label }
    return listOf(contract, jobs.firstOrNull()).filterNotNull().filter(String::isNotBlank).joinToString(" · ")
        .ifBlank { campaign.name } + if (jobs.size > 1) " +${jobs.size - 1}" else ""
}

private fun whereText(campaign: Campaign): String {
    val c = campaign.criteria
    val zone = c.zones.joinToString(" · ") { it.label }.ifBlank { "Zone à choisir" }
    return if (c.allSectors) "$zone · tous secteurs" else zone
}
