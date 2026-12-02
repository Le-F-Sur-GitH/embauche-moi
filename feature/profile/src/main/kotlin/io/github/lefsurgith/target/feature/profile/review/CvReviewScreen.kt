package io.github.lefsurgith.target.feature.profile.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import io.github.lefsurgith.target.core.designsystem.component.BrandCard
import io.github.lefsurgith.target.core.designsystem.component.EmptyState
import io.github.lefsurgith.target.core.designsystem.component.GradientButton
import io.github.lefsurgith.target.core.designsystem.component.LoadingState
import io.github.lefsurgith.target.core.designsystem.component.SectionTitle
import io.github.lefsurgith.target.core.model.cv.CvParsed
import io.github.lefsurgith.target.core.model.cv.Education
import io.github.lefsurgith.target.core.model.cv.Experience

@Composable
internal fun CvReviewEntry(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CvReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CvReviewScreen(
        state = state,
        onEdit = viewModel::edit,
        onSave = viewModel::saveDraft,
        onValidate = viewModel::validate,
        onReanalyze = viewModel::reanalyze,
        onBack = onBack,
        onMessageConsume = viewModel::consumeMessage,
        modifier = modifier,
    )
}

@Composable
internal fun CvReviewScreen(
    state: CvReviewUiState,
    onEdit: ((CvParsed) -> CvParsed) -> Unit,
    onSave: () -> Unit,
    onValidate: () -> Unit,
    onReanalyze: () -> Unit,
    onBack: () -> Unit,
    onMessageConsume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val consumeMessage by rememberUpdatedState(onMessageConsume)
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            consumeMessage()
        }
    }
    when {
        state.loading -> LoadingState("Chargement du CV", modifier)

        state.notFound -> EmptyState(
            icon = Icons.Filled.Warning,
            title = "CV introuvable",
            message = "Ce CV a été supprimé.",
            actionLabel = "Retour",
            onAction = onBack,
            modifier = modifier,
        )

        state.draft == null -> EmptyState(
            icon = Icons.Filled.Warning,
            title = "Pas encore analysé",
            message = "Lance l'analyse par l'IA pour extraire tes compétences et expériences.",
            actionLabel = if (state.busy) null else "Analyser",
            onAction = onReanalyze,
            modifier = modifier,
        )

        else -> Box(modifier.fillMaxSize()) {
            ReviewContent(state, state.draft, onEdit, onSave, onValidate, onReanalyze)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun ReviewContent(
    state: CvReviewUiState,
    draft: CvParsed,
    onEdit: ((CvParsed) -> CvParsed) -> Unit,
    onSave: () -> Unit,
    onValidate: () -> Unit,
    onReanalyze: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item {
            val validated = state.review?.validated == true && !state.dirty
            Text(
                if (validated) {
                    "Validé. Les lettres n'utiliseront que ces informations."
                } else {
                    "Vérifie chaque ligne, corrige ou supprime ce qui est faux. Seules les informations validées " +
                        "serviront aux lettres."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        val warnings = state.review?.warnings.orEmpty()
        if (warnings.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "À vérifier en priorité : introuvable tel quel dans ton CV",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        warnings.forEach {
                            Text("• ${it.section} : ${it.value}", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
        }

        item {
            ListSection("Compétences", draft.skills, onChange = { v -> onEdit { it.copy(skills = v) } })
        }
        item { ListSection("Outils et logiciels", draft.tools, onChange = { v -> onEdit { it.copy(tools = v) } }) }
        item { ListSection("Qualités", draft.softSkills, onChange = { v -> onEdit { it.copy(softSkills = v) } }) }
        item {
            ListSection("Certifications et habilitations", draft.certifications, onChange = { v ->
                onEdit { it.copy(certifications = v) }
            })
        }
        item { ListSection("Langues", draft.languages, onChange = { v -> onEdit { it.copy(languages = v) } }) }

        item { Heading("Expériences") }
        itemsIndexed(draft.experiences) { index, exp ->
            ExperienceCard(
                exp = exp,
                onChange = { updated -> onEdit { it.copy(experiences = it.experiences.replaceAt(index, updated)) } },
                onDelete = { onEdit { it.copy(experiences = it.experiences.removeAt(index)) } },
            )
        }
        item {
            TextButton(onClick = { onEdit { it.copy(experiences = it.experiences + Experience()) } }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(" Ajouter une expérience")
            }
        }

        item { Heading("Formation") }
        itemsIndexed(draft.education) { index, edu ->
            EducationCard(
                edu = edu,
                onChange = { updated -> onEdit { it.copy(education = it.education.replaceAt(index, updated)) } },
                onDelete = { onEdit { it.copy(education = it.education.removeAt(index)) } },
            )
        }
        item {
            TextButton(onClick = { onEdit { it.copy(education = it.education + Education()) } }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(" Ajouter une formation")
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(onClick = onValidate, enabled = state.canValidate, modifier = Modifier.fillMaxWidth()) {
                    Text("Valider ces informations")
                }
                OutlinedButton(
                    onClick = onSave,
                    enabled = state.dirty && !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Enregistrer sans valider")
                }
                TextButton(onClick = onReanalyze, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Relancer l'analyse (efface les modifications)")
                }
            }
        }
    }
}

/** One entry per line: simple to edit and fully accessible. */
@Composable
private fun ListSection(
    title: String,
    values: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = values.joinToString("\n"),
        onValueChange = { text -> onChange(text.split("\n")) },
        label = { Text("$title (une par ligne)") },
        minLines = 2,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun ExperienceCard(
    exp: Experience,
    onChange: (Experience) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    exp.title.ifBlank {
                        "Nouvelle expérience"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer l'expérience ${exp.title}")
                }
            }
            Field("Intitulé", exp.title, onChange = { onChange(exp.copy(title = it)) })
            Field("Entreprise", exp.company, onChange = { onChange(exp.copy(company = it)) })
            Field("Lieu", exp.location, onChange = { onChange(exp.copy(location = it)) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Début", exp.start, onChange = { onChange(exp.copy(start = it)) }, modifier = Modifier.weight(1f))
                Field("Fin", exp.end, onChange = { onChange(exp.copy(end = it)) }, modifier = Modifier.weight(1f))
            }
            Field("Missions", exp.description, onChange = { onChange(exp.copy(description = it)) }, singleLine = false)
        }
    }
}

@Composable
private fun EducationCard(
    edu: Education,
    onChange: (Education) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BrandCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    edu.degree.ifBlank {
                        "Nouvelle formation"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer la formation ${edu.degree}")
                }
            }
            Field("Diplôme", edu.degree, onChange = { onChange(edu.copy(degree = it)) })
            Field("École", edu.school, onChange = { onChange(edu.copy(school = it)) })
            Field("Année", edu.year, onChange = { onChange(edu.copy(year = it)) })
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        modifier = if (modifier == Modifier) Modifier.fillMaxWidth() else modifier,
    )
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    SectionTitle(text, modifier)
}

private fun <T> List<T>.replaceAt(index: Int, value: T): List<T> = toMutableList().also { it[index] = value }

private fun <T> List<T>.removeAt(index: Int): List<T> = toMutableList().also { it.removeAt(index) }
