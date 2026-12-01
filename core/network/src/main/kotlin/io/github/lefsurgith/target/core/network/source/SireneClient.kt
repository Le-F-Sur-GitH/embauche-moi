package io.github.lefsurgith.target.core.network.source

import io.github.lefsurgith.target.core.network.geo.HttpStatusException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * INSEE Sirene API (free key from portail-api.insee.fr). Optional second opinion on the
 * administrative state of a legal unit, the register of reference (spec 3.1).
 */
@Singleton
class SireneClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    /** The free plan allows 30 requests per minute. */
    private val limiter = RateLimiter(minIntervalMs = 2_100)

    /** @return true when INSEE reports the legal unit as active, null when unknown to INSEE. */
    suspend fun isActive(siren: String, apiKey: String): Boolean? {
        val request = Request.Builder()
            .url("$baseUrl/api-sirene/3.11/siren/$siren")
            .header(KEY_HEADER, apiKey)
            .header("Accept", "application/json")
            .get()
            .build()
        val (code, body) = limiter.run { http.call(request) }
        return when (code) {
            200 -> json.decodeFromString(UniteDto.serializer(), body).uniteLegale.periodesUniteLegale
                .firstOrNull()?.etatAdministratifUniteLegale == "A"

            404 -> null

            else -> throw HttpStatusException(code)
        }
    }

    /** Checks a key with the INSEE's own SIREN. */
    suspend fun testKey(apiKey: String): Boolean =
        runCatching { isActive(INSEE_SIREN, apiKey) == true }.getOrDefault(false)

    @Serializable
    private data class UniteDto(val uniteLegale: Unite)

    @Serializable
    private data class Unite(val periodesUniteLegale: List<Periode> = emptyList())

    @Serializable
    private data class Periode(val etatAdministratifUniteLegale: String? = null)

    companion object {
        const val BASE_URL_NAME = "sireneBaseUrl"
        const val DEFAULT_BASE_URL = "https://api.insee.fr"
        const val KEY_HEADER = "X-INSEE-Api-Key-Integration"
        const val INSEE_SIREN = "120027016"
    }
}

private suspend fun OkHttpClient.call(request: Request): Pair<Int, String> = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                response.use { cont.resume(it.code to it.body.string()) }
            }
        },
    )
}
