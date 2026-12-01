package io.github.lefsurgith.target.core.data.letter

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.LlmRequest
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.letter.LetterWritingService
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.database.entity.asEntity
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.letter.LetterStatus
import io.github.lefsurgith.target.core.model.profile.Profile
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LetterGeneratorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: TargetDatabase
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Bodies returned by successive writing calls. */
    private val bodies = ArrayDeque<String>()
    val writeRequests = mutableListOf<LlmRequest>()

    private fun body(extra: String = "") = buildString {
        append("Je vous adresse ma candidature spontanée pour un contrat en alternance comme développeuse ")
        append("chez EXEMPLE LOGICIEL à partir de septembre 2027. Vos solutions de planification m'intéressent. ")
        append(extra)
        repeat(14) {
            append(
                "Je souhaite mettre mes compétences en Kotlin et en tests au service de projets concrets et utiles. ",
            )
        }
    }

    private val email = buildString {
        append("Je vous adresse ma candidature spontanée en alternance chez EXEMPLE LOGICIEL. ")
        repeat(6) { append("Vous trouverez ma lettre et mon CV en pièces jointes pour un premier échange. ") }
    }

    private val model = object : LlmProvider {
        override val id = "fake"
        override suspend fun complete(request: LlmRequest): LlmResult {
            val text = if (request.system.contains("Tu relis")) {
                """{"ok":true,"unsupported_claims":[],"candidate_errors":[],"spelling_errors":[]}"""
            } else {
                writeRequests += request
                """{"body":${JsonPrimitive(bodies.removeFirst())},"email_body":${JsonPrimitive(email)},
                   "facts":[{"claim":"Solutions de planification","excerpt_id":1}]}"""
            }
            return LlmResult.Success(text, TokenUsage(1, 1), 1)
        }
        override suspend fun estimateCost(request: LlmRequest) = CostEstimate(0, 0, null, null)
        override suspend fun listModels() = Result.success(emptyList<String>())
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, TargetDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun TestScope.generator(): Pair<LetterGenerator, Long> {
        db.profileDao().upsert(
            Profile("Camille", "Martin", "0600000000", "camille@example.org", "Aix-en-Provence").asEntity(1),
        )
        val cvId = db.cvDao().insertDocument(
            CvDocumentEntity(0, "CV", "cv.pdf", 1, 1, true, "x", CvParseState.VALIDATED),
        )
        db.cvDao().upsertParsed(CvParsedEntity(cvId, """{"skills":["Kotlin"]}""", null, 1, 1))
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        val id = campaigns.create("C")
        val c = campaigns.get(id)!!
        campaigns.save(
            c.copy(
                criteria = c.criteria.copy(
                    contracts = setOf(ContractType.ALTERNANCE),
                    startDate = "2027-09-01",
                    romeJobs = listOf(RomeRef("M1805", "Développeur / Développeuse informatique")),
                ),
            ),
        )
        val dao = db.companyDao()
        listOf("552100554" to "EXEMPLE LOGICIEL", "542051180" to "AUTRE SOCIETE").forEach { (siren, name) ->
            dao.upsertRegisterData(
                siren, name, name, "62.01Z", "12", "5710", false, false, true, null, null, false, "", 1,
            )
        }
        dao.insertExcerpts(
            listOf(CompanyExcerptEntity(1, "552100554", "https://exemple.fr/", "HOME", "Accueil", "Planification", 1)),
        )
        val settings =
            AiSettingsRepository(
                PreferenceDataStoreFactory.create(scope = backgroundScope) {
                    File(tmp.newFolder(), "ai.preferences_pb")
                },
            )
        settings.setAssignment(TaskAssignment(LlmTask.LETTER_WRITE, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        settings.setAssignment(TaskAssignment(LlmTask.LETTER_CHECK, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = model
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val prompts = PromptRepository({ File("../ai/src/main/assets/$it").takeIf(File::exists)?.readText() })
        val generator = LetterGenerator(
            campaigns = campaigns,
            companies = dao,
            cvs = db.cvDao(),
            profiles = db.profileDao(),
            referential = ReferentialRepository({ File("src/main/assets/$it").readText() }, Dispatchers.Unconfined),
            writer = LetterWritingService(AiTaskRunner(settings, factory) {}, prompts),
            settings = LetterSettingsRepository(context),
        )
        return generator to id
    }

    @Test
    fun regeneratesWithTheProblemsThenAccepts() = runTest(timeout = 3.minutes) {
        bodies += listOf(body("Une équipe — soudée. "), body("Comme AUTRE SOCIETE, vous innovez. "), body())
        val (generator, id) = generator()

        val letter = generator.generate(id, "552100554", LetterTone.PRO_SOBRE)

        assertThat(letter.status).isEqualTo(LetterStatus.READY)
        assertThat(letter.attempts).isEqualTo(3)
        assertThat(letter.salutation).isEqualTo("Madame, Monsieur,")
        assertThat(letter.subject).isEqualTo("Candidature spontanée - Alternance Développeur - Camille Martin")
        assertThat(writeRequests[1].user).contains("tiret cadratin")
        assertThat(writeRequests[2].user).contains("AUTRE SOCIETE")
        assertThat(db.companyDao().getLetter(id, "552100554", "PRO_SOBRE")!!.status).isEqualTo("READY")
    }

    @Test
    fun blocksAfterThreeFailedAttempts() = runTest(timeout = 3.minutes) {
        repeat(3) { bodies += body("Je suis passionnée. ") }
        val (generator, id) = generator()

        val letter = generator.generate(id, "552100554", LetterTone.DIRECT)

        assertThat(letter.status).isEqualTo(LetterStatus.BLOCKED)
        assertThat(letter.blockReasons.joinToString()).contains("passionnée")
        assertThat(db.companyDao().getLetter(id, "552100554", "DIRECT")!!.status).isEqualTo("BLOCKED")
    }
}
