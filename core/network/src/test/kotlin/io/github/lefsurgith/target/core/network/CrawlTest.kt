package io.github.lefsurgith.target.core.network

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.network.crawl.PoliteFetcher
import io.github.lefsurgith.target.core.network.crawl.RobotsRules
import io.github.lefsurgith.target.core.network.crawl.SiteCrawler
import io.github.lefsurgith.target.core.network.di.NetworkModule
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class CrawlTest {

    private lateinit var server: MockWebServer
    private val requested = mutableListOf<String>()

    private fun html(body: String) = MockResponse.Builder().code(200)
        .addHeader(
            "Content-Type",
            "text/html; charset=utf-8",
        ).body("<html><head><title>T</title></head><body>$body</body></html>").build()

    private val site = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            requested += path
            return when (path) {
                "/robots.txt" -> MockResponse.Builder().code(200).body("User-agent: *\nDisallow: /prive\n").build()

                "/" -> html(
                    """<main><h1>Exemple Logiciel</h1><p>Éditeur de logiciels de planification.</p></main>
                    <a href="/qui-sommes-nous">Qui sommes-nous</a> <a href="/nos-solutions">Nos solutions</a>
                    <a href="/recrutement">Rejoignez-nous</a> <a href="/prive/secret">Privé</a>
                    <a href="https://ailleurs.example/blog">Blog externe</a>
                    <footer><a href="/mentions">Mentions légales</a></footer>""",
                )

                "/mentions" -> html("<p>Éditeur : EXEMPLE LOGICIEL SAS, RCS Aix 552 100 554</p>")

                "/qui-sommes-nous" -> html("<main>Fondée en 2010 à Aix.</main>")

                "/nos-solutions" -> html("<main>Planification des équipes de soins.</main>")

                "/recrutement" -> html("<main>Nous recrutons des alternants.</main>")

                "/doc.pdf" -> MockResponse.Builder().code(
                    200,
                ).addHeader("Content-Type", "application/pdf").body("%PDF").build()

                else -> MockResponse.Builder().code(404).build()
            }
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply {
            dispatcher = site
            start()
        }
    }

    @After
    fun tearDown() = server.close()

    private fun fetcher() = PoliteFetcher(OkHttpClient()).also { it.minIntervalMs = 0 }

    @Test
    fun `robots rules pick our group, longest match and wildcards`() {
        val rules = RobotsRules.parse(
            """
            User-agent: *
            Disallow: /
            User-agent: TargetAndroid
            Disallow: /admin
            Allow: /admin/public
            Disallow: /*.pdf$
            """.trimIndent(),
            NetworkModule.USER_AGENT,
        )
        assertThat(rules.isAllowed("/")).isTrue()
        assertThat(rules.isAllowed("/admin/x")).isFalse()
        assertThat(rules.isAllowed("/admin/public/y")).isTrue()
        assertThat(rules.isAllowed("/doc.pdf")).isFalse()
        assertThat(RobotsRules.parse("User-agent: *\nDisallow: /", "Other/1").isAllowed("/x")).isFalse()
    }

    @Test
    fun `fetcher honours robots and skips non HTML`() = runTest {
        val fetcher = fetcher()
        assertThat(fetcher.fetch(server.url("/prive/secret"))).isNull()
        assertThat(requested).doesNotContain("/prive/secret")
        assertThat(fetcher.fetch(server.url("/doc.pdf"))).isNull()
        assertThat(fetcher.fetch(server.url("/"))!!.html).contains("Exemple Logiciel")
        assertThat(requested.count { it == "/robots.txt" }).isEqualTo(1)
    }

    @Test
    fun `crawler finds the legal notice and the useful pages of the same site`() = runTest {
        val crawler = SiteCrawler(fetcher())
        val home = crawler.home(server.url("/").toString())!!

        val legal = crawler.legalPages(home)
        assertThat(legal.first().text).contains("552 100 554")

        val pages = crawler.crawl(home)
        val byCategory = pages.associate { it.category to it.text }
        assertThat(byCategory[ExcerptCategory.HOME]).contains("Éditeur de logiciels")
        assertThat(byCategory[ExcerptCategory.ABOUT]).contains("Fondée en 2010")
        assertThat(byCategory[ExcerptCategory.SERVICES]).contains("Planification")
        assertThat(byCategory[ExcerptCategory.CAREERS]).contains("alternants")
        assertThat(requested).doesNotContain("/prive/secret")
        assertThat(pages.none { it.url.contains("ailleurs.example") }).isTrue()
    }
}
