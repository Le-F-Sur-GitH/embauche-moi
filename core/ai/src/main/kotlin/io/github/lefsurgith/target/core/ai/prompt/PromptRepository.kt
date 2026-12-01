package io.github.lefsurgith.target.core.ai.prompt

import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.LlmRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Versioned prompt stored as files in `assets/prompts/<name>/v<version>/` (spec 9.2):
 * `system.md`, `user.md` and optionally `schema.json`. A new wording = a new version folder,
 * so results stay traceable to the exact prompt that produced them.
 */
data class PromptId(val name: String, val version: Int) {
    val path: String get() = "prompts/$name/v$version"

    override fun toString(): String = "$name@v$version"
}

data class RenderedPrompt(
    val id: PromptId,
    val system: String,
    val user: String,
    val schema: JsonObject?,
    val maxOutputTokens: Int,
    val effort: Effort,
    val deterministic: Boolean,
) {
    fun toRequest(model: String) = LlmRequest(
        model = model,
        system = system,
        user = user,
        jsonSchema = schema,
        maxOutputTokens = maxOutputTokens,
        effort = effort,
        deterministic = deterministic,
    )
}

class PromptRepository(private val readAsset: (String) -> String?, private val json: Json = Json) {
    fun render(
        id: PromptId,
        variables: Map<String, String>,
        maxOutputTokens: Int,
        effort: Effort = Effort.MEDIUM,
        deterministic: Boolean = false,
    ): RenderedPrompt {
        val system = requireNotNull(readAsset("${id.path}/system.md")) { "Missing system prompt for $id" }
        val user = requireNotNull(readAsset("${id.path}/user.md")) { "Missing user prompt for $id" }
        val schema = readAsset("${id.path}/schema.json")?.let { json.parseToJsonElement(it).jsonObject }
        return RenderedPrompt(
            id = id,
            system = fill(system.trim(), variables, id),
            user = fill(user.trim(), variables, id),
            schema = schema,
            maxOutputTokens = maxOutputTokens,
            effort = effort,
            deterministic = deterministic,
        )
    }

    private fun fill(template: String, variables: Map<String, String>, id: PromptId): String {
        val filled = PLACEHOLDER.replace(template) { match ->
            variables[match.groupValues[1]] ?: error("Missing variable '${match.groupValues[1]}' for $id")
        }
        return filled
    }

    private companion object {
        val PLACEHOLDER = Regex("""\{\{\s*([a-z_]+)\s*\}\}""")
    }
}
