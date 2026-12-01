package io.github.lefsurgith.target.core.ai.letter

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.letter.LetterChecks
import io.github.lefsurgith.target.core.model.letter.LetterFact
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** An excerpt the letter may rely on, with the id it must cite (spec 5.2). */
data class LetterExcerpt(val id: Long, val category: String, val url: String, val text: String)

data class LetterInput(
    val candidate: String,
    val campaign: String,
    val company: String,
    val excerpts: List<LetterExcerpt>,
    val tone: LetterTone,
    val blacklist: List<String>,
    /** Problems of the previous attempt, so the regeneration fixes them (spec 5.3). */
    val corrections: List<String> = emptyList(),
)

data class DraftLetter(val body: String, val emailBody: String, val facts: List<LetterFact>)

data class LetterReview(val ok: Boolean, val problems: List<String>)

/** Writes ([LlmTask.LETTER_WRITE]) and proofreads ([LlmTask.LETTER_CHECK]) letters (spec 5). */
class LetterWritingService @Inject constructor(
    private val runner: AiTaskRunner,
    private val prompts: PromptRepository,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun write(input: LetterInput, campaignId: Long): AiOutcome<DraftLetter> {
        val prompt = prompts.render(
            id = WRITE_PROMPT,
            variables = mapOf(
                "tone" to toneDescription(input.tone),
                "blacklist" to input.blacklist.joinToString(", ") { "« $it »" },
                "min_words" to LetterChecks.MIN_WORDS.toString(),
                "max_words" to LetterChecks.MAX_WORDS.toString(),
                "email_min" to LetterChecks.EMAIL_MIN_WORDS.toString(),
                "email_max" to LetterChecks.EMAIL_MAX_WORDS.toString(),
                "candidate" to input.candidate,
                "campaign" to input.campaign,
                "company" to input.company,
                "excerpts" to excerptsText(input.excerpts),
                "corrections" to if (input.corrections.isEmpty()) {
                    ""
                } else {
                    "La version précédente a été refusée. Corrige ces points :\n" +
                        input.corrections.joinToString("\n") { "- $it" }
                },
            ),
            maxOutputTokens = 3_000,
            effort = Effort.MEDIUM,
        )
        return runner.run(LlmTask.LETTER_WRITE, prompt, campaignId) { answer ->
            val dto = decode(WriteDto.serializer(), answer)
            if (dto.body.isBlank() || dto.emailBody.isBlank()) throw InvalidAiOutput("lettre ou mail vide")
            DraftLetter(
                body = dto.body.trim(),
                emailBody = dto.emailBody.trim(),
                facts = dto.facts.map { LetterFact(it.claim.trim(), it.excerptId) },
            )
        }
    }

    suspend fun review(input: LetterInput, draft: DraftLetter, campaignId: Long): AiOutcome<LetterReview> {
        val prompt = prompts.render(
            id = CHECK_PROMPT,
            variables = mapOf(
                "candidate" to input.candidate,
                "excerpts" to excerptsText(input.excerpts),
                "letter" to draft.body,
                "email" to draft.emailBody,
                "facts" to draft.facts.joinToString("\n") { "[E${it.excerptId}] ${it.claim}" }.ifEmpty { "(aucun)" },
            ),
            maxOutputTokens = 1_500,
            effort = Effort.MEDIUM,
            deterministic = true,
        )
        return runner.run(LlmTask.LETTER_CHECK, prompt, campaignId) { answer ->
            val dto = decode(CheckDto.serializer(), answer)
            val problems = dto.unsupportedClaims.map { "Affirmation non soutenue : $it" } +
                dto.candidateErrors.map { "Erreur sur le candidat : $it" } +
                dto.spellingErrors.map { "Orthographe : $it" }
            LetterReview(
                ok = dto.ok && problems.isEmpty(),
                problems = problems.map(String::trim).filter(String::isNotEmpty),
            )
        }
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, answer: String): T = try {
        json.decodeFromString(serializer, answer)
    } catch (e: SerializationException) {
        throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
    } catch (e: IllegalArgumentException) {
        throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
    }

    private fun excerptsText(excerpts: List<LetterExcerpt>): String {
        val budget = MAX_EXCERPTS_CHARS / maxOf(excerpts.size, 1)
        return excerpts.joinToString("\n\n") { "[E${it.id}] (${it.category}) ${it.url}\n${it.text.take(budget)}" }
    }

    private fun toneDescription(tone: LetterTone) = when (tone) {
        LetterTone.PRO_SOBRE -> "professionnel et sobre, factuel, sans effet"
        LetterTone.DYNAMIQUE -> "dynamique, énergique mais précis"
        LetterTone.DIRECT -> "direct et percutant, phrases courtes, va droit au but"
        LetterTone.CHALEUREUX -> "chaleureux et humain, sans familiarité"
    }

    @Serializable
    private data class WriteDto(
        val body: String,
        @SerialName("email_body") val emailBody: String,
        val facts: List<FactDto> = emptyList(),
    )

    @Serializable
    private data class FactDto(val claim: String, @SerialName("excerpt_id") val excerptId: Long)

    @Serializable
    private data class CheckDto(
        val ok: Boolean,
        @SerialName("unsupported_claims") val unsupportedClaims: List<String> = emptyList(),
        @SerialName("candidate_errors") val candidateErrors: List<String> = emptyList(),
        @SerialName("spelling_errors") val spellingErrors: List<String> = emptyList(),
    )

    companion object {
        val WRITE_PROMPT = PromptId("letter_write", 1)
        val CHECK_PROMPT = PromptId("letter_check", 1)
        const val MAX_EXCERPTS_CHARS = 12_000
    }
}
