package io.github.lefsurgith.target.core.ai.cv

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.cv.CvParsed
import javax.inject.Inject
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Structures the raw text of a CV with the model assigned to [LlmTask.CV_PARSE] (spec 2.2). */
class CvParsingService @Inject constructor(private val runner: AiTaskRunner, private val prompts: PromptRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun parse(cvText: String): AiOutcome<CvParsed> {
        val text = cvText.trim()
        require(text.isNotEmpty()) { "Empty CV text" }
        require(text.length <= MAX_CV_CHARS) { "CV text too long (${text.length} chars)" }
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf("cv_text" to text),
            maxOutputTokens = 8_000,
            effort = Effort.MEDIUM,
            deterministic = true,
        )
        return runner.run(LlmTask.CV_PARSE, prompt) { answer -> decode(answer) }
    }

    internal fun decode(answer: String): CvParsed {
        val parsed = try {
            json.decodeFromString(CvParsed.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(200)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(200)})")
        }
        val normalized = parsed.normalized()
        if (normalized.isEmpty) throw InvalidAiOutput("aucune information extraite alors que le CV contient du texte")
        return normalized
    }

    companion object {
        val PROMPT = PromptId("cv_parse", 1)

        /** About 15 pages of text: far above any real CV. Never truncated silently. */
        const val MAX_CV_CHARS = 60_000
    }
}
