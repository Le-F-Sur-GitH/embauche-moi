package io.github.lefsurgith.target.feature.search.company

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.data.repository.CompanyDetail
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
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
            message = "Relancez la recherche de la campagne.",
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
                item {
                    Text(
                        "Extraits du site",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(detail.excerpts, key = { it.id }) { ExcerptCard(it) }
            }
        }
    }
}

@Composable
private fun Identity(detail: CompanyDetail, modifier: Modifier = Modifier) {
    val c = detail.company
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(c.legalName, style = MaterialTheme.typography.headlineSmall)
        if (c.displayName != c.legalName) Text(c.displayName, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val e = detail.establishment
        val place = listOfNotNull(e?.address, detail.distanceKm?.let { "${it.roundToInt()} km" }).joinToString(" · ")
        if (place.isNotEmpty()) Text(place, style = MaterialTheme.typography.bodyMedium)
        Text(
            listOfNotNull(
                "SIREN ${c.siren}",
                c.naf?.let { "NAF $it" },
                EmployeeBand.fromCode(c.sizeBand)?.label,
                c.creationDate?.let { "créée le $it" },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SiteCard(detail: CompanyDetail, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    Card(modifier.fillMaxWidth()) {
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
    Card(modifier.fillMaxWidth()) {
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
