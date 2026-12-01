package io.github.lefsurgith.target.core.ai

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.RenderedPrompt
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.ModelRef
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import java.io.File
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiTaskRunnerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Replays scripted results and remembers the requests it got. */
    private class ScriptedProvider(override val id: String, results: List<LlmResult>) : LlmProvider {
        private val queue = ArrayDeque(results)
        val requests = mutableListOf<LlmRequest>()

        override suspend fun complete(request: LlmRequest): LlmResult {
            requests += request
            return queue.removeFirst()
        }

        override suspend fun estimateCost(request: LlmRequest) = CostEstimate(0, 0, null, null)

        override suspend fun listModels() = Result.success(emptyList<String>())
    }

    private class FakeFactory(val providers: Map<AiProviderId, LlmProvider>) : LlmProviderFactory {
        override suspend fun create(provider: AiProviderId): LlmProvider =
            providers[provider] ?: throw ProviderNotConfigured(provider, "Aucune clé pour ${provider.displayName}.")

        override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
    }

    private val records = mutableListOf<AiCallRecord>()

    private fun ok(text: String) = LlmResult.Success(text, TokenUsage(1000, 100), 10)

    private fun fail(error: LlmError) = LlmResult.Failure(error, 5)

    private val prompt = RenderedPrompt(
        id = PromptId("test", 1),
        system = "system",
        user = "user",
        schema = SAMPLE_SCHEMA,
        maxOutputTokens = 100,
        effort = Effort.LOW,
        deterministic = true,
    )

    private val decodeOk: (String) -> Boolean = { answer ->
        if (answer != """{"ok":true}""") throw InvalidAiOutput("attendu {\"ok\":true}")
        true
    }

    private suspend fun TestScope.runner(
        providers: Map<AiProviderId, LlmProvider>,
        assignment: TaskAssignment? = TaskAssignment(
            LlmTask.CV_PARSE,
            AiProviderId.ANTHROPIC,
            OPUS,
            fallback = ModelRef(AiProviderId.MISTRAL, "mistral-model"),
        ),
    ): AiTaskRunner {
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "ai.preferences_pb") },
        )
        assignment?.let { settings.setAssignment(it) }
        return AiTaskRunner(settings, FakeFactory(providers)) { records += it }.also { it.sleep = {} }
    }

    @Test
    fun `fails clearly when no model is assigned`() = runTest {
        val outcome = runner(emptyMap(), assignment = null).run(LlmTask.CV_PARSE, prompt, decode = decodeOk)
        assertThat((outcome as AiOutcome.Failure).reason).isInstanceOf(AiFailure.NotConfigured::class.java)
    }

    @Test
    fun `retries transient errors then succeeds and journals every call`() = runTest {
        val anthropic = ScriptedProvider("anthropic", listOf(fail(LlmError.ServerError(529)), ok("""{"ok":true}""")))

        val outcome = runner(
            mapOf(AiProviderId.ANTHROPIC to anthropic),
        ).run(LlmTask.CV_PARSE, prompt, decode = decodeOk)

        assertThat(outcome).isEqualTo(AiOutcome.Success(true, ModelRef(AiProviderId.ANTHROPIC, OPUS)))
        assertThat(records.map { it.errorKind }).containsExactly("SERVER_ERROR", null).inOrder()
        // Opus 5.5 list price: $4 / $20 per MTok -> 1000 in + 100 out = 0.006 USD.
        assertThat(records.last().costUsd).isWithin(1e-9).of(0.006)
    }

    @Test
    fun `sends one correction after invalid JSON`() = runTest {
        val anthropic =
            ScriptedProvider("anthropic", listOf(ok("Voici le JSON : {ok}"), ok("```json\n{\"ok\":true}\n```")))

        val outcome = runner(
            mapOf(AiProviderId.ANTHROPIC to anthropic),
        ).run(LlmTask.CV_PARSE, prompt, decode = decodeOk)

        assertThat(outcome).isInstanceOf(AiOutcome.Success::class.java)
        assertThat(anthropic.requests).hasSize(2)
        assertThat(anthropic.requests[1].user).contains("invalide")
        assertThat(anthropic.requests[1].user).contains("attendu")
    }

    @Test
    fun `rejects after a second invalid answer without trying the fallback`() = runTest {
        val anthropic = ScriptedProvider("anthropic", listOf(ok("nope"), ok("still nope")))
        val mistral = ScriptedProvider("mistral", listOf(ok("""{"ok":true}""")))

        val outcome = runner(mapOf(AiProviderId.ANTHROPIC to anthropic, AiProviderId.MISTRAL to mistral))
            .run(LlmTask.CV_PARSE, prompt, decode = decodeOk)

        assertThat((outcome as AiOutcome.Failure).reason).isInstanceOf(AiFailure.InvalidOutput::class.java)
        assertThat(mistral.requests).isEmpty()
    }

    @Test
    fun `switches to the fallback model after repeated outages`() = runTest {
        val anthropic =
            ScriptedProvider("anthropic", List(AiTaskRunner.MAX_ATTEMPTS) { fail(LlmError.RateLimited(null)) })
        val mistral = ScriptedProvider("mistral", listOf(ok("""{"ok":true}""")))

        val outcome = runner(mapOf(AiProviderId.ANTHROPIC to anthropic, AiProviderId.MISTRAL to mistral))
            .run(LlmTask.CV_PARSE, prompt, decode = decodeOk)

        assertThat(outcome).isEqualTo(AiOutcome.Success(true, ModelRef(AiProviderId.MISTRAL, "mistral-model")))
        assertThat(anthropic.requests).hasSize(AiTaskRunner.MAX_ATTEMPTS)
    }

    @Test
    fun `a rejected key stops immediately`() = runTest {
        val anthropic = ScriptedProvider("anthropic", listOf(fail(LlmError.Unauthorized)))
        val mistral = ScriptedProvider("mistral", listOf(ok("""{"ok":true}""")))

        val outcome = runner(mapOf(AiProviderId.ANTHROPIC to anthropic, AiProviderId.MISTRAL to mistral))
            .run(LlmTask.CV_PARSE, prompt, decode = decodeOk)

        assertThat((outcome as AiOutcome.Failure).reason)
            .isEqualTo(AiFailure.Provider(ModelRef(AiProviderId.ANTHROPIC, OPUS), LlmError.Unauthorized))
        assertThat(mistral.requests).isEmpty()
        assertThat(outcome.reason.userMessage()).contains("Clé API refusée")
    }

    @Test
    fun `missing key on the primary falls back`() = runTest {
        val mistral = ScriptedProvider("mistral", listOf(ok("""{"ok":true}""")))
        val outcome = runner(mapOf(AiProviderId.MISTRAL to mistral)).run(LlmTask.CV_PARSE, prompt, decode = decodeOk)
        assertThat(outcome).isInstanceOf(AiOutcome.Success::class.java)
    }

    @Test
    fun `strips code fences`() {
        assertThat(AiTaskRunner.stripCodeFence("```json\n{\"a\":1}\n```")).isEqualTo("{\"a\":1}")
        assertThat(AiTaskRunner.stripCodeFence(" {\"a\":1} ")).isEqualTo("{\"a\":1}")
    }
}

private val OPUS = io.github.lefsurgith.target.core.ai.ModelPricing.pricedModels(
    io.github.lefsurgith.target.core.model.ai.AiProviderId.ANTHROPIC,
).first { it.endsWith("opus-5-5") }
