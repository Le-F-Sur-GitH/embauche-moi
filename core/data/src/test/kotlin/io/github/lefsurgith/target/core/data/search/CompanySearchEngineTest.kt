package io.github.lefsurgith.target.core.data.search

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.ai.site.SiteProposalService
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.NafRef
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.RejectionReason
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.network.crawl.PoliteFetcher
import io.github.lefsurgith.target.core.network.crawl.SiteCrawler
import io.github.lefsurgith.target.core.network.source.BodaccClient
import io.github.lefsurgith.target.core.network.source.GeocodingClient
import io.github.lefsurgith.target.core.network.source.RechercheEntreprisesClient
import io.github.lefsurgith.target.core.network.source.SireneClient
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanySearchEngineTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: TargetDatabase
    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }

    /** Page 2 of the company search fails while this is true (simulates a network outage). */
    @Volatile private var failPage2 = false
    private val searchPages = mutableListOf<String>()

    private fun company(siren: String, name: String, cp: String, city: String, lat: String?, lon: String?) = """
        {"siren":"$siren","nom_complet":"$name","nom_raison_sociale":"$name","activite_principale":"62.01Z",
         "tranche_effectif_salarie":"12","nature_juridique":"5710","etat_administratif":"A",
         "matching_etablissements":[{"siret":"${siren}00012","adresse":"1 RUE X $cp $city","code_postal":"$cp",
            "libelle_commune":"$city","latitude":${lat?.let {
        "\"$it\""
    } ?: "null"},"longitude":${lon?.let { "\"$it\"" } ?: "null"},
            "est_siege":true,"etat_administratif":"A"}],"complements":{"est_association":false}}
    """.trimIndent()

    private val dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val url = request.url
            return when (url.encodedPath) {
                "/near_point" -> {
                    val page = url.queryParameter("page")!!
                    searchPages += page
                    when {
                        page == "1" -> ok(
                            """{"results":[${company(
                                "111111118",
                                "ALPHA DEV",
                                "13100",
                                "AIX-EN-PROVENCE",
                                "43.53",
                                "5.45",
                            )},
                                ${company("222222226", "BETA SOFT", "13090", "AIX-EN-PROVENCE", "43.52", "5.42")}],
                               "page":1,"total_pages":2,"total_results":3}""",
                        )

                        failPage2 -> MockResponse.Builder().code(503).build()

                        else -> ok(
                            """{"results":[${company(
                                "333333335",
                                "GAMMA LOG",
                                "13290",
                                "AIX-EN-PROVENCE",
                                null,
                                null,
                            )}],
                               "page":2,"total_pages":2,"total_results":3}""",
                        )
                    }
                }

                "/api/explore/v2.1/catalog/datasets/annonces-commerciales/records" ->
                    ok("""{"total_count":1,"results":[{"registre":["222222226"],"dateparution":"2026-05-02"}]}""")

                "/geocodage/search" ->
                    ok(
                        """{"features":[{"geometry":{"coordinates":[5.37,43.48]},"properties":{"score":0.95,"label":"x"}}]}""",
                    )

                else -> MockResponse.Builder().code(404).build()
            }
        }
    }

    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    private object NoSecrets : SecretStore {
        override suspend fun put(key: SecretKey, value: String) = Unit
        override suspend fun get(key: SecretKey): String? = null
        override suspend fun remove(key: SecretKey) = Unit
        override fun observeStoredKeys(): Flow<Set<SecretKey>> = flowOf(emptySet())
        override suspend fun clear() = Unit
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TargetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer().apply {
            this.dispatcher = this@CompanySearchEngineTest.dispatcher
            start()
        }
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    /** Site enrichment without any candidate: keeps the test offline. */
    private fun offlineSites(): SiteEnricher {
        val settings = AiSettingsRepository(
            PreferenceDataStoreFactory.create { File(tmp.newFolder(), "ai.preferences_pb") },
        )
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = error("no AI in this test")
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val proposals =
            SiteProposalService(
                AiTaskRunner(settings, factory) {
                },
                PromptRepository({ File("../ai/src/main/assets/$it").takeIf(File::exists)?.readText() }),
            )
        return SiteEnricher(
            db.companyDao(),
            SiteCrawler(PoliteFetcher(OkHttpClient())),
            proposals,
            LogoStore(ApplicationProvider.getApplicationContext()),
        )
            .also { it.nameCandidates = { emptyList() } }
    }

    private suspend fun engineWithReadyCampaign(allSectors: Boolean = false): Pair<CompanySearchEngine, Long> {
        val base = server.url("/").toString().trimEnd('/')
        val http = OkHttpClient()
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        db.cvDao().insertDocument(
            CvDocumentEntity(
                displayName = "CV",
                storedFileName = "cv.pdf",
                sizeBytes = 1,
                importedAt = 1,
                isDefault = true,
                extractedText = "x",
                parseState = CvParseState.VALIDATED,
            ),
        )
        val id = campaigns.create("Alternance Aix")
        val c = campaigns.get(id)!!
        campaigns.save(
            c.copy(
                criteria = c.criteria.copy(
                    contracts = setOf(ContractType.ALTERNANCE),
                    romeJobs = listOf(RomeRef("M1805", "Développeur")),
                    sectors = if (allSectors) emptyList() else listOf(NafRef("62", "Programmation", NafLevel.DIVISION)),
                    allSectors = allSectors,
                    zones = listOf(Zone.Radius("Aix-en-Provence", "13001", "13100", 43.5283, 5.4474, 20)),
                ),
            ),
        )
        campaigns.markReady(id)
        val engine = CompanySearchEngine(
            campaigns = campaigns,
            referential = ReferentialRepository({ File("src/main/assets/$it").readText() }, Dispatchers.Unconfined),
            companies = db.companyDao(),
            exclusions = db.exclusionDao(),
            recherche = RechercheEntreprisesClient(http, json, base),
            bodacc = BodaccClient(http, json, base),
            geocoding = GeocodingClient(http, json, base),
            sirene = SireneClient(http, json, base),
            secrets = NoSecrets,
            sites = offlineSites(),
            jobs = JobProfiles(
                { _, _ ->
                    io.github.lefsurgith.target.core.model.company.JobProfile(
                        coreDivisions = setOf("62"),
                        coreMinBand = "11",
                        hostDivisions = setOf("86"),
                        hostMinBand = "22",
                        excludedDivisions = setOf("47"),
                    )
                },
                ReferentialRepository({ File("src/main/assets/$it").readText() }, Dispatchers.Unconfined),
            ),
            signals = SignalCollector(
                db.companyDao(),
                campaigns,
                NoSecrets,
                io.github.lefsurgith.target.core.network.signal.FranceTravailClient(http, json, "$base/token", base),
                io.github.lefsurgith.target.core.network.signal.LaBonneAlternanceClient(http, json, base),
            ),
        )
        return engine to id
    }

    @Test
    fun searchCollectsChecksAndFilters() = runTest {
        val (engine, id) = engineWithReadyCampaign()
        val phases = mutableListOf<SearchPhase>()

        engine.prepare(id)
        engine.run(id) { phases += it.phase }

        val dao = db.companyDao()
        val run = dao.getRun(id)!!
        assertThat(run.state).isEqualTo(RunState.DONE.name)
        assertThat(run.collected).isEqualTo(3)
        assertThat(phases).contains(SearchPhase.BODACC)
        assertThat(phases.last()).isEqualTo(SearchPhase.DONE)

        val kept = dao.observeKept(id).first().map { it.company.legalName }
        // GAMMA had no coordinates: geocoded, then inside the zone.
        assertThat(kept).containsExactly("ALPHA DEV", "GAMMA LOG")
        val reasons = dao.observeRejectionCounts(id).first().single()
        assertThat(reasons.reasons).isEqualTo(RejectionReason.COLLECTIVE_PROCEDURE.name)
        assertThat(dao.get("222222226")!!.collectiveProcedureDate).isEqualTo("2026-05-02")
        // Planned queries use the division's subclasses, a capped radius and active companies only.
        val search = server.takeRequest().url
        assertThat(search.queryParameter("activite_principale")).contains("62.01Z")
        assertThat(search.queryParameter("radius")).isEqualTo("20.0")
    }

    @Test
    fun largestCompaniesAreAskedForFirst() = runTest {
        val (engine, id) = engineWithReadyCampaign()
        engine.prepare(id)
        engine.run(id) {}
        val bands = generateSequence { server.takeRequest(0, java.util.concurrent.TimeUnit.SECONDS) }
            .mapNotNull { it.url.queryParameter("tranche_effectif_salarie") }
            .distinct()
            .toList()
        assertThat(bands).isNotEmpty()
        assertThat(bands).isInOrder(Comparator.reverseOrder<String>())
    }

    @Test
    fun allSectorsSearchesWithoutSectorFilter() = runTest {
        val (engine, id) = engineWithReadyCampaign(allSectors = true)
        engine.prepare(id)
        engine.run(id) {}

        // The job's own activities are collected first, then every sector.
        val first = server.takeRequest().url
        assertThat(first.queryParameter("activite_principale")).isEqualTo("62.01Z,62.02A,62.02B,62.03Z,62.09Z")
        val all = generateSequence { server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS)?.url }
            .filter { it.encodedPath.contains("search") }
            .toList()
        assertThat(all.any { it.queryParameter("activite_principale") == null }).isTrue()
        assertThat(db.companyDao().observeKept(id).first().map { it.company.legalName })
            .containsExactly("ALPHA DEV", "GAMMA LOG")
    }

    @Test
    fun searchResumesFromTheSavedPageAfterAnOutage() = runTest {
        val (engine, id) = engineWithReadyCampaign()
        failPage2 = true
        engine.prepare(id)
        assertThrows(RetryableSearchException::class.java) { kotlinx.coroutines.runBlocking { engine.run(id) {} } }
        assertThat(db.companyDao().countCandidates(id)).isEqualTo(2)

        failPage2 = false
        searchPages.clear()
        engine.run(id) {}

        // The interrupted query resumes at page 2: its page 1 is not fetched again. The following
        // queries (one per size band) start normally.
        assertThat(searchPages.first()).isEqualTo("2")
        assertThat(db.companyDao().getRun(id)!!.state).isEqualTo(RunState.DONE.name)
        assertThat(db.companyDao().countByStatus(id, CandidateStatus.KEPT)).isEqualTo(2)
    }
}
