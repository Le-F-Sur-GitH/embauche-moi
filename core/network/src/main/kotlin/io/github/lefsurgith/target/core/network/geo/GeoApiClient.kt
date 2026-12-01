package io.github.lefsurgith.target.core.network.geo

import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** A French municipality with its centre, from geo.api.gouv.fr. */
data class Commune(
    val name: String,
    val inseeCode: String,
    val postalCodes: List<String>,
    val departmentCode: String,
    val latitude: Double,
    val longitude: Double,
)

/** Client of the official `geo.api.gouv.fr` API (communes, centre coordinates). */
@Singleton
class GeoApiClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    /** Search by name ("aix en prov") or postal code ("13100"). Most populated first. */
    suspend fun searchCommunes(query: String, limit: Int = 10): List<Commune> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val url: HttpUrl = "$baseUrl/communes".toHttpUrl().newBuilder()
            .addQueryParameter(if (q.matches(POSTAL_CODE)) "codePostal" else "nom", q)
            .addQueryParameter("fields", "nom,code,codesPostaux,centre,codeDepartement")
            .addQueryParameter("boost", "population")
            .addQueryParameter("limit", limit.toString())
            .build()
        val body = http.get(url)
        return json.decodeFromString(ListSerializer(CommuneDto.serializer()), body).mapNotNull { it.toCommune() }
    }

    @Serializable
    private data class CommuneDto(
        val nom: String,
        val code: String,
        val codesPostaux: List<String> = emptyList(),
        val codeDepartement: String = "",
        val centre: Point? = null,
    ) {
        fun toCommune(): Commune? {
            val coords = centre?.coordinates ?: return null
            if (coords.size != 2) return null
            return Commune(nom, code, codesPostaux, codeDepartement, latitude = coords[1], longitude = coords[0])
        }
    }

    @Serializable
    private data class Point(val coordinates: List<Double>)

    companion object {
        const val BASE_URL_NAME = "geoApiBaseUrl"
        const val DEFAULT_BASE_URL = "https://geo.api.gouv.fr"
        private val POSTAL_CODE = Regex("^\\d{5}$")
    }
}

/** Thrown for non-2xx answers of public APIs. */
class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * GET with a few quick retries for passing failures (too many requests, busy server, slow network):
 * a public API that hiccups once must not stop a whole search for minutes.
 */
internal suspend fun OkHttpClient.get(url: HttpUrl): String {
    var attempt = 0
    while (true) {
        try {
            return getOnce(url)
        } catch (e: IOException) {
            val passing = e !is HttpStatusException || e.code == 429 || e.code == 408 || e.code >= 500
            if (!passing || attempt >= RETRY_DELAYS_MS.size) throw e
            kotlinx.coroutines.delay(RETRY_DELAYS_MS[attempt++])
        }
    }
}

private val RETRY_DELAYS_MS = longArrayOf(1_000, 3_000, 8_000, 15_000)

private suspend fun OkHttpClient.getOnce(url: HttpUrl): String = suspendCancellableCoroutine { cont ->
    val call = newCall(Request.Builder().url(url).get().build())
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (it.isSuccessful) {
                        cont.resume(
                            it.body.string(),
                        )
                    } else {
                        cont.resumeWithException(HttpStatusException(it.code))
                    }
                }
            }
        },
    )
}
