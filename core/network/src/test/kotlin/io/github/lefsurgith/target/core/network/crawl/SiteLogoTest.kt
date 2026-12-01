package io.github.lefsurgith.target.core.network.crawl

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test

class SiteLogoTest {

    private lateinit var server: MockWebServer
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3)
    private var robots = "User-agent: *\nAllow: /"

    @Before
    fun setUp() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/robots.txt" -> MockResponse.Builder().code(200).body(robots).build()

                    "/" -> MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body(
                        """<html><head>
                           <link rel="icon" type="image/svg+xml" href="/logo.svg">
                           <link rel="icon" sizes="16x16" href="/favicon-16.png">
                           <link rel="apple-touch-icon" sizes="180x180" href="/apple-touch-icon.png">
                           </head><body><header><img src="/img/logo-header.png" alt="EXEMPLE"></header></body></html>""",
                    ).build()

                    "/apple-touch-icon.png" -> MockResponse.Builder().code(200).addHeader("Content-Type", "image/png")
                        .body(Buffer().write(png)).build()

                    "/logo.svg" -> MockResponse.Builder().code(
                        200,
                    ).addHeader("Content-Type", "image/svg+xml").body("<svg/>").build()

                    else -> MockResponse.Builder().code(404).build()
                }
            }
            start()
        }
    }

    @After
    fun tearDown() = server.close()

    private fun crawler() = SiteCrawler(PoliteFetcher(OkHttpClient()).also { it.minIntervalMs = 0 })

    @Test
    fun picksTheTouchIconFirstThenOtherSources() = runTest {
        val c = crawler()
        val home = c.home(server.url("/").toString())!!
        val candidates = c.logoCandidates(home.doc, home.finalUrl).map { it.encodedPath }
        assertThat(candidates.first()).isEqualTo("/apple-touch-icon.png")
        // SVG logos are fetched too (the app draws them); the favicon comes last.
        assertThat(
            candidates,
        ).containsAtLeast("/img/logo-header.png", "/logo.svg", "/favicon-16.png", "/favicon.ico").inOrder()
        assertThat(c.logo(home)).isEqualTo(png)
    }

    @Test
    fun robotsTxtIsHonouredForImagesToo() = runTest {
        robots = "User-agent: *\nDisallow: /apple-touch-icon.png\nDisallow: /img/\nDisallow: /favicon\nDisallow: /logo"
        val c = crawler()
        val home = c.home(server.url("/").toString())!!
        assertThat(c.logo(home)).isNull()
    }
}
