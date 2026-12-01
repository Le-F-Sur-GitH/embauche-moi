package io.github.lefsurgith.target.core.ai.reply

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import javax.inject.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

data class Strength(val text: String, val evidence: String)

data class InterviewPrep(val pitch: String, val strengths: List<Strength>)

/** Interview mode (spec L9 additions): 30-second pitch and 3 strengths grounded in the profile. */
class InterviewPrepService @Inject constructor(
    private val runner: AiTaskRunner,
    private val prompts: PromptRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Uses the letter-writing model: same sources, same writing rules. [profileText] grounds the evidence. */
    suspend fun prepare(
        briefing: String,
        letter: String,
        candidate: String,
        profileText: String,
        campaignId: Long,
    ): AiOutcome<InterviewPrep> {
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf(
                "briefing" to briefing.take(8_000),
                "letter" to letter.take(4_000),
                "candidate" to candidate,
            ),
            maxOutputTokens = 1_200,
            effort = Effort.MEDIUM,
            deterministic = true,
        )
        return runner.run(LlmTask.LETTER_WRITE, prompt, campaignId) { parse(it, profileText) }
    }

    internal fun parse(answer: String, profileText: String): InterviewPrep {
        val dto = try {
            json.decodeFromString(Dto.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        }
        if (dto.pitch.isBlank()) throw InvalidAiOutput("pitch vide")
        if (dto.strengths.size != 3) throw InvalidAiOutput("il faut exactement 3 points forts")
        val haystack = normalize(profileText)
        val ungrounded = dto.strengths.filter { normalize(it.evidence).let { e -> e.isBlank() || e !in haystack } }
        if (ungrounded.isNotEmpty()) {
            throw InvalidAiOutput("éléments absents du profil : ${ungrounded.joinToString { it.evidence }.take(150)}")
        }
        return InterviewPrep(
            pitch = dto.pitch.trim().replace("—", "-"),
            strengths = dto.strengths.map { Strength(it.text.trim().replace("—", "-"), it.evidence.trim()) },
        )
    }

    private fun normalize(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    @Serializable
    private data class Dto(val pitch: String, val strengths: List<StrengthDto> = emptyList())

    @Serializable
    private data class StrengthDto(val text: String, val evidence: String)

    companion object {
        val PROMPT = PromptId("interview_prep", 1)
    }
}
