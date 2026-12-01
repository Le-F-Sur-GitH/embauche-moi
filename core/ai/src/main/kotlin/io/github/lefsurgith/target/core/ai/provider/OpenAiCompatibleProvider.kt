package io.github.lefsurgith.target.core.ai.provider

import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.LlmError
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmRequest
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.estimate
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Chat Completions API, shared by OpenAI, Mistral, Groq, OpenRouter and Ollama (`/v1`).
 *
 * Structured output: OpenAI enforces the JSON schema (`json_schema`, strict). The others only
 * guarantee a JSON object (`json_object`); the schema is then given in the prompt and the task
 * runner validates the result (DECISIONS.md D-014).
 */
class OpenAiCompatibleProvider(
    private val provider: AiProviderId,
    baseUrl: String,
    private val apiKey: String?,
    private val http: OkHttpClient,
    private val json: Json,
    private val clock: () -> Long = System::currentTimeMillis,
) : LlmProvider {

    init {
        require(provider !in setOf(AiProviderId.ANTHROPIC, AiProviderId.GEMINI)) { "$provider has its own provider" }
    }

    private val baseUrl = baseUrl.trimEnd('/')

    override val id: String = provider.name

    override suspend fun complete(request: LlmRequest): LlmResult {
        val start = clock()
        val reply = try {
            http.await(post("$baseUrl/chat/completions", body(request)))
        } catch (e: IOException) {
            return LlmResult.Failure(LlmError.Network(e.javaClass.simpleName), clock() - start)
        }
        val duration = clock() - start
        if (reply.code !in 200..299) return LlmResult.Failure(httpError(reply, json), duration)

        return runCatching {
            val root = json.parseToJsonElement(reply.body).jsonObject
            val usage = root["usage"]?.jsonObject?.let {
                TokenUsage(
                    it["prompt_tokens"]?.jsonPrimitive?.longOrNull ?: 0,
                    it["completion_tokens"]?.jsonPrimitive?.longOrNull ?: 0,
                )
            } ?: TokenUsage(0, 0)
            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            val text = choice?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            when (choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull) {
                "length" -> LlmResult.Failure(LlmError.Truncated, duration, usage)

                "content_filter" -> LlmResult.Failure(LlmError.Refused, duration, usage)

                else -> if (text.isNullOrBlank()) {
                    LlmResult.Failure(LlmError.EmptyResponse, duration, usage)
                } else {
                    LlmResult.Success(text, usage, duration)
                }
            }
        }.getOrElse { LlmResult.Failure(LlmError.EmptyResponse, duration) }
    }

    override suspend fun estimateCost(request: LlmRequest): CostEstimate = estimate(provider, request)

    override suspend fun listModels(): Result<List<String>> = runCatching {
        val reply = http.await(get("$baseUrl/models"))
        if (reply.code !in 200..299) error(httpError(reply, json).kind)
        json.parseToJsonElement(reply.body).jsonObject["data"]!!.jsonArray
            .mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
            .sorted()
    }

    internal fun body(request: LlmRequest): JsonObject = buildJsonObject {
        put("model", request.model)
        put(
            "messages",
            buildJsonArray {
                add(message("system", request.system + schemaHint(request)))
                add(message("user", request.user))
            },
        )
        // OpenAI reasoning models only accept max_completion_tokens.
        put(if (provider == AiProviderId.OPENAI) "max_completion_tokens" else "max_tokens", request.maxOutputTokens)
        // OpenAI reasoning models reject temperature; OpenRouter routes to unknown models.
        if (request.deterministic && provider in TEMPERATURE_PROVIDERS) put("temperature", 0.1)
        request.jsonSchema?.let { schema ->
            putJsonObject("response_format") {
                if (provider == AiProviderId.OPENAI) {
                    put("type", "json_schema")
                    putJsonObject("json_schema") {
                        put("name", "answer")
                        put("strict", true)
                        put("schema", schema)
                    }
                } else {
                    put("type", "json_object")
                }
            }
        }
    }

    /** Providers without enforced schemas get it in the prompt. */
    private fun schemaHint(request: LlmRequest): String {
        val schema = request.jsonSchema ?: return ""
        if (provider == AiProviderId.OPENAI) return ""
        return "\n\nRéponds uniquement avec un objet JSON valide conforme à ce schéma JSON :\n$schema"
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun post(url: String, body: JsonObject) =
        Request.Builder().url(url).post(body.toRequestBody()).auth().build()

    private fun get(url: String) = Request.Builder().url(url).get().auth().build()

    private fun Request.Builder.auth() = apply {
        if (!apiKey.isNullOrBlank()) header("Authorization", "Bearer $apiKey")
    }

    private companion object {
        val TEMPERATURE_PROVIDERS = setOf(AiProviderId.MISTRAL, AiProviderId.GROQ, AiProviderId.OLLAMA)
    }
}
