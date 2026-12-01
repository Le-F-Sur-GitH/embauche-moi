package io.github.lefsurgith.target.core.ai.provider

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.LlmError
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.asJsonObject
import io.github.lefsurgith.target.core.ai.sampleRequest
import io.github.lefsurgith.target.core.ai.testHttp
import io.github.lefsurgith.target.core.ai.testJson
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class OpenAiCompatibleProviderTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() = server.close()

    private fun provider(id: AiProviderId, key: String? = "sk-test") = OpenAiCompatibleProvider(
        provider = id,
        baseUrl = server.url("/v1").toString(),
        apiKey = key,
        http = testHttp,
        json = testJson,
    )

    private fun ok(content: String, finish: String = "stop") = MockResponse.Builder()
        .code(200)
        .body(
            """
            {"choices":[{"message":{"role":"assistant","content":${kotlinx.serialization.json.JsonPrimitive(content)}},
              "finish_reason":"$finish"}],
             "usage":{"prompt_tokens":120,"completion_tokens":30}}
            """.trimIndent(),
        )
        .build()

    @Test
    fun `OpenAI request enforces the schema and uses max_completion_tokens`() = runTest {
        server.enqueue(ok("""{"ok":true}"""))

        val result = provider(AiProviderId.OPENAI).complete(sampleRequest(deterministic = true))

        assertThat(
            result,
        ).isEqualTo(LlmResult.Success("""{"ok":true}""", TokenUsage(120, 30), (result as LlmResult.Success).durationMs))
        val recorded = server.takeRequest()
        assertThat(recorded.url.encodedPath).isEqualTo("/v1/chat/completions")
        assertThat(recorded.headers["Authorization"]).isEqualTo("Bearer sk-test")
        val body = recorded.body!!.utf8().asJsonObject()
        assertThat(body["max_completion_tokens"]!!.jsonPrimitive.int).isEqualTo(1000)
        assertThat(body.containsKey("max_tokens")).isFalse()
        assertThat(body.containsKey("temperature")).isFalse()
        val format = body["response_format"]!!.jsonObject
        assertThat(format["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        assertThat(format["json_schema"]!!.jsonObject["strict"]!!.jsonPrimitive.boolean).isTrue()
        val system = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        assertThat(system).doesNotContain("schéma JSON")
    }

    @Test
    fun `Mistral gets json_object, the schema in the prompt and a low temperature`() = runTest {
        server.enqueue(ok("""{"ok":true}"""))

        provider(AiProviderId.MISTRAL).complete(sampleRequest(deterministic = true))

        val body = server.takeRequest().body!!.utf8().asJsonObject()
        assertThat(body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content).isEqualTo("json_object")
        assertThat(body["max_tokens"]!!.jsonPrimitive.int).isEqualTo(1000)
        assertThat(body["temperature"]!!.jsonPrimitive.content).isEqualTo("0.1")
        val system = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        assertThat(system).contains("schéma JSON")
        assertThat(system).contains("\"required\":[\"ok\"]")
    }

    @Test
    fun `Ollama sends no Authorization header`() = runTest {
        server.enqueue(ok("""{"ok":true}"""))
        provider(AiProviderId.OLLAMA, key = null).complete(sampleRequest())
        assertThat(server.takeRequest().headers["Authorization"]).isNull()
    }

    @Test
    fun `length finish reason is a truncation`() = runTest {
        server.enqueue(ok("""{"ok":""", finish = "length"))
        val result = provider(AiProviderId.GROQ).complete(sampleRequest())
        assertThat((result as LlmResult.Failure).error).isEqualTo(LlmError.Truncated)
    }

    @Test
    fun `maps HTTP errors`() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"message":"bad key"}}""").build())
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "2").body("{}").build())
        server.enqueue(MockResponse.Builder().code(503).body("{}").build())
        server.enqueue(MockResponse.Builder().code(404).body("""{"error":{"message":"model not found"}}""").build())
        val p = provider(AiProviderId.OPENROUTER)

        assertThat((p.complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.Unauthorized)
        assertThat((p.complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.RateLimited(2000))
        assertThat((p.complete(sampleRequest()) as LlmResult.Failure).error).isEqualTo(LlmError.ServerError(503))
        assertThat((p.complete(sampleRequest()) as LlmResult.Failure).error)
            .isEqualTo(LlmError.InvalidRequest(404, "model not found"))
    }

    @Test
    fun `lists models sorted`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).body("""{"data":[{"id":"b-model"},{"id":"a-model"}]}""").build(),
        )
        assertThat(
            provider(AiProviderId.OPENAI).listModels().getOrThrow(),
        ).containsExactly("a-model", "b-model").inOrder()
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/v1/models")
    }

    @Test
    fun `listModels fails on a bad key`() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        assertThat(provider(AiProviderId.OPENAI).listModels().isFailure).isTrue()
    }
}
