package io.github.lefsurgith.target.core.network.signal

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class SignalClientsTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }
    private val creds = FranceTravailCredentials("id", "secret")

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() = server.close()

    private fun client() = FranceTravailClient(
        OkHttpClient(),
        json,
        server.url("/token").toString(),
        server.url("/").toString().trimEnd('/'),
    )

    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    @Test
    fun offersAreMatchedBySiretWithTheirLinkAndPublishedEmail() = runTest {
        server.enqueue(ok("""{"access_token":"t1","expires_in":1499}"""))
        server.enqueue(
            ok(
                """{"resultats":[
                  {"id":"201ABCD","intitule":"Développeur Android (H/F)","entreprise":{"nom":"EXEMPLE","siret":"55210055400013"},
                   "contact":{"courriel":"recrutement@exemple-logiciel.fr"}},
                  {"id":"201EFGH","intitule":"Comptable","entreprise":{"nom":"EXEMPLE LOGICIEL"}}
                ]}""",
            ),
        )
        val hits = client().offers(creds, "M1805", "13")
        assertThat(hits).containsExactly(
            SignalHit(
                "55210055400013",
                "Développeur Android (H/F)",
                "https://candidat.francetravail.fr/offres/recherche/detail/201ABCD",
                "recrutement@exemple-logiciel.fr",
            ),
        )
        val token = server.takeRequest()
        assertThat(token.body?.utf8()).contains("grant_type=client_credentials")
        val search = server.takeRequest()
        assertThat(search.headers["Authorization"]).isEqualTo("Bearer t1")
        assertThat(search.url.queryParameter("codeROME")).isEqualTo("M1805")
    }

    @Test
    fun tokenIsReusedAndEmptyAnswersGiveNoSignal() = runTest {
        server.enqueue(ok("""{"access_token":"t1","expires_in":1499}"""))
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(ok("""{"access_token":"t2","expires_in":1499}"""))
        server.enqueue(ok("""{"companies":[{"name":"SANS SIRET"}]}"""))
        val c = client()
        assertThat(c.offers(creds, "M1805", "13")).isEmpty()
        assertThat(c.offers(creds, "M1805", "84")).isEmpty()
        assertThat(c.laBonneBoite(creds, "M1805", "13")).isEmpty()
        // Offers token once, La Bonne Boîte token once (different scope).
        assertThat(server.requestCount).isEqualTo(5)
    }

    @Test
    fun badCredentialsFailTheTest() = runTest {
        server.enqueue(MockResponse.Builder().code(401).build())
        assertThat(client().test(creds)).isFalse()
    }
}
