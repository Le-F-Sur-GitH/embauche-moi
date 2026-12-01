package io.github.lefsurgith.target.core.ai.cv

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
import io.github.lefsurgith.target.core.model.cv.CvParsed
import io.github.lefsurgith.target.core.model.cv.Experience
import java.io.File
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CvParsingServiceTest {

    @get:Rule
    val tmp = TemporaryFolder()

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

    private suspend fun TestScope.service(fake: LlmProvider): CvParsingService {
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "ai.preferences_pb") },
        )
        settings.setAssignment(TaskAssignment(LlmTask.CV_PARSE, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = fake
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val prompts = PromptRepository(readAsset = { File("src/main/assets/$it").takeIf(File::exists)?.readText() })
        return CvParsingService(AiTaskRunner(settings, factory) {}.also { it.sleep = {} }, prompts)
    }

    @Test
    fun `parses and normalizes a valid answer`() = runTest {
        val provider = Answers(
            """
            {"skills":[" Gestion de projet ","Gestion de projet",""],
             "experiences":[{"title":"Alternante","company":"Exemple SAS","location":"","start":"2023","end":"2025","description":""},
                            {"title":"","company":"","location":"","start":"","end":"","description":""}],
             "education":[],"certifications":[],"tools":["Kotlin"],"softSkills":[],"languages":["Anglais B2"]}
            """.trimIndent(),
        )

        val outcome = service(provider).parse("Texte du CV de Camille, Kotlin, Exemple SAS")

        val parsed = (outcome as AiOutcome.Success).value
        assertThat(parsed).isEqualTo(
            CvParsed(
                skills = listOf("Gestion de projet"),
                experiences = listOf(
                    Experience(title = "Alternante", company = "Exemple SAS", start = "2023", end = "2025"),
                ),
                tools = listOf("Kotlin"),
                languages = listOf("Anglais B2"),
            ),
        )
        assertThat(provider.requests.single().user).contains("Texte du CV de Camille")
        assertThat(provider.requests.single().jsonSchema).isNotNull()
    }

    @Test
    fun `an empty extraction is rejected after one correction`() = runTest {
        val empty = """
            {"skills":[],"experiences":[],"education":[],"certifications":[],"tools":[],"softSkills":[],"languages":[]}
        """.trimIndent()
        val outcome = service(Answers(empty, empty)).parse("Un vrai CV avec du texte")
        assertThat((outcome as AiOutcome.Failure).reason).isInstanceOf(AiFailure.InvalidOutput::class.java)
    }
}
