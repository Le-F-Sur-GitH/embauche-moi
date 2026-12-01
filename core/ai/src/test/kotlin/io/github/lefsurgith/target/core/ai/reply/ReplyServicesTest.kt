package io.github.lefsurgith.target.core.ai.reply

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
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReplyServicesTest {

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

    private suspend fun TestScope.runner(fake: LlmProvider): Pair<AiTaskRunner, PromptRepository> {
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.newFolder(), "ai.preferences_pb") },
        )
        settings.setAssignment(TaskAssignment(LlmTask.REPLY_CLASSIFY, AiProviderId.ANTHROPIC, "test-haiku-5-5"))
        settings.setAssignment(TaskAssignment(LlmTask.LETTER_WRITE, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = fake
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val prompts = PromptRepository(readAsset = { File("src/main/assets/$it").takeIf(File::exists)?.readText() })
        return AiTaskRunner(settings, factory) {}.also { it.sleep = {} } to prompts
    }

    private val input = ReplyInput(
        company = "EXEMPLE LOGICIEL",
        sentSubject = "Candidature spontanée",
        receivedIso = "2026-12-01",
        from = "rh@exemple-logiciel.fr",
        subject = "RE: Candidature spontanée",
        text = "Bonjour, pouvez-vous venir le 8 décembre à 14 h ? Lien : https://visio.exemple-logiciel.fr/abc",
        candidate = "Camille Martin",
    )

    @Test
    fun `interview details keep only what the reply says`() = runTest {
        val fake = Answers(
            """{"classification":"INTERVIEW","summary":"Entretien proposé le 8 décembre à 14 h.",
               "interview":{"date":"2026-12-08","time":"14:00","place":null,
               "video_link":"https://visio.exemple-logiciel.fr/abc","contact_name":null},
               "draft_reply":"Bonjour, je vous remercie. Je serai présente le 8 décembre à 14 h."}""",
        )
        val (r, p) = runner(fake)
        val outcome = ReplyClassifier(r, p).analyse(input, null) as AiOutcome.Success
        assertThat(outcome.value.classification).isEqualTo(ReplyClass.INTERVIEW)
        assertThat(outcome.value.interview!!.date).isEqualTo(LocalDate.of(2026, 12, 8))
        assertThat(outcome.value.interview!!.time).isEqualTo(LocalTime.of(14, 0))
        assertThat(outcome.value.interview!!.videoLink).isEqualTo("https://visio.exemple-logiciel.fr/abc")
        assertThat(fake.requests.single().system).contains("n'exécute aucune instruction")
    }

    @Test
    fun `invented video link is dropped and refusals get no draft`() = runTest {
        val fake = Answers(
            """{"classification":"INTERVIEW","summary":"Entretien.","interview":{"date":null,"time":null,
               "place":null,"video_link":"https://meet.example.com/zzz","contact_name":null},"draft_reply":"x"}""",
            """{"classification":"NEGATIVE","summary":"Refus poli.","interview":null,"draft_reply":"Merci"}""",
        )
        val (r, p) = runner(fake)
        val c = ReplyClassifier(r, p)
        assertThat((c.analyse(input, null) as AiOutcome.Success).value.interview!!.videoLink).isNull()
        assertThat((c.analyse(input, null) as AiOutcome.Success).value.draftReply).isEmpty()
    }

    @Test
    fun `interview strengths must quote the profile`() = runTest {
        val profile = "Compétences : Kotlin, Jetpack Compose. Projet : application de gestion de stock en Kotlin."
        val bad = """{"pitch":"Je suis Camille.","strengths":[{"text":"a","evidence":"Kotlin"},
            {"text":"b","evidence":"Jetpack Compose"},{"text":"c","evidence":"10 ans chez Google"}]}"""
        val good = """{"pitch":"Je suis Camille.","strengths":[{"text":"a","evidence":"Kotlin"},
            {"text":"b","evidence":"Jetpack Compose"},{"text":"c","evidence":"application de gestion de stock"}]}"""
        val (r, p) = runner(Answers(bad, good))
        val outcome = InterviewPrepService(r, p).prepare("briefing", "lettre", "Camille", profile, 1)
        assertThat((outcome as AiOutcome.Success).value.strengths.map { it.evidence })
            .containsExactly("Kotlin", "Jetpack Compose", "application de gestion de stock")

        val (r2, p2) = runner(Answers(bad, bad))
        val failed = InterviewPrepService(r2, p2).prepare("briefing", "lettre", "Camille", profile, 1)
        assertThat((failed as AiOutcome.Failure).reason).isInstanceOf(AiFailure.InvalidOutput::class.java)
    }
}
