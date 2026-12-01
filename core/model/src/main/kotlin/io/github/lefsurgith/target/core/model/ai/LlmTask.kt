package io.github.lefsurgith.target.core.model.ai

import kotlinx.serialization.Serializable

/** Every AI job of the app. Each one is assigned its own provider and model in Settings (spec 9.2). */
@Serializable
enum class LlmTask(val label: String) {
    CV_PARSE("Analyse du CV"),
    NAF_MAPPING("Correspondance secteurs NAF"),
    SITE_IDENTIFICATION("Identification du site officiel"),
    SCORING("Notation des entreprises"),
    SCORING_REVIEW("Contre-vérification de la notation"),
    LETTER_WRITE("Rédaction des lettres"),
    LETTER_CHECK("Contrôle des lettres"),
    REPLY_CLASSIFY("Classement des réponses"),
}

/** Which model runs a task, with an optional backup used on rate limits and outages (spec 9.2). */
@Serializable
data class TaskAssignment(
    val task: LlmTask,
    val provider: AiProviderId,
    val model: String,
    val fallback: ModelRef? = null,
)

@Serializable
data class ModelRef(val provider: AiProviderId, val model: String)
