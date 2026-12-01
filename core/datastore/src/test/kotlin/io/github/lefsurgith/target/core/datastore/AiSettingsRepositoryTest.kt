package io.github.lefsurgith.target.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.ModelRef
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.repository() = AiSettingsRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "ai.preferences_pb") },
    )

    @Test
    fun `stores one assignment per task with its fallback`() = runTest {
        val repo = repository()
        val scoring = TaskAssignment(
            task = LlmTask.SCORING,
            provider = AiProviderId.ANTHROPIC,
            model = "test-opus-5-5",
            fallback = ModelRef(AiProviderId.GEMINI, "some-gemini-model"),
        )
        repo.setAssignment(scoring)
        repo.setAssignment(TaskAssignment(LlmTask.SCORING_REVIEW, AiProviderId.OPENAI, "some-openai-model"))

        val all = repo.assignments.first()
        assertThat(all).hasSize(2)
        assertThat(all[LlmTask.SCORING]).isEqualTo(scoring)
        assertThat(repo.assignment(LlmTask.CV_PARSE)).isNull()
    }

    @Test
    fun `normalizes and clears the Ollama address`() = runTest {
        val repo = repository()
        repo.setOllamaBaseUrl(" http://192.168.1.20:11434/ ")
        assertThat(repo.ollamaBaseUrl.first()).isEqualTo("http://192.168.1.20:11434")
        repo.setOllamaBaseUrl("")
        assertThat(repo.ollamaBaseUrl.first()).isNull()
    }
}
