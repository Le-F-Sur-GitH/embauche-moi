package io.github.lefsurgith.target.feature.tracking

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lefsurgith.target.core.designsystem.component.LoadingState

/** Interview mode: everything to read before the call, on one screen. */
@Composable
internal fun InterviewEntry(modifier: Modifier = Modifier, viewModel: InterviewViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.loading) {
        LoadingState("Chargement", modifier)
        return
    }
    val sheet = state.sheet
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sheet == null) {
            Text("Aucune candidature pour cette entreprise.")
            return@Column
        }
        Text(
            sheet.legalName,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics {
                heading()
            },
        )
        if (state.busy) LinearProgressIndicator()
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val pitch = sheet.pitch
        if (pitch == null) {
            Button(onClick = viewModel::prepare, enabled = !state.busy) {
                Text("Préparer le pitch et mes points forts")
            }
        } else {
            Text("Pitch de 30 secondes", style = MaterialTheme.typography.titleMedium)
            Text(pitch, style = MaterialTheme.typography.bodyLarge)
            Text("Mes 3 points forts pour eux", style = MaterialTheme.typography.titleMedium)
            sheet.strengths.forEach {
                Text("• ${it.text}", style = MaterialTheme.typography.bodyLarge)
                Text("  Appui : ${it.evidence}", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = viewModel::prepare, enabled = !state.busy) { Text("Régénérer") }
        }
        HorizontalDivider()
        Text("Briefing", style = MaterialTheme.typography.titleMedium)
        Text(sheet.briefing ?: "Le briefing sera préparé avec le pitch.", style = MaterialTheme.typography.bodyMedium)
    }
}
