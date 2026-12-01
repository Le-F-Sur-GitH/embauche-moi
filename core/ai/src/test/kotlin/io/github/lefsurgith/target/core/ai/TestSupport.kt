package io.github.lefsurgith.target.core.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient

internal val testJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal val testHttp = OkHttpClient()

internal fun String.asJsonObject(): JsonObject = testJson.parseToJsonElement(this).jsonObject

internal val SAMPLE_SCHEMA = """
    {"type":"object","additionalProperties":false,"required":["ok"],"properties":{"ok":{"type":"boolean"}}}
""".trimIndent().asJsonObject()

internal fun sampleRequest(model: String = "test-model", deterministic: Boolean = false) = LlmRequest(
    model = model,
    system = "Tu es un extracteur.",
    user = "Texte du CV",
    jsonSchema = SAMPLE_SCHEMA,
    maxOutputTokens = 1000,
    effort = Effort.MEDIUM,
    deterministic = deterministic,
)
