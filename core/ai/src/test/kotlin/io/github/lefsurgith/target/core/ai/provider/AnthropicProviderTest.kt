package io.github.lefsurgith.target.core.ai.provider

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.LlmError
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.asJsonObject
import io.github.lefsurgith.target.core.ai.sampleRequest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Runs the real Anthropic SDK against a local server to pin the wire format we rely on. */
class AnthropicProviderTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() = server.close()

    private fun provider() = AnthropicProvider(apiKey = "sk-ant-test", baseUrl = server.url("/").toString())

    private fun message(text: String, stopReason: String = "end_turn") = MockResponse.Builder()
        .code(200)
        .addHeader("content-type", "application/json")
        .body(
            """
            {"id":"msg_1","type":"message","role":"assistant","model":"test-model",
             "content":[{"type":"text","text":${kotlinx.serialization.json.JsonPrimitive(text)}}],
             "stop_reason":"$stopReason","stop_sequence":null,
             "usage":{"input_tokens":200,"output_tokens":40}}
            """.trimIndent(),
        )
        .build()

    @Test
    fun `sends structured output, effort and server-side fallbacks`() = runTest {
        server.enqueue(message("""{"ok":true}"""))

        val result = provider().complete(sampleRequest(model = FALLBACK_MODEL))

        assertThat((result as LlmResult.Success).text).isEqualTo("""{"ok":true}""")
        assertThat(result.usage).isEqualTo(TokenUsage(200, 40))
        val recorded = server.takeRequest()
        assertThat(recorded.url.encodedPath).isEqualTo("/v1/messages")
        // The SDK picks the auth header; either form must carry our key.
        val auth = recorded.headers["x-api-key"] ?: recorded.headers["Authorization"]?.removePrefix("Bearer ")
        assertThat(auth).isEqualTo("sk-ant-test")
        assertThat(recorded.headers["anthropic-beta"]).contains("server-side-fallback-2026-07-01")
        val body = recorded.body!!.utf8().asJsonObject()
        assertThat(body["model"]!!.jsonPrimitive.content).isEqualTo(FALLBACK_MODEL)
        assertThat(body["max_tokens"]!!.jsonPrimitive.long).isEqualTo(1000)
        assertThat(body["system"]!!.jsonPrimitive.content).isEqualTo("Tu es un extracteur.")
        assertThat(body["fallbacks"]!!.jsonPrimitive.content).isEqualTo("default")
        assertThat(body.containsKey("temperature")).isFalse()
        val output = body["output_config"]!!.jsonObject
        assertThat(output["effort"]!!.jsonPrimitive.content).isEqualTo("medium")
        val format = output["format"]!!.jsonObject
        assertThat(format["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        assertThat(format["schema"]!!.jsonObject["required"].toString()).isEqualTo("""["ok"]""")
    }

    @Test
    fun `older models get no fallback parameter and deterministic means low effort`() = runTest {
        server.enqueue(message("""{"ok":true}"""))
        provider().complete(sampleRequest(model = "test-haiku-4-5", deterministic = true))
        val recorded = server.takeRequest()
        val body = recorded.body!!.utf8().asJsonObject()
        assertThat(body.containsKey("fallbacks")).isFalse()
        assertThat(body["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content).isEqualTo("low")
    }

    @Test
    fun `refusal and max tokens stop reasons are failures`() = runTest {
        server.enqueue(message("", stopReason = "refusal"))
        server.enqueue(message("""{"ok":""", stopReason = "max_tokens"))
        assertThat((provider().complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.Refused)
        assertThat((provider().complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.Truncated)
    }

    @Test
    fun `maps API errors`() = runTest {
        val error = """{"type":"error","error":{"type":"x","message":"m"}}"""
        server.enqueue(MockResponse.Builder().code(401).body(error).build())
        server.enqueue(MockResponse.Builder().code(429).addHeader("retry-after", "3").body(error).build())
        server.enqueue(MockResponse.Builder().code(529).body(error).build())
        server.enqueue(MockResponse.Builder().code(400).body(error).build())

        assertThat((provider().complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.Unauthorized)
        assertThat(
            (provider().complete(sampleRequest()) as LlmResult.Failure).error,
        ).isEqualTo(LlmError.RateLimited(3000))
        assertThat(
            (provider().complete(sampleRequest()) as LlmResult.Failure).error,
        ).isEqualTo(LlmError.ServerError(529))
        assertThat((provider().complete(sampleRequest()) as LlmResult.Failure).error)
            .isInstanceOf(LlmError.InvalidRequest::class.java)
    }
}

private val FALLBACK_MODEL = AnthropicProvider.SERVER_FALLBACK_MODELS.first { it.endsWith("opus-5-5") }
