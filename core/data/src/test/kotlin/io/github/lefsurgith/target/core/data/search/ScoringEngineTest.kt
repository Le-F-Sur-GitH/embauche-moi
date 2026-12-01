package io.github.lefsurgith.target.core.data.search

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
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.ai.score.ScoringService
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.RoomAiCallRecorder
import io.github.lefsurgith.target.core.data.repository.SwipeRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.database.entity.SearchRunEntity
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.DismissReason
import io.github.lefsurgith.target.core.model.cv.CvParseState
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScoringEngineTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: TargetDatabase
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val site = "https://exemple-logiciel.fr/"

    /** Score answer per SIREN, and whether the reviewer agrees. */
    private val scores = mutableMapOf<String, Int>()
    private var noCredit = false
    private var retiredModel = false
    private val reviewerAgrees = mutableMapOf<String, Boolean>()
    private var citeUnknownSource = false
    private var citeVariantSource = false

    private val model = object : LlmProvider {
        override val id = "fake"
        override suspend fun complete(request: LlmRequest): LlmResult {
            if (retiredModel) {
                return LlmResult.Failure(io.github.lefsurgith.target.core.ai.LlmError.InvalidRequest(404, null), 1)
            }
            if (noCredit) return LlmResult.Failure(io.github.lefsurgith.target.core.ai.LlmError.QuotaExhausted, 1)
            val siren = scores.keys.first { request.user.contains(it) }
            val text = if (request.system.contains("contre-vérifies")) {
                """{"agrees":${reviewerAgrees[siren] ?: true},"issues":[]}"""
            } else {
                val url = when {
                    citeUnknownSource -> "https://invente.example/"
                    citeVariantSource -> "http://www.exemple-logiciel.fr"
                    else -> site
                }
                val extra = if (citeVariantSource) {
                    """,{"text":"Raison inventée","source_url":"https://invente.example/"}"""
                } else {
                    ""
                }
                """{"siren":"$siren","score":${scores.getValue(siren)},"verdict":"KEEP",
                   "reasons":[{"text":"Éditeur de logiciels de planification","source_url":"$url"}$extra],
                   "red_flags":[],"target_service":"Direction technique"}"""
            }
            return LlmResult.Success(text, TokenUsage(10_000, 1_000), 1)
        }
        override suspend fun estimateCost(request: LlmRequest) = CostEstimate(1, 1, 0.01, 0.02)
        override suspend fun listModels() = Result.success(emptyList<String>())
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, TargetDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun TestScope.setup(budget: Double = 5.0): Pair<ScoringEngine, Long> {
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        val cvId = db.cvDao().insertDocument(
            CvDocumentEntity(0, "CV", "cv.pdf", 1, 1, true, "x", CvParseState.VALIDATED),
        )
        db.cvDao().upsertParsed(CvParsedEntity(cvId, """{"skills":["Kotlin"],"tools":["Android"]}""", null, 1, 1))
        val id = campaigns.create("C")
        campaigns.save(campaigns.get(id)!!.copy(aiBudgetUsd = budget))
        db.companyDao().upsertRun(SearchRunEntity(id, "DONE", "[]", "DONE", 0, 0, 0, null, 1, 1))
        scores.keys.forEach { siren ->
            register(siren, group = "", at = 1)
            db.companyDao().insertCandidate(
                CampaignCompanyEntity(
                    id, siren, null, "1 RUE", "13100", "AIX", "13", 43.5, 5.4, true, true, 3.0,
                    CandidateStatus.KEPT, "", 1,
                ),
            )
            db.companyDao().setSite(siren, site, "VALIDATED_SIREN", site + "mentions", 1)
            db.companyDao().replaceExcerpts(
                siren,
                listOf(CompanyExcerptEntity(0, siren, site, "HOME", "Accueil", "Logiciels de planification", 1)),
            )
        }
        val settings =
            AiSettingsRepository(
                PreferenceDataStoreFactory.create(scope = backgroundScope) {
                    File(tmp.newFolder(), "ai.preferences_pb")
                },
            )
        settings.setAssignment(TaskAssignment(LlmTask.SCORING, AiProviderId.ANTHROPIC, OPUS))
        settings.setAssignment(TaskAssignment(LlmTask.SCORING_REVIEW, AiProviderId.GEMINI, "reviewer"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = model
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val prompts = PromptRepository({ File("../ai/src/main/assets/$it").takeIf(File::exists)?.readText() })
        val runner = AiTaskRunner(settings, factory, RoomAiCallRecorder(db.aiCallLogDao()))
        val engine = ScoringEngine(
            campaigns = campaigns,
            companies = db.companyDao(),
            cvs = db.cvDao(),
            profiles = db.profileDao(),
            calls = db.aiCallLogDao(),
            referential = ReferentialRepository({ File("src/main/assets/$it").readText() }, Dispatchers.Unconfined),
            scoring = ScoringService(runner, prompts, settings, factory),
            sites = { error("sites are already read in this test") },
        )
        return engine to id
    }

    private suspend fun register(siren: String, group: String, at: Long) = db.companyDao().upsertRegisterData(
        siren, "SOCIETE $siren", "SOCIETE $siren", "62.01Z", "12", "5710", false, false, true, null, null, false,
        group, at,
    )

    @Test
    fun proposesOnlyAboveThresholdWithReviewerAgreement() = runTest(timeout = 3.minutes) {
        scores += mapOf("552100554" to 85, "542051180" to 40, "732829320" to 90)
        reviewerAgrees["732829320"] = false
        val (engine, id) = setup()

        engine.run(id) { _, _, _ -> }

        val dao = db.companyDao()
        assertThat(dao.countByStatus(id, CandidateStatus.PROPOSED)).isEqualTo(1)
        assertThat(dao.countByStatus(id, CandidateStatus.SCORED)).isEqualTo(2)
        val score = dao.getScore(id, "552100554")!!
        assertThat(score.reasonsJson).contains(site)
        assertThat(score.model).isEqualTo("ANTHROPIC/$OPUS")
        assertThat(score.reviewerModel).isEqualTo("GEMINI/reviewer")
        assertThat(dao.getScore(id, "732829320")!!.reviewConfirmed).isFalse()
        // Below the threshold: never proposed, so not sent to the reviewer (time and cost saved).
        assertThat(dao.getScore(id, "542051180")!!.reviewerModel).isNull()
    }

    @Test
    fun unsourcedReasonsAreNeverProposed() = runTest(timeout = 3.minutes) {
        scores["552100554"] = 95
        citeUnknownSource = true
        val (engine, id) = setup()

        engine.run(id) { _, _, _ -> }

        assertThat(db.companyDao().countByStatus(id, CandidateStatus.PROPOSED)).isEqualTo(0)
        assertThat(db.companyDao().getScore(id, "552100554")!!.reviewIssuesJson).contains("Notation impossible")
    }

    @Test
    fun stopsAtTheCampaignBudget() = runTest(timeout = 3.minutes) {
        scores += mapOf("552100554" to 85, "542051180" to 85)
        // Scorer Opus 5.5: 10k in + 1k out = 0.06 $; the Gemini reviewer has no known price (counted 0).
        val (engine, id) = setup(budget = 0.05)

        assertThrows(ScoringStopped::class.java) { kotlinx.coroutines.runBlocking { engine.run(id) { _, _, _ -> } } }
        assertThat(db.companyDao().countByStatus(id, CandidateStatus.KEPT)).isEqualTo(1)
        assertThat(db.companyDao().getRun(id)!!.error).contains("Budget IA")
    }

    @Test
    fun swipeRulesGroupsUndoAndSuggestions() = runTest(timeout = 3.minutes) {
        scores += mapOf("552100554" to 85, "542051180" to 85, "732829320" to 85, "443061841" to 85)
        val (engine, id) = setup()
        engine.run(id) { _, _, _ -> }
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        val swipe = SwipeRepository(context, db.companyDao(), db.exclusionDao(), campaigns, engine)
        assertThat(swipe.cards(id).first()).hasSize(4)

        // Same holding: the second right swipe raises an alert.
        register("552100554", group = "999999999", at = 2)
        register("542051180", group = "999999999", at = 2)
        swipe.select(id, "552100554")
        assertThat(swipe.groupConflict("542051180")?.otherLegalName).isEqualTo("SOCIETE 552100554")
        assertThat(swipe.groupConflict("732829320")).isNull()

        swipe.dismiss(id, "542051180", DismissReason.SECTOR)
        swipe.undo(id, "542051180")
        assertThat(swipe.cards(id).first().map { it.company.siren }).contains("542051180")

        swipe.excludeForever(id, "443061841")
        assertThat(
            db.exclusionDao().exists(io.github.lefsurgith.target.core.model.ExclusionType.COMPANY, "443061841"),
        ).isTrue()

        listOf("542051180", "732829320").forEach { swipe.dismiss(id, it, DismissReason.SECTOR) }
        db.companyDao().setStatus(id, "552100554", CandidateStatus.DISMISSED, DismissReason.SECTOR.name, 1)
        val suggestion = swipe.suggestions(id).first().single()
        assertThat(suggestion.text).contains("62.01Z")
        swipe.apply(id, suggestion)
        assertThat(campaigns.get(id)!!.criteria.exclusions.map { it.value }).contains("62.01Z")
    }

    @Test
    fun noCreditStopsScoringWithoutMarkingCompanies() = runTest(timeout = 3.minutes) {
        scores += mapOf("552100554" to 85, "542051180" to 85)
        noCredit = true
        val (engine, id) = setup()

        val error =
            assertThrows(ScoringStopped::class.java) {
                kotlinx.coroutines.runBlocking { engine.run(id) { _, _, _ -> } }
            }

        assertThat(error.message).contains("facturation")
        // Nothing was judged: both companies wait for scoring once the account is fixed.
        assertThat(db.companyDao().countByStatus(id, CandidateStatus.KEPT)).isEqualTo(2)
    }

    @Test
    fun retiredModelStopsScoringAndPastFailuresAreScoredAgain() = runTest(timeout = 3.minutes) {
        scores += mapOf("552100554" to 85, "542051180" to 85)
        retiredModel = true
        val (engine, id) = setup()

        val error =
            assertThrows(ScoringStopped::class.java) {
                kotlinx.coroutines.runBlocking { engine.run(id) { _, _, _ -> } }
            }
        assertThat(error.message).contains("n'existe plus")
        assertThat(db.companyDao().countByStatus(id, CandidateStatus.KEPT)).isEqualTo(2)

        // A company marked unscorable by an older version comes back once the model works again.
        db.companyDao().setStatus(id, "552100554", CandidateStatus.SCORED, null, null)
        db.companyDao().upsertScore(
            io.github.lefsurgith.target.core.database.entity.CompanyScoreEntity(
                id, "552100554", 0, "REJECT", "[]", "[]", "", false,
                """["Notation impossible : Requête refusée par Google Gemini (erreur 404)."]""", "", null, 1,
            ),
        )
        retiredModel = false
        engine.run(id) { _, _, _ -> }
        assertThat(db.companyDao().countByStatus(id, CandidateStatus.PROPOSED)).isEqualTo(2)
    }

    @Test
    fun sourceUrlsCopiedWithSmallDifferencesAreAccepted() = runTest(timeout = 3.minutes) {
        scores["552100554"] = 85
        citeVariantSource = true
        val (engine, id) = setup()

        engine.run(id) { _, _, _ -> }

        assertThat(db.companyDao().countByStatus(id, CandidateStatus.PROPOSED)).isEqualTo(1)
        // The reason citing a source that was not provided is dropped, the other one keeps the exact URL.
        val reasons = db.companyDao().getScore(id, "552100554")!!.reasonsJson
        assertThat(reasons).contains(site)
        assertThat(reasons).doesNotContain("invente.example")
    }
}

private val OPUS = io.github.lefsurgith.target.core.ai.ModelPricing.pricedModels(
    io.github.lefsurgith.target.core.model.ai.AiProviderId.ANTHROPIC,
).first {
    it.endsWith("opus-5-5")
}
