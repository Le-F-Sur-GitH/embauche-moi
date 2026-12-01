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
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Gemini `generateContent` REST API, JSON mode with `responseJsonSchema`. */
class GeminiProvider(
    private val apiKey: String,
    baseUrl: String,
    private val http: OkHttpClient,
    private val json: Json,
    private val clock: () -> Long = System::currentTimeMillis,
) : LlmProvider {

    private val baseUrl = baseUrl.trimEnd('/')

    override val id: String = AiProviderId.GEMINI.name

    override suspend fun complete(request: LlmRequest): LlmResult {
        val start = clock()
        val url = "$baseUrl/models".toHttpUrl().newBuilder().addPathSegment("${request.model}:generateContent").build()
        val httpRequest = Request.Builder().url(
            url,
        ).header(KEY_HEADER, apiKey).post(body(request).toRequestBody()).build()
        val reply = try {
            http.await(httpRequest)
        } catch (e: IOException) {
            return LlmResult.Failure(LlmError.Network(e.javaClass.simpleName), clock() - start)
        }
        val duration = clock() - start
        if (reply.code !in 200..299) return LlmResult.Failure(httpError(reply, json), duration)

        return runCatching {
            val root = json.parseToJsonElement(reply.body).jsonObject
            val meta = root["usageMetadata"]?.jsonObject
            val usage = TokenUsage(
                meta?.get("promptTokenCount")?.jsonPrimitive?.longOrNull ?: 0,
                (meta?.get("candidatesTokenCount")?.jsonPrimitive?.longOrNull ?: 0) +
                    (meta?.get("thoughtsTokenCount")?.jsonPrimitive?.longOrNull ?: 0),
            )
            if (root["promptFeedback"]?.jsonObject?.get("blockReason") != null) {
                return LlmResult.Failure(LlmError.Refused, duration, usage)
            }
            val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            val text = candidate?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")
            when (candidate?.get("finishReason")?.jsonPrimitive?.contentOrNull) {
                "MAX_TOKENS" -> LlmResult.Failure(LlmError.Truncated, duration, usage)

                "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" ->
                    LlmResult.Failure(LlmError.Refused, duration, usage)

                else -> if (text.isNullOrBlank()) {
                    LlmResult.Failure(LlmError.EmptyResponse, duration, usage)
                } else {
                    LlmResult.Success(text, usage, duration)
                }
            }
        }.getOrElse { LlmResult.Failure(LlmError.EmptyResponse, duration) }
    }

    override suspend fun estimateCost(request: LlmRequest): CostEstimate = estimate(AiProviderId.GEMINI, request)

    override suspend fun listModels(): Result<List<String>> = runCatching {
        val reply = http.await(Request.Builder().url("$baseUrl/models").header(KEY_HEADER, apiKey).get().build())
        if (reply.code !in 200..299) error(httpError(reply, json).kind)
        json.parseToJsonElement(reply.body).jsonObject["models"]!!.jsonArray
            .map { it.jsonObject }
            .filter { model ->
                model["supportedGenerationMethods"]?.jsonArray
                    ?.any { it.jsonPrimitive.contentOrNull == "generateContent" } ?: true
            }
            .mapNotNull { it["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/") }
            .sorted()
    }

    internal fun body(request: LlmRequest): JsonObject = buildJsonObject {
        putJsonObject("systemInstruction") {
            putJsonArray("parts") { add(buildJsonObject { put("text", request.system) }) }
        }
        putJsonArray("contents") {
            add(
                buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") { add(buildJsonObject { put("text", request.user) }) }
                },
            )
        }
        val thinking = thinkingBudget(request.model, request.effort)
        putJsonObject("generationConfig") {
            // Gemini counts its thinking inside maxOutputTokens: without room for it, answers are cut
            // off, judged invalid and asked again, which doubles the wait for nothing.
            put("maxOutputTokens", request.maxOutputTokens + (thinking ?: 0))
            if (thinking != null) putJsonObject("thinkingConfig") { put("thinkingBudget", thinking) }
            if (request.deterministic) put("temperature", 0.1)
            request.jsonSchema?.let {
                put("responseMimeType", "application/json")
                put("responseJsonSchema", it)
            }
        }
    }

    internal companion object {
        const val KEY_HEADER = "x-goog-api-key"

        /**
         * How long a "thinking" Gemini model (2.5 and later) may think before answering. Left unset,
         * these models think as long as they like, which made scoring take ages. Flash can skip
         * thinking for simple tasks; Pro cannot go under 128 tokens. Older models do not think: null.
         */
        fun thinkingBudget(model: String, effort: io.github.lefsurgith.target.core.ai.Effort): Int? {
            val m = model.lowercase()
            if (!Regex("gemini-(2\\.5|[3-9])").containsMatchIn(m)) return null
            val pro = "pro" in m
            return when (effort) {
                io.github.lefsurgith.target.core.ai.Effort.LOW -> if (pro) PRO_MIN_THINKING else 0
                io.github.lefsurgith.target.core.ai.Effort.MEDIUM -> 512
                io.github.lefsurgith.target.core.ai.Effort.HIGH -> 4_096
            }
        }

        private const val PRO_MIN_THINKING = 128
    }
}
