package io.github.lefsurgith.target.core.network.source

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.IOException

/** What Wikidata knows about a company found by its SIREN. */
data class WikidataCompany(val siren: String, val logoUrl: HttpUrl?, val website: HttpUrl?)

/**
 * Logos of known companies from Wikidata, matched by SIREN (property P1616), never by name: no
 * risk of showing another company's logo. Logo files come from Wikimedia Commons, resized there.
 */
@Singleton
class WikidataLogoClient @Inject constructor(private val http: OkHttpClient, private val json: Json) {
    private val limiter = RateLimiter(minIntervalMs = 1_000)

    /** Companies of [sirens] that Wikidata knows, with their logo and official website when listed. */
    suspend fun lookup(sirens: List<String>): Map<String, WikidataCompany> {
        val valid = sirens.filter { it.length == 9 && it.all(Char::isDigit) }.distinct()
        if (valid.isEmpty()) return emptyMap()
        val query = """
            SELECT ?siren (SAMPLE(?logo) AS ?logo) (SAMPLE(?site) AS ?site) WHERE {
              VALUES ?siren { ${valid.joinToString(" ") { "\"$it\"" }} }
              ?item wdt:P1616 ?siren .
              OPTIONAL { ?item wdt:P154 ?logo }
              OPTIONAL { ?item wdt:P856 ?site }
            } GROUP BY ?siren
        """.trimIndent()
        val url = SPARQL.toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("format", "json")
            .build()
        val body =
            limiter.run {
                fetch(Request.Builder().url(url).header("Accept", "application/sparql-results+json").build())
            }
                ?: return emptyMap()
        val result = json.decodeFromString(SparqlResult.serializer(), body.decodeToString())
        return result.results.bindings.associate { b ->
            val siren = b.siren.value
            siren to WikidataCompany(
                siren = siren,
                logoUrl = b.logo?.value?.let { commonsThumbnail(it) },
                website = b.site?.value?.let { runCatching { it.toHttpUrl() }.getOrNull() },
            )
        }
    }

    /** Image bytes, or null when the server answers with an error. */
    suspend fun download(url: HttpUrl): ByteArray? = limiter.run { fetch(Request.Builder().url(url).build()) }

    private suspend fun fetch(request: Request): ByteArray? = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val bytes = if (it.isSuccessful) it.body.bytes() else null
                        cont.resume(bytes?.takeIf { b -> b.size <= MAX_BYTES })
                    }
                }
            },
        )
    }

    /** Commons renders any logo (SVG included) as a PNG of the asked width. */
    private fun commonsThumbnail(fileUrl: String): HttpUrl? = runCatching {
        fileUrl.toHttpUrl().newBuilder().addQueryParameter("width", "256").build()
    }.getOrNull()

    @Serializable
    private data class SparqlResult(val results: Results = Results())

    @Serializable
    private data class Results(val bindings: List<Binding> = emptyList())

    @Serializable
    private data class Binding(val siren: Value, val logo: Value? = null, val site: Value? = null)

    @Serializable
    private data class Value(val value: String)

    companion object {
        private const val SPARQL = "https://query.wikidata.org/sparql"

        /** Same cap as logos read on official sites. */
        private const val MAX_BYTES = 300 * 1024

        /** Google's public icon service, for companies whose website is known. Small answers are rejected. */
        fun iconService(site: HttpUrl): HttpUrl = "https://www.google.com/s2/favicons".toHttpUrl().newBuilder()
            .addQueryParameter("domain", site.host)
            .addQueryParameter("sz", "256")
            .build()
    }
}
