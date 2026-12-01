package io.github.lefsurgith.target.core.ai.site

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import java.net.URI
import javax.inject.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Asks the model assigned to [LlmTask.SITE_IDENTIFICATION] for candidate websites (spec 3.2, step 3).
 * Proposals are only leads: a site is used only after its legal notice is checked.
 */
class SiteProposalService @Inject constructor(
    private val runner: AiTaskRunner,
    private val prompts: PromptRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** @return home page URLs; empty when no model is configured or nothing is known. */
    suspend fun propose(
        legalName: String,
        displayName: String,
        activity: String,
        city: String,
        campaignId: Long?,
    ): List<String> {
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf(
                "legal_name" to legalName,
                "display_name" to displayName,
                "activity" to activity,
                "city" to city,
            ),
            maxOutputTokens = 500,
            effort = Effort.LOW,
            deterministic = true,
        )
        return when (val outcome = runner.run(LlmTask.SITE_IDENTIFICATION, prompt, campaignId) { decode(it) }) {
            is AiOutcome.Success -> outcome.value

            // No model or no answer: the domain heuristics still run, and no site is better than a guess.
            is AiOutcome.Failure -> emptyList()
        }
    }

    internal fun decode(answer: String): List<String> {
        val parsed = try {
            json.decodeFromString(Answer.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        }
        return parsed.sites.mapNotNull(::homeUrl).filterNot(::isDirectory).distinct().take(MAX)
    }

    @Serializable
    private data class Answer(val sites: List<String> = emptyList())

    companion object {
        val PROMPT = PromptId("site_identify", 1)
        const val MAX = 3

        private val DIRECTORIES = listOf(
            "societe.com", "pappers.fr", "linkedin.com", "facebook.com", "pagesjaunes.fr", "indeed.", "verif.com",
            "infogreffe.fr", "annuaire-entreprises.data.gouv.fr", "manageo.fr", "welcometothejungle.com",
            "instagram.com",
        )

        internal fun homeUrl(raw: String): String? = runCatching {
            val uri = URI(raw.trim().let { if (it.startsWith("http")) it else "https://$it" })
            val host = uri.host?.lowercase()?.takeIf { it.contains('.') } ?: return null
            "https://$host"
        }.getOrNull()

        private fun isDirectory(url: String) = DIRECTORIES.any { url.contains(it) }
    }
}
