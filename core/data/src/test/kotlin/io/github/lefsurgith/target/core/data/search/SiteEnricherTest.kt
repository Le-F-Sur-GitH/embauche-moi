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
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyEntity
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.model.company.SiteStatus
import io.github.lefsurgith.target.core.network.crawl.PoliteFetcher
import io.github.lefsurgith.target.core.network.crawl.SiteCrawler
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SiteEnricherTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: TargetDatabase
    private lateinit var server: MockWebServer

    /** What the fake site's legal notice says. */
    @Volatile private var legalText = ""

    private fun html(body: String) = MockResponse.Builder().code(200)
        .addHeader(
            "Content-Type",
            "text/html",
        ).body("<html><head><title>Site</title></head><body>$body</body></html>").build()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TargetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/robots.txt" -> MockResponse.Builder().code(404).build()

                    "/" -> html(
                        "<main>Solutions de planification.</main><a href='/mentions-legales'>Mentions légales</a><a href='/carrieres'>Carrières</a>",
                    )

                    "/mentions-legales" -> html("<p>$legalText</p>")

                    "/carrieres" -> html("<main>Nous accueillons des alternants chaque année.</main>")

                    else -> MockResponse.Builder().code(404).build()
                }
            }
            start()
        }
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private val company = CompanyEntity(
        siren = "552100554",
        legalName = "EXEMPLE LOGICIEL",
        displayName = "EXEMPLE LOGICIEL",
        naf = "62.01Z",
        sizeBand = "12",
        legalForm = "5710",
        isAssociation = false,
        isPublic = false,
        active = true,
        creationDate = null,
        headOfficeAddress = null,
        commercialOptOut = false,
        collectiveProcedureDate = null,
        bodaccCheckedAt = 1,
        updatedAt = 1,
    )

    private val candidate = CampaignCompanyEntity(
        campaignId = 1,
        siren = "552100554",
        siret = null,
        address = "2 AV B 13290 AIX-EN-PROVENCE",
        postalCode = "13290",
        city = "AIX-EN-PROVENCE",
        departmentCode = "13",
        latitude = 43.48,
        longitude = 5.37,
        isHeadOffice = true,
        establishmentActive = true,
        distanceKm = 9.0,
        status = CandidateStatus.KEPT,
        rejectionReasons = "",
        foundAt = 1,
    )

    private suspend fun enricher(): SiteEnricher {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO company (siren, legal_name, display_name, naf, size_band, legal_form, " +
                "is_association, is_public, active, creation_date, head_office_address, commercial_opt_out, " +
                "collective_procedure_date, bodacc_checked_at, validated_site, updated_at) VALUES " +
                "('552100554','EXEMPLE LOGICIEL','EXEMPLE LOGICIEL','62.01Z','12','5710',0,0,1," +
                "NULL,NULL,0,NULL,1,NULL,1)",
        )
        val settings =
            AiSettingsRepository(PreferenceDataStoreFactory.create { File(tmp.newFolder(), "ai.preferences_pb") })
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = error("no AI")
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val proposals =
            SiteProposalService(
                AiTaskRunner(settings, factory) {
                },
                PromptRepository({ File("../ai/src/main/assets/$it").takeIf(File::exists)?.readText() }),
            )
        val fetcher = PoliteFetcher(OkHttpClient()).also { it.minIntervalMs = 0 }
        return SiteEnricher(
            db.companyDao(),
            SiteCrawler(fetcher),
            proposals,
            LogoStore(ApplicationProvider.getApplicationContext()),
        ).also {
            it.nameCandidates = { listOf(server.url("/").toString()) }
        }
    }

    @Test
    fun validatesBySirenAndStoresSourcedExcerpts() = runTest {
        legalText = "Éditeur : EXEMPLE LOGICIEL SAS, RCS Aix-en-Provence 552 100 554"

        val status = enricher().enrich(company, candidate, 1)

        assertThat(status).isEqualTo(SiteStatus.VALIDATED_SIREN)
        val stored = db.companyDao().get("552100554")!!
        assertThat(stored.validatedSite).isEqualTo(server.url("/").toString())
        assertThat(stored.siteEvidenceUrl).endsWith("/mentions-legales")
        val excerpts = db.companyDao().observeExcerpts("552100554").first()
        assertThat(
            excerpts.map {
                it.category
            },
        ).containsAtLeast(ExcerptCategory.HOME.name, ExcerptCategory.CAREERS.name)
        assertThat(excerpts.first { it.category == ExcerptCategory.CAREERS.name }.url).endsWith("/carrieres")
    }

    @Test
    fun siteOfAnotherCompanyIsNeverUsed() = runTest {
        legalText = "Ce site est édité par AUTRE SOCIETE, SIREN 542 051 180"

        assertThat(enricher().enrich(company, candidate, 1)).isEqualTo(SiteStatus.OTHER_COMPANY)
        assertThat(db.companyDao().get("552100554")!!.validatedSite).isNull()
        assertThat(db.companyDao().observeExcerpts("552100554").first()).isEmpty()
    }

    @Test
    fun nameOnlyNeedsTheEstablishmentPlace() = runTest {
        legalText = "Ce site est édité par Exemple Logiciel."
        assertThat(enricher().enrich(company, candidate, 1)).isEqualTo(SiteStatus.NOT_FOUND)
    }

    @Test
    fun nameWithPostalCodeIsAcceptedAsWeakerEvidence() = runTest {
        legalText = "Ce site est édité par Exemple Logiciel, 2 avenue B, 13290 Aix-en-Provence."
        assertThat(enricher().enrich(company, candidate, 1)).isEqualTo(SiteStatus.VALIDATED_NAME)
    }
}
