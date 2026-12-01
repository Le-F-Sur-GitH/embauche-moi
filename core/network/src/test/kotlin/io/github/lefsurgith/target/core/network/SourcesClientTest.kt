package io.github.lefsurgith.target.core.network

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.network.source.BodaccClient
import io.github.lefsurgith.target.core.network.source.CompanyQuery
import io.github.lefsurgith.target.core.network.source.GeocodingClient
import io.github.lefsurgith.target.core.network.source.RechercheEntreprisesClient
import io.github.lefsurgith.target.core.network.source.SireneClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Synthetic payloads shaped like the real APIs (no real company or person data in the repository). */
class SourcesClientTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }
    private val base get() = server.url("/").toString().trimEnd('/')

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() = server.close()

    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    private val searchPayload = """
        {"results":[
          {"siren":"111111118","nom_complet":"EXEMPLE LOGICIEL (EXLOG)","nom_raison_sociale":"EXEMPLE LOGICIEL",
           "activite_principale":"62.01Z","tranche_effectif_salarie":"12","nature_juridique":"5710",
           "etat_administratif":"A","date_creation":"2010-01-01","opposition_diffusion_commerciale":false,
           "siege":{"siret":"11111111800010","adresse":"1 RUE A 75009 PARIS","code_postal":"75009",
                    "libelle_commune":"PARIS","departement":"75","latitude":"48.87","longitude":"2.33",
                    "est_siege":true,"etat_administratif":"A"},
           "matching_etablissements":[{"siret":"11111111800028","adresse":"2 AV B 13290 AIX-EN-PROVENCE",
                    "code_postal":"13290","libelle_commune":"AIX-EN-PROVENCE","latitude":"43.48","longitude":"5.37",
                    "est_siege":false,"etat_administratif":"A"}],
           "complements":{"est_association":false,"est_service_public":null}},
          {"siren":"222222226","nom_complet":"MAIRIE EXEMPLE","nom_raison_sociale":"COMMUNE D EXEMPLE",
           "activite_principale":"84.11Z","nature_juridique":"7210","etat_administratif":"A",
           "matching_etablissements":[]}
        ],"page":1,"total_pages":3,"total_results":51}
    """.trimIndent()

    @Test
    fun `search builds the official parameters and keeps the matching establishment`() = runTest {
        server.enqueue(ok(searchPayload))
        val client = RechercheEntreprisesClient(OkHttpClient(), json, base)

        val page = client.search(
            CompanyQuery(nafCodes = listOf("62.01Z", "62.02A"), department = "13", sizeBands = listOf("11", "12")),
            page = 1,
        )

        val url = server.takeRequest().url
        assertThat(url.encodedPath).isEqualTo("/search")
        assertThat(url.queryParameter("activite_principale")).isEqualTo("62.01Z,62.02A")
        assertThat(url.queryParameter("departement")).isEqualTo("13")
        assertThat(url.queryParameter("tranche_effectif_salarie")).isEqualTo("11,12")
        assertThat(url.queryParameter("etat_administratif")).isEqualTo("A")
        assertThat(url.queryParameter("per_page")).isEqualTo("25")
        assertThat(page.totalPages).isEqualTo(3)
        // The second result has no establishment in the zone: dropped, never replaced by its head office.
        val hit = page.hits.single()
        assertThat(hit.company.legalName).isEqualTo("EXEMPLE LOGICIEL")
        assertThat(hit.establishment.city).isEqualTo("AIX-EN-PROVENCE")
        assertThat(hit.establishment.latitude).isWithin(1e-9).of(43.48)
        assertThat(hit.establishment.isHeadOffice).isFalse()
    }

    @Test
    fun `radius search uses near_point and caps the radius at 50 km`() = runTest {
        server.enqueue(ok("""{"results":[],"page":1,"total_pages":0,"total_results":0}"""))
        RechercheEntreprisesClient(OkHttpClient(), json, base)
            .search(CompanyQuery(nafSection = "J", near = CompanyQuery.Near(43.53, 5.45, 80.0)), page = 2)
        val url = server.takeRequest().url
        assertThat(url.encodedPath).isEqualTo("/near_point")
        assertThat(url.queryParameter("radius")).isEqualTo("50.0")
        assertThat(url.queryParameter("section_activite_principale")).isEqualTo("J")
        assertThat(url.queryParameter("page")).isEqualTo("2")
    }

    @Test
    fun `public bodies are flagged from their legal form`() = runTest {
        server.enqueue(
            ok(
                searchPayload.replace(
                    "\"matching_etablissements\":[]",
                    "\"matching_etablissements\":[{\"code_postal\":\"13100\"}]",
                ),
            ),
        )
        val hits = RechercheEntreprisesClient(
            OkHttpClient(),
            json,
            base,
        ).search(CompanyQuery(department = "13"), 1).hits
        assertThat(hits.first { it.company.siren == "222222226" }.company.isPublic).isTrue()
    }

    @Test
    fun `BODACC returns the latest collective procedure per SIREN, batched`() = runTest {
        server.enqueue(
            ok(
                """{"total_count":3,"results":[
                    {"registre":["111111118","111 111 118"],"dateparution":"2025-02-06"},
                    {"registre":["111 111 118","111111118"],"dateparution":"2026-03-24"},
                    {"registre":["999999999"],"dateparution":"2026-01-01"}]}""",
            ),
        )
        val found = BodaccClient(
            OkHttpClient(),
            json,
            base,
        ).collectiveProcedures(listOf("111111118", "333333335"), "2023-12-01")

        assertThat(found).containsExactly("111111118", "2026-03-24")
        val url = server.takeRequest().url
        assertThat(url.queryParameter("where")).isEqualTo(
            "familleavis=\"collective\" and dateparution>=date'2023-12-01' and registre in (\"111111118\",\"333333335\")",
        )
    }

    @Test
    fun `geocoding refuses weak matches`() = runTest {
        server.enqueue(
            ok(
                """{"features":[{"geometry":{"coordinates":[5.37,43.48]},"properties":{"score":0.97,"label":"2 Av B 13290 Aix"}}]}""",
            ),
        )
        server.enqueue(
            ok("""{"features":[{"geometry":{"coordinates":[1.0,2.0]},"properties":{"score":0.31,"label":"?"}}]}"""),
        )
        val client = GeocodingClient(OkHttpClient(), json, base)

        val good = client.geocode("2 av B 13290 Aix-en-Provence")
        assertThat(good!!.latitude).isWithin(1e-9).of(43.48)
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/geocodage/search")
        assertThat(client.geocode("nulle part")).isNull()
    }

    @Test
    fun `Sirene sends the key header and reads the administrative state`() = runTest {
        server.enqueue(ok("""{"uniteLegale":{"periodesUniteLegale":[{"etatAdministratifUniteLegale":"C"}]}}"""))
        server.enqueue(MockResponse.Builder().code(404).body("{}").build())
        val client = SireneClient(OkHttpClient(), json, base)

        assertThat(client.isActive("111111118", "key-123")).isFalse()
        assertThat(server.takeRequest().headers[SireneClient.KEY_HEADER]).isEqualTo("key-123")
        assertThat(client.isActive("333333335", "key-123")).isNull()
    }
}
