package io.github.lefsurgith.target.core.network

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.network.geo.GeoApiClient
import io.github.lefsurgith.target.core.network.geo.HttpStatusException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class GeoApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: GeoApiClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        client =
            GeoApiClient(OkHttpClient(), Json { ignoreUnknownKeys = true }, server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun `searches by name and reads the centre as latitude and longitude`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                """[{"nom":"Aix-en-Provence","code":"13001","codesPostaux":["13080","13090","13100"],
                    "codeDepartement":"13","centre":{"type":"Point","coordinates":[5.4474,43.5283]},"_score":1}]""",
            ).build(),
        )

        val communes = client.searchCommunes("aix en prov")

        assertThat(communes.single().name).isEqualTo("Aix-en-Provence")
        assertThat(communes.single().latitude).isWithin(1e-6).of(43.5283)
        assertThat(communes.single().longitude).isWithin(1e-6).of(5.4474)
        val url = server.takeRequest().url
        assertThat(url.encodedPath).isEqualTo("/communes")
        assertThat(url.queryParameter("nom")).isEqualTo("aix en prov")
        assertThat(url.queryParameter("boost")).isEqualTo("population")
    }

    @Test
    fun `a five digit query searches by postal code`() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("[]").build())
        client.searchCommunes("13100")
        assertThat(server.takeRequest().url.queryParameter("codePostal")).isEqualTo("13100")
    }

    @Test
    fun `skips communes without centre and ignores too short queries`() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""[{"nom":"X","code":"1"}]""").build())
        assertThat(client.searchCommunes("xx")).isEmpty()
        assertThat(client.searchCommunes("a")).isEmpty()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `server errors are reported`() = runTest {
        server.enqueue(MockResponse.Builder().code(503).build())
        assertThrows(HttpStatusException::class.java) {
            kotlinx.coroutines.runBlocking { client.searchCommunes("Paris") }
        }
    }
}
