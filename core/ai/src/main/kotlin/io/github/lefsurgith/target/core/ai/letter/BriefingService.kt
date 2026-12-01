package io.github.lefsurgith.target.core.ai.letter

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.company.SourcedReason
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** AI part of the company briefing (spec 7.8). Register data and directors are added by the app. */
data class BriefingContent(
    val oneSentence: String,
    val activity: List<String>,
    val news: List<SourcedReason>,
    val stack: List<String>,
    val likelyQuestions: List<Pair<String, String>>,
    val questionsToAsk: List<String>,
)

class BriefingService @Inject constructor(private val runner: AiTaskRunner, private val prompts: PromptRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Uses the model of [LlmTask.LETTER_WRITE]: same sources, same writing constraints. */
    suspend fun generate(
        company: String,
        excerpts: List<LetterExcerpt>,
        candidate: String,
        campaignId: Long,
    ): AiOutcome<BriefingContent> {
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf(
                "company" to company,
                "excerpts" to excerpts.joinToString("\n\n") { "(${it.category}) ${it.url}\n${it.text.take(2_000)}" },
                "candidate" to candidate,
            ),
            maxOutputTokens = 2_500,
            effort = Effort.MEDIUM,
            deterministic = true,
        )
        val allowed = excerpts.map { it.url }.toSet()
        return runner.run(LlmTask.LETTER_WRITE, prompt, campaignId) { answer ->
            val dto = try {
                json.decodeFromString(Dto.serializer(), answer)
            } catch (e: SerializationException) {
                throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
            } catch (e: IllegalArgumentException) {
                throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
            }
            val unsourced = dto.news.filter { it.sourceUrl !in allowed }
            if (unsourced.isNotEmpty()) {
                throw InvalidAiOutput(
                    "actualités sans extrait source : ${unsourced.joinToString {
                        it.sourceUrl
                    }.take(150)}",
                )
            }
            if (dto.oneSentence.isBlank()) throw InvalidAiOutput("phrase de présentation vide")
            BriefingContent(
                oneSentence = dto.oneSentence.trim(),
                activity = dto.activity.map(String::trim).filter(String::isNotEmpty).take(6),
                news = dto.news.map { SourcedReason(it.text.trim(), it.sourceUrl) }.take(5),
                stack = dto.stack.map(String::trim).filter(String::isNotEmpty).take(15),
                likelyQuestions = dto.likelyQuestions.map { it.question.trim() to it.answerAngle.trim() }.take(3),
                questionsToAsk = dto.questionsToAsk.map(String::trim).filter(String::isNotEmpty).take(3),
            )
        }
    }

    @Serializable
    private data class Dto(
        @SerialName("one_sentence") val oneSentence: String,
        val activity: List<String> = emptyList(),
        val news: List<News> = emptyList(),
        val stack: List<String> = emptyList(),
        @SerialName("likely_questions") val likelyQuestions: List<Question> = emptyList(),
        @SerialName("questions_to_ask") val questionsToAsk: List<String> = emptyList(),
    )

    @Serializable
    private data class News(val text: String, @SerialName("source_url") val sourceUrl: String)

    @Serializable
    private data class Question(val question: String, @SerialName("answer_angle") val answerAngle: String)

    companion object {
        val PROMPT = PromptId("briefing", 1)
    }
}
