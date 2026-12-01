package io.github.lefsurgith.target.core.ai.naf

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.AiFailure
import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.LlmRequest
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import java.io.File
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NafMappingServiceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val naf = mapOf(
        "62.01Z" to "Programmation informatique",
        "62.02A" to "Conseil en systèmes et logiciels informatiques",
        "58.29C" to "Édition de logiciels applicatifs",
    )

    private class Answers(vararg answers: String) : LlmProvider {
        private val queue = ArrayDeque(answers.toList())
        val requests = mutableListOf<LlmRequest>()
        override val id = "fake"

        override suspend fun complete(request: LlmRequest): LlmResult {
            requests += request
            return LlmResult.Success(queue.removeFirst(), TokenUsage(1, 1), 1)
        }

        override suspend fun estimateCost(request: LlmRequest) = CostEstimate(0, 0, null, null)

        override suspend fun listModels() = Result.success(emptyList<String>())
    }

    private suspend fun TestScope.service(fake: LlmProvider): NafMappingService {
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "ai.preferences_pb") },
        )
        settings.setAssignment(TaskAssignment(LlmTask.NAF_MAPPING, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = fake
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val prompts = PromptRepository(readAsset = { File("src/main/assets/$it").takeIf(File::exists)?.readText() })
        return NafMappingService(AiTaskRunner(settings, factory) {}.also { it.sleep = {} }, prompts)
    }

    @Test
    fun `returns official labels for proposed codes`() = runTest {
        val fake = Answers(
            """{"proposals":[{"code":"62.01Z","reason":"Développement d'applications"},{"code":"58.29C","reason":"Éditeurs"}]}""",
        )

        val outcome = service(fake).map("startups qui font des applis mobiles", naf)

        assertThat((outcome as AiOutcome.Success).value.map { it.label })
            .containsExactly("Programmation informatique", "Édition de logiciels applicatifs").inOrder()
        assertThat(fake.requests.single().user).contains("62.02A Conseil en systèmes et logiciels informatiques")
        assertThat(fake.requests.single().user).contains("startups qui font des applis mobiles")
    }

    @Test
    fun `an invented code is corrected once then rejected`() = runTest {
        val bad = """{"proposals":[{"code":"62.09Z","reason":"x"}]}"""
        val fake = Answers(bad, bad)

        val outcome = service(fake).map("informatique", naf)

        assertThat((outcome as AiOutcome.Failure).reason).isInstanceOf(AiFailure.InvalidOutput::class.java)
        assertThat(fake.requests[1].user).contains("62.09Z")
    }

    @Test
    fun `an empty list is a valid answer`() = runTest {
        val outcome = service(Answers("""{"proposals":[]}""")).map("des trucs", naf)
        assertThat((outcome as AiOutcome.Success).value).isEmpty()
    }
}
