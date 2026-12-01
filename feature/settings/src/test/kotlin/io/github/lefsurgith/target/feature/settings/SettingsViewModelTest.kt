package io.github.lefsurgith.target.feature.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.LlmRequest
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.data.repository.AiConfigRepository
import io.github.lefsurgith.target.core.data.repository.SourceSettingsRepository
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import io.github.lefsurgith.target.core.network.source.SireneClient
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class SettingsViewModelTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class MemorySecrets : SecretStore {
        val values = MutableStateFlow<Map<SecretKey, String>>(emptyMap())
        override suspend fun put(key: SecretKey, value: String) = values.update { it + (key to value) }
        override suspend fun get(key: SecretKey) = values.value[key]
        override suspend fun remove(key: SecretKey) = values.update { it - key }
        override fun observeStoredKeys(): Flow<Set<SecretKey>> = values.map { it.keys }
        override suspend fun clear() = values.update { emptyMap() }

        private fun MutableStateFlow<Map<SecretKey, String>>.update(
            f: (Map<SecretKey, String>) -> Map<SecretKey, String>,
        ) {
            value = f(value)
        }
    }

    /** Accepts only the key "good-key". */
    private class KeyCheckingFactory : LlmProviderFactory {
        override suspend fun create(provider: AiProviderId): LlmProvider = provider(accepts = true)

        override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?): LlmProvider =
            provider(accepts = apiKey == "good-key" || baseUrl == "http://10.0.0.2:11434")

        private fun provider(accepts: Boolean) = object : LlmProvider {
            override val id = "fake"
            override suspend fun complete(request: LlmRequest): LlmResult = error("unused")
            override suspend fun estimateCost(request: LlmRequest) = CostEstimate(0, 0, null, null)
            override suspend fun listModels(): Result<List<String>> = if (accepts) {
                Result.success(
                    listOf("model-a", "model-b"),
                )
            } else {
                Result.failure(IllegalStateException("401"))
            }
        }
    }

    private val secrets = MemorySecrets()

    private val db by lazy {
        androidx.room.Room.inMemoryDatabaseBuilder(
            androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            io.github.lefsurgith.target.core.database.TargetDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    private fun TestScope.viewModel(): Pair<SettingsViewModel, AiSettingsRepository> {
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "ai.preferences_pb") },
        )
        val ft = io.github.lefsurgith.target.core.network.signal.FranceTravailClient(
            OkHttpClient(),
            Json,
            "http://127.0.0.1:9/token",
            "http://127.0.0.1:9",
        )
        val signals = io.github.lefsurgith.target.core.data.search.SignalCollector(
            db.companyDao(),
            io.github.lefsurgith.target.core.data.repository.CampaignRepository(db.campaignDao(), db.cvDao()),
            secrets,
            ft,
            io.github.lefsurgith.target.core.network.signal.LaBonneAlternanceClient(
                OkHttpClient(),
                Json,
                "http://127.0.0.1:9",
            ),
        )
        val sources =
            SourceSettingsRepository(secrets, SireneClient(OkHttpClient(), Json, "http://127.0.0.1:9"), ft, signals)
        val contacts = io.github.lefsurgith.target.core.data.contact.ContactSettingsRepository(
            androidx.test.core.app.ApplicationProvider.getApplicationContext(),
        )
        val vm = SettingsViewModel(AiConfigRepository(secrets, settings, KeyCheckingFactory()), sources, contacts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        return vm to settings
    }

    @Test
    fun `a rejected key is not saved and the dialog shows an error`() = runTest {
        val (vm, _) = viewModel()
        vm.openKeyDialog(AiProviderId.OPENAI)
        vm.changeKeyInput("bad-key")
        vm.testAndSaveKey()

        vm.state.first { it.keyDialog?.error != null }
        assertThat(secrets.values.value).isEmpty()
    }

    @Test
    fun `an accepted key is saved and the provider shows as configured`() = runTest {
        val (vm, _) = viewModel()
        vm.openKeyDialog(AiProviderId.ANTHROPIC)
        vm.changeKeyInput(" good-key ")
        vm.testAndSaveKey()

        val state = vm.state.first { it.configuredProviders.isNotEmpty() }
        assertThat(state.configuredProviders).containsExactly(AiProviderId.ANTHROPIC)
        assertThat(state.keyDialog).isNull()
        assertThat(secrets.values.value[SecretKey.aiApiKey(AiProviderId.ANTHROPIC)]).isEqualTo("good-key")
    }

    @Test
    fun `Ollama is configured by its address`() = runTest {
        val (vm, settings) = viewModel()
        vm.openKeyDialog(AiProviderId.OLLAMA)
        vm.changeKeyInput("http://10.0.0.2:11434")
        vm.testAndSaveKey()

        val state = vm.state.first { it.configuredProviders.isNotEmpty() }
        assertThat(state.configuredProviders).containsExactly(AiProviderId.OLLAMA)
        assertThat(secrets.values.value).isEmpty()
        assertThat(settings.ollamaBaseUrl.first()).isEqualTo("http://10.0.0.2:11434")
    }

    @Test
    fun `warns when the reviewer is the scorer`() = runTest {
        val (vm, settings) = viewModel()
        settings.setAssignment(TaskAssignment(LlmTask.SCORING, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        settings.setAssignment(TaskAssignment(LlmTask.SCORING_REVIEW, AiProviderId.ANTHROPIC, "test-opus-5-5"))
        vm.state.first { it.reviewerSameAsScorer }

        settings.setAssignment(TaskAssignment(LlmTask.SCORING_REVIEW, AiProviderId.GEMINI, "some-gemini"))
        val state = vm.state.first { it.assignments[LlmTask.SCORING_REVIEW]?.provider == AiProviderId.GEMINI }
        assertThat(state.reviewerSameAsScorer).isFalse()
    }

    @Test
    fun `assignment dialog loads the provider models and saves the choice`() = runTest {
        val (vm, settings) = viewModel()
        secrets.put(SecretKey.aiApiKey(AiProviderId.MISTRAL), "good-key")
        vm.state.first { AiProviderId.MISTRAL in it.configuredProviders }

        vm.openAssignment(LlmTask.CV_PARSE)
        val dialog = vm.state.first { it.assignmentDialog?.models?.containsKey(AiProviderId.MISTRAL) == true }
        assertThat(dialog.assignmentDialog!!.models[AiProviderId.MISTRAL]).containsExactly("model-a", "model-b")

        vm.editAssignment { it.copy(model = "model-b") }
        vm.saveAssignment()
        val saved = settings.assignments.first { LlmTask.CV_PARSE in it }
        assertThat(saved[LlmTask.CV_PARSE]).isEqualTo(TaskAssignment(LlmTask.CV_PARSE, AiProviderId.MISTRAL, "model-b"))
    }
}
