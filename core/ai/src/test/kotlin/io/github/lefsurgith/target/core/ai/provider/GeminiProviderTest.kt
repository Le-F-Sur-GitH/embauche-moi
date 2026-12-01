package io.github.lefsurgith.target.core.ai.provider

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.LlmError
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.asJsonObject
import io.github.lefsurgith.target.core.ai.sampleRequest
import io.github.lefsurgith.target.core.ai.testHttp
import io.github.lefsurgith.target.core.ai.testJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class GeminiProviderTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() = server.close()

    private fun provider() = GeminiProvider(
        apiKey = "gm-key",
        baseUrl = server.url("/v1beta").toString(),
        http = testHttp,
        json = testJson,
    )

    @Test
    fun `sends JSON mode with the schema and parses the answer`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                """
                {"candidates":[{"content":{"parts":[{"text":"{\"ok\":"},{"text":"true}"}]},"finishReason":"STOP"}],
                 "usageMetadata":{"promptTokenCount":50,"candidatesTokenCount":7,"thoughtsTokenCount":3}}
                """.trimIndent(),
            ).build(),
        )

        val result = provider().complete(sampleRequest(model = "gemini-test", deterministic = true))

        assertThat((result as LlmResult.Success).text).isEqualTo("""{"ok":true}""")
        assertThat(result.usage).isEqualTo(TokenUsage(50, 10))
        val recorded = server.takeRequest()
        assertThat(recorded.url.encodedPath).isEqualTo("/v1beta/models/gemini-test:generateContent")
        assertThat(recorded.headers["x-goog-api-key"]).isEqualTo("gm-key")
        assertThat(recorded.url.queryParameter("key")).isNull()
        val config = recorded.body!!.utf8().asJsonObject()["generationConfig"]!!.jsonObject
        assertThat(config["responseMimeType"]!!.jsonPrimitive.content).isEqualTo("application/json")
        assertThat(config["responseJsonSchema"]).isNotNull()
        assertThat(config["temperature"]!!.jsonPrimitive.content).isEqualTo("0.1")
    }

    @Test
    fun `blocked prompt and max tokens are failures`() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"promptFeedback":{"blockReason":"SAFETY"}}""").build())
        server.enqueue(
            MockResponse.Builder().code(200)
                .body("""{"candidates":[{"content":{"parts":[{"text":"{"}]},"finishReason":"MAX_TOKENS"}]}""").build(),
        )
        assertThat((provider().complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.Refused)
        assertThat((provider().complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.Truncated)
    }

    @Test
    fun `lists only generateContent models without prefix`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                """{"models":[
                  {"name":"models/gemini-b","supportedGenerationMethods":["generateContent"]},
                  {"name":"models/embedder","supportedGenerationMethods":["embedContent"]},
                  {"name":"models/gemini-a","supportedGenerationMethods":["generateContent","countTokens"]}]}""",
            ).build(),
        )
        assertThat(provider().listModels().getOrThrow()).containsExactly("gemini-a", "gemini-b").inOrder()
    }

    @Test
    fun `thinking is bounded on thinking models and absent on older ones`() {
        assertThat(
            GeminiProvider.thinkingBudget("gemini-2.5-flash", io.github.lefsurgith.target.core.ai.Effort.LOW),
        ).isEqualTo(0)
        assertThat(
            GeminiProvider.thinkingBudget("gemini-2.5-pro", io.github.lefsurgith.target.core.ai.Effort.LOW),
        ).isEqualTo(128)
        assertThat(
            GeminiProvider.thinkingBudget("gemini-3-flash", io.github.lefsurgith.target.core.ai.Effort.MEDIUM),
        ).isEqualTo(512)
        assertThat(
            GeminiProvider.thinkingBudget("gemini-1.5-flash", io.github.lefsurgith.target.core.ai.Effort.MEDIUM),
        ).isNull()
    }

    @Test
    fun `no credit is told apart from a temporary limit`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(429).body(
                """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details.","status":"RESOURCE_EXHAUSTED"}}""",
            ).build(),
        )
        server.enqueue(
            MockResponse.Builder().code(
                429,
            ).body("""{"error":{"code":429,"message":"Too many requests","status":"UNAVAILABLE"}}""").build(),
        )
        val p = provider()
        assertThat((p.complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.QuotaExhausted)
        assertThat(
            (p.complete(sampleRequest()) as LlmResult.Failure).error,
        ).isInstanceOf(LlmError.RateLimited::class.java)
    }
}
