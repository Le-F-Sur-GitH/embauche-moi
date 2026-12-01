package io.github.lefsurgith.target.feature.swipe

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.LoadingState

@Composable
internal fun SwipeHomeEntry(
    onOpenDeck: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SwipeHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when {
        state.loading -> LoadingState("Chargement", modifier)

        state.campaigns.isEmpty() -> EmptyState(
            icon = Icons.Filled.ThumbUp,
            title = "Rien à trier",
            message = "Lancez une recherche puis la notation depuis une campagne : " +
                "les entreprises proposées arriveront ici.",
            modifier = modifier,
        )

        else -> LazyColumn(
            modifier,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.campaigns, key = { it.first.id }) { (campaign, count) ->
                Card(Modifier.fillMaxWidth().clickable { onOpenDeck(campaign.id) }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(campaign.name, style = MaterialTheme.typography.titleMedium)
                        Text("$count entreprises à trier", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
