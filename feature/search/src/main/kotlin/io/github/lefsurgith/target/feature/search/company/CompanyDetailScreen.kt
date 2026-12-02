package io.github.lefsurgith.target.feature.search.company

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.CompanyDetail
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.CompanyLogo
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.InfoChip
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.designsystem.component.SectionTitle
import io.github.lefsurgith.target.core.designsystem.theme.InkMuted
import io.github.lefsurgith.target.core.designsystem.theme.InkSoft
import io.github.lefsurgith.target.core.designsystem.theme.TargetTheme
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.company.CompanyExcerpt
import io.github.lefsurgith.target.core.model.company.SiteStatus
import kotlin.math.roundToInt

@Composable
internal fun CompanyDetailEntry(modifier: Modifier = Modifier, viewModel: CompanyDetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CompanyDetailScreen(state, modifier)
}

@Composable
internal fun CompanyDetailScreen(state: CompanyDetailUiState, modifier: Modifier = Modifier) {
    val detail = state.detail
    when {
        state.loading -> LoadingState("Chargement de la fiche", modifier)

        detail == null -> EmptyState(
            icon = Icons.Filled.Warning,
            title = "Entreprise introuvable",
            message = "Relance la recherche.",
            modifier = modifier,
        )

        else -> LazyColumn(
            modifier,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Identity(detail) }
            item { SiteCard(detail) }
            if (detail.excerpts.isNotEmpty()) {
                item { SectionTitle("Ce que dit leur site") }
                items(detail.excerpts, key = { it.id }) { ExcerptCard(it) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Identity(detail: CompanyDetail, modifier: Modifier = Modifier) {
    val c = detail.company
    val e = detail.establishment
    Column(
        modifier
            .fillMaxWidth()
            .background(TargetTheme.extra.glow, RoundedCornerShape(28.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CompanyLogo(c.siren, c.displayName, size = 64.dp)
            Column(Modifier.weight(1f)) {
                Text(c.displayName, style = MaterialTheme.typography.headlineSmall)
                if (c.displayName != c.legalName) {
                    Text(c.legalName, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            detail.distanceKm?.let { InfoChip("${it.roundToInt()} km") }
            EmployeeBand.fromCode(c.sizeBand)?.let { InfoChip(it.label) }
            c.naf?.let { InfoChip("NAF $it") }
            c.creationDate?.let { InfoChip("Créée le $it") }
        }
        e?.address?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = InkSoft) }
        Text("SIREN ${c.siren}", style = MaterialTheme.typography.bodySmall, color = InkMuted)
    }
}

@Composable
private fun SiteCard(detail: CompanyDetail, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Site officiel", style = MaterialTheme.typography.titleMedium)
            Text(detail.siteStatus?.label ?: "Pas encore vérifié")
            detail.site?.let { site -> Link(site, onOpen = { uri.openUri(site) }) }
            if (detail.siteStatus == SiteStatus.VALIDATED_NAME) {
                Text(
                    "Validé par le nom et l'adresse, sans SIREN sur le site : aucun envoi automatique.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            detail.siteEvidenceUrl?.let { evidence ->
                Text("Preuve :", style = MaterialTheme.typography.bodySmall)
                Link(evidence, onOpen = { uri.openUri(evidence) })
            }
        }
    }
}

@Composable
private fun ExcerptCard(excerpt: CompanyExcerpt, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(excerpt.category.label, style = MaterialTheme.typography.titleMedium)
            Text(
                excerpt.text.take(PREVIEW),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
            Link(excerpt.url, onOpen = { uri.openUri(excerpt.url) })
        }
    }
}

/** Only web links are opened (data from websites is untrusted). */
@Composable
private fun Link(url: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val safe = url.startsWith("https://") || url.startsWith("http://")
    Text(
        url,
        style = MaterialTheme.typography.bodySmall,
        color = if (safe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        textDecoration = if (safe) TextDecoration.Underline else null,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (safe) modifier.clickable(onClick = onOpen) else modifier,
    )
}

private const val PREVIEW = 600
