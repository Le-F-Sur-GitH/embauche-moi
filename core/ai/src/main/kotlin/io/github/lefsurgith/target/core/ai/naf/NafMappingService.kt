package io.github.lefsurgith.target.core.ai.naf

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

/** One NAF subclass proposed for a free-text sector description. Never applied without the user. */
data class NafProposal(val code: String, val label: String, val reason: String)

/**
 * Maps a free-text sector description to NAF rev. 2 subclasses (spec 2.3, [LlmTask.NAF_MAPPING]).
 * Any code outside the official list makes the answer invalid: the model cannot invent a sector.
 */
class NafMappingService @Inject constructor(private val runner: AiTaskRunner, private val prompts: PromptRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    /** @param subclasses every official NAF subclass, code to label. */
    suspend fun map(description: String, subclasses: Map<String, String>): AiOutcome<List<NafProposal>> {
        val text = description.trim()
        require(text.isNotEmpty()) { "Empty description" }
        require(text.length <= MAX_DESCRIPTION) { "Description too long" }
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf(
                "description" to text,
                "naf_list" to subclasses.entries.joinToString("\n") { (code, label) -> "$code $label" },
            ),
            maxOutputTokens = 2_000,
            effort = Effort.LOW,
            deterministic = true,
        )
        return runner.run(LlmTask.NAF_MAPPING, prompt) { answer -> decode(answer, subclasses) }
    }

    internal fun decode(answer: String, subclasses: Map<String, String>): List<NafProposal> {
        val parsed = try {
            json.decodeFromString(Answer.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(150)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(150)})")
        }
        val unknown = parsed.proposals.map { it.code.trim() }.filterNot(subclasses::containsKey)
        if (unknown.isNotEmpty()) {
            throw InvalidAiOutput("codes absents de la liste NAF : ${unknown.joinToString()}")
        }
        if (parsed.proposals.size > MAX_PROPOSALS) throw InvalidAiOutput("plus de $MAX_PROPOSALS codes proposés")
        return parsed.proposals
            .distinctBy { it.code.trim() }
            .map { NafProposal(it.code.trim(), subclasses.getValue(it.code.trim()), it.reason.trim()) }
    }

    @Serializable
    private data class Answer(val proposals: List<Item>)

    @Serializable
    private data class Item(val code: String, val reason: String = "")

    companion object {
        val PROMPT = PromptId("naf_map", 1)
        const val MAX_PROPOSALS = 8
        const val MAX_DESCRIPTION = 500
    }
}
