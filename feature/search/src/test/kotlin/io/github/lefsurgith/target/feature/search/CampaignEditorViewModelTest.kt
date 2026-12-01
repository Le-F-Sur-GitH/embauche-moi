package io.github.lefsurgith.target.feature.search

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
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
import io.github.lefsurgith.target.core.ai.cv.CvParsingService
import io.github.lefsurgith.target.core.ai.naf.NafMappingService
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.PlaceRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.documents.CvFileStore
import io.github.lefsurgith.target.core.documents.PdfTextExtractor
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.network.geo.GeoApiClient
import io.github.lefsurgith.target.feature.search.editor.CampaignEditorViewModel
import io.github.lefsurgith.target.feature.search.editor.EditorUiState
import io.github.lefsurgith.target.feature.search.editor.MappingState
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CampaignEditorViewModelTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: TargetDatabase
    private lateinit var server: MockWebServer
    private val dataStoreScope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Fake model for NAF mapping: always proposes two real codes. */
    private val fakeModel = object : LlmProvider {
        override val id = "fake"
        override suspend fun complete(request: LlmRequest): LlmResult = LlmResult.Success(
            """{"proposals":[{"code":"62.01Z","reason":"logiciels"},{"code":"58.29C","reason":"éditeurs"}]}""",
            TokenUsage(1, 1),
            1,
        )
        override suspend fun estimateCost(request: LlmRequest) = CostEstimate(0, 0, null, null)
        override suspend fun listModels() = Result.success(emptyList<String>())
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, TargetDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        dataStoreScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        db.close()
        server.close()
    }

    private suspend fun TestScope.viewModel(savedDraft: String? = null): Pair<CampaignEditorViewModel, Long> {
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        val id = campaigns.create("Alternance Android")
        // Own real scope: the ViewModel reads these settings from its own dispatcher, not the test's
        // virtual clock (tying both together made the test hang intermittently on CI).
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create(scope = dataStoreScope) { File(tmp.newFolder(), "ai.preferences_pb") },
        )
        settings.setAssignment(TaskAssignment(LlmTask.NAF_MAPPING, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = fakeModel
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val prompts = PromptRepository(readAsset = { path ->
            runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()
        })
        val runner = AiTaskRunner(settings, factory) {}
        val referential = ReferentialRepository(
            readAsset = { path -> context.assets.open(path).bufferedReader().use { it.readText() } },
            ioDispatcher = Dispatchers.Unconfined,
        )
        val places =
            PlaceRepository(
                GeoApiClient(
                    OkHttpClient(),
                    Json {
                        ignoreUnknownKeys = true
                    },
                    server.url("/").toString().trimEnd('/'),
                ),
            )
        val cvs =
            CvRepository(db.cvDao(), CvFileStore(context), PdfTextExtractor(context), CvParsingService(runner, prompts))
        val handle =
            SavedStateHandle(
                mapOf("campaignId" to id) + (
                    savedDraft?.let {
                        mapOf("campaign_draft" to it)
                    } ?: emptyMap()
                    ),
            )
        val vm =
            CampaignEditorViewModel(campaigns, referential, places, NafMappingService(runner, prompts), cvs, handle)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        vm.state.first { it.draft != null }
        return vm to id
    }

    /** The state combines several flows (Room among them): wait for the expected value, never read it at once. */
    private suspend fun CampaignEditorViewModel.awaitState(predicate: (EditorUiState) -> Boolean) =
        state.first(predicate)

    @Test
    fun aiProposalsAreAddedOnlyWhenTicked() = runTest(timeout = 3.minutes) {
        val (vm, _) = viewModel()
        vm.editCriteria { it.copy(freeSectorText = "éditeurs d'applis mobiles") }
        vm.proposeNafFromText()
        val proposals = vm.awaitState { it.mapping is MappingState.Proposals }.mapping as MappingState.Proposals
        assertThat(proposals.items.map { it.code }).containsExactly("62.01Z", "58.29C")

        vm.toggleProposal("62.01Z")
        vm.acceptProposals()

        val sectors = vm.awaitState { it.draft!!.criteria.sectors.isNotEmpty() }.draft!!.criteria.sectors
        assertThat(sectors.map { it.code }).containsExactly("62.01Z")
        assertThat(sectors.single().fromAi).isTrue()
        assertThat(sectors.single().label).isEqualTo("Programmation informatique")
    }

    @Test
    fun wholeFranceReplacesOtherZonesAndViceVersa() = runTest(timeout = 3.minutes) {
        val (vm, _) = viewModel()
        vm.addZone(Zone.Department("13", "Bouches-du-Rhône"))
        vm.addZone(Zone.France)
        assertThat(vm.awaitState { it.draft!!.criteria.zones == listOf(Zone.France) }.draft!!.criteria.zones)
            .containsExactly(Zone.France)
        vm.addZone(Zone.Region("93", "Provence-Alpes-Côte d'Azur"))
        val region = Zone.Region("93", "Provence-Alpes-Côte d'Azur")
        assertThat(vm.awaitState { region in it.draft!!.criteria.zones }.draft!!.criteria.zones).containsExactly(region)
    }

    @Test
    fun cityZoneUsesTheApiCentreAndChosenRadius() = runTest(timeout = 3.minutes) {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                """[{"nom":"Aix-en-Provence","code":"13001","codesPostaux":["13100"],"codeDepartement":"13",
                    "centre":{"type":"Point","coordinates":[5.4474,43.5283]}}]""",
            ).build(),
        )
        val (vm, _) = viewModel()
        vm.searchCity("aix")
        val city = vm.awaitState { it.cityResults.isNotEmpty() }.cityResults.single()
        vm.pickCity(city)
        vm.changeRadius(35)
        vm.addPendingCity()

        val zone = vm.awaitState {
            it.draft!!.criteria.zones.isNotEmpty()
        }.draft!!.criteria.zones.single() as Zone.Radius
        assertThat(zone.city).isEqualTo("Aix-en-Provence")
        assertThat(zone.radiusKm).isEqualTo(35)
        assertThat(zone.latitude).isWithin(1e-6).of(43.5283)
    }

    @Test
    fun invalidSirenIsRefused() = runTest(timeout = 3.minutes) {
        val (vm, _) = viewModel()
        vm.changeExclusionType(ExclusionType.COMPANY)
        vm.changeExclusionInput("123456789")
        vm.addExclusion()
        val refused = vm.awaitState { it.exclusionError != null }
        assertThat(refused.draft!!.criteria.exclusions).isEmpty()

        vm.changeExclusionInput("552 100 554")
        vm.addExclusion()
        val added = vm.awaitState { it.draft!!.criteria.exclusions.isNotEmpty() }
        assertThat(added.draft!!.criteria.exclusions.single().value).isEqualTo("552100554")
    }

    @Test
    fun markReadyListsWhatIsMissingAndSavesTheDraft() = runTest(timeout = 3.minutes) {
        val (vm, id) = viewModel()
        vm.edit { it.copy(threshold = 85) }
        vm.markReady()

        val state = vm.awaitState { it.problems.isNotEmpty() }
        assertThat(state.problems.joinToString()).contains("contrat")
        assertThat(state.problems.joinToString()).contains("Validez un CV")
        assertThat(CampaignRepository(db.campaignDao(), db.cvDao()).get(id)!!.threshold).isEqualTo(85)
    }
}
