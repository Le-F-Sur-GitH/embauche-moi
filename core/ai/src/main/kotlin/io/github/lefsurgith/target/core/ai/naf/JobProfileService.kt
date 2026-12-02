package io.github.lefsurgith.target.core.ai.naf

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.company.JobProfile
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Asks the AI which employers can really host a job ([JobProfile]). Runs on the model chosen for
 * "Correspondance secteurs NAF"; one call per search.
 */
class JobProfileService @Inject constructor(private val runner: AiTaskRunner, private val prompts: PromptRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    /** @param divisions every NAF division, code to label. */
    suspend fun profile(jobs: List<String>, contract: String, divisions: Map<String, String>): AiOutcome<JobProfile> {
        val bands = EmployeeBand.entries.filter { it != EmployeeBand.UNKNOWN }
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf(
                "jobs" to jobs.joinToString("\n"),
                "contract" to contract.ifBlank { "non précisé" },
                "divisions" to divisions.entries.joinToString("\n") { (code, label) -> "$code $label" },
                "bands" to bands.joinToString("\n") { "${it.code} ${it.label}" },
            ),
            maxOutputTokens = 1_500,
            effort = Effort.LOW,
            deterministic = true,
        )
        return runner.run(LlmTask.NAF_MAPPING, prompt) { answer -> decode(answer, divisions.keys) }
    }

    internal fun decode(answer: String, divisions: Set<String>): JobProfile {
        val dto = try {
            json.decodeFromString(Dto.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(150)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(150)})")
        }
        fun clean(list: List<String>) = list.map { it.trim().take(2) }.filter { it in divisions }.toSet()
        val bands = EmployeeBand.entries.map { it.code }.toSet()
        val core = clean(dto.coreDivisions)
        if (core.isEmpty()) throw InvalidAiOutput("aucune activité cœur valide")
        val host = clean(dto.hostDivisions) - core
        val excluded = clean(dto.excludedDivisions) - core - host
        return JobProfile(
            coreDivisions = core,
            coreMinBand = dto.coreMinSize.trim().takeIf { it in bands } ?: EmployeeBand.B10_19.code,
            hostDivisions = host,
            hostMinBand = dto.hostMinSize.trim().takeIf { it in bands } ?: EmployeeBand.B100_199.code,
            excludedDivisions = excluded,
        )
    }

    @Serializable
    private data class Dto(
        @SerialName("core_divisions") val coreDivisions: List<String> = emptyList(),
        @SerialName("core_min_size") val coreMinSize: String = "",
        @SerialName("host_divisions") val hostDivisions: List<String> = emptyList(),
        @SerialName("host_min_size") val hostMinSize: String = "",
        @SerialName("excluded_divisions") val excludedDivisions: List<String> = emptyList(),
        val reason: String = "",
    )

    companion object {
        val PROMPT = PromptId("job_profile", 1)
    }
}
