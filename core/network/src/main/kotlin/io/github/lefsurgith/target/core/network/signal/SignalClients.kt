package io.github.lefsurgith.target.core.network.signal

import io.github.lefsurgith.target.core.network.geo.HttpStatusException
import io.github.lefsurgith.target.core.network.source.RateLimiter
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** One company seen by a hiring source, identified only by its SIRET (spec 3.1, D-068). */
data class SignalHit(val siret: String, val title: String?, val url: String?, val email: String?)

/** Credentials of francetravail.io (one application, both APIs). */
data class FranceTravailCredentials(val clientId: String, val clientSecret: String)

/**
 * Finds every object holding a 14-digit `siret`, wherever it sits in the answer. Matching is by SIRET
 * only: an answer without SIRET gives no signal, never a guess on the company name.
 */
object SiretHits {
    fun collect(
        root: JsonElement,
        title: (JsonObject) -> String? = { null },
        url: (JsonObject) -> String? = { null },
    ): List<SignalHit> {
        val out = mutableListOf<SignalHit>()
        fun walk(e: JsonElement, owner: JsonObject?) {
            when (e) {
                is JsonObject -> {
                    // An offer keeps its own title and link even when the SIRET is nested in "entreprise".
                    val context = if (e.containsKey("intitule") || e.containsKey("title") || owner == null) e else owner
                    val siret = (e["siret"] as? JsonPrimitive)?.contentOrNull?.filter(Char::isDigit)
                    if (siret != null && siret.length == 14) {
                        out += SignalHit(siret, title(context), url(context), findEmail(context))
                    }
                    e.values.forEach { walk(it, context) }
                }

                is JsonArray -> e.forEach { walk(it, owner) }

                else -> Unit
            }
        }
        walk(root, null)
        return out.distinctBy { it.siret to it.url }
    }

    private fun findEmail(o: JsonObject): String? {
        (o["courriel"] as? JsonPrimitive)?.contentOrNull?.let { if ('@' in it) return it.trim() }
        o.values.filterIsInstance<JsonObject>().forEach { child -> findEmail(child)?.let { return it } }
        return null
    }
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

/** France Travail APIs: job offers v2 and La Bonne Boîte (francetravail.io, free key). */
@Singleton
class FranceTravailClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(TOKEN_URL_NAME) private val tokenUrl: String,
    @Named(API_URL_NAME) private val apiUrl: String,
) {
    private val limiter = RateLimiter(minIntervalMs = 250)
    private val lock = Mutex()
    private val tokens = mutableMapOf<String, Pair<String, Long>>()
    var clock: () -> Long = System::currentTimeMillis

    /** Job offers for a ROME code in a department ("Offres actives dans le domaine"). */
    suspend fun offers(credentials: FranceTravailCredentials, rome: String, department: String): List<SignalHit> {
        val url = "$apiUrl/partenaire/offresdemploi/v2/offres/search".toHttpUrl().newBuilder()
            .addQueryParameter("codeROME", rome)
            .addQueryParameter("departement", department)
            .addQueryParameter("range", "0-149")
            .build()
        val body = authorizedGet(credentials, OFFERS_SCOPE, url.toString()) ?: return emptyList()
        return SiretHits.collect(
            json.parseToJsonElement(body),
            title = { it.string("intitule") },
            url = { o -> o.string("id")?.let { "https://candidat.francetravail.fr/offres/recherche/detail/$it" } },
        )
    }

    /** Companies with a high hiring potential for a ROME code (La Bonne Boîte). */
    suspend fun laBonneBoite(credentials: FranceTravailCredentials, rome: String, department: String): List<SignalHit> {
        val url = "$apiUrl/partenaire/labonneboite/v2/recherche".toHttpUrl().newBuilder()
            .addQueryParameter("rome", rome)
            .addQueryParameter("departement", department)
            .build()
        val body = authorizedGet(credentials, LBB_SCOPE, url.toString()) ?: return emptyList()
        return SiretHits.collect(json.parseToJsonElement(body))
    }

    /** True when francetravail.io issues a token for these credentials. */
    suspend fun test(credentials: FranceTravailCredentials): Boolean =
        runCatching { token(credentials, OFFERS_SCOPE) }.isSuccess

    private suspend fun authorizedGet(credentials: FranceTravailCredentials, scope: String, url: String): String? {
        val token = token(credentials, scope)
        val request = Request.Builder().url(
            url,
        ).header("Authorization", "Bearer $token").header("Accept", "application/json").get().build()
        val (code, body) = limiter.run { http.call(request) }
        return when (code) {
            200, 206 -> body
            204, 404 -> null
            else -> throw HttpStatusException(code)
        }
    }

    private suspend fun token(credentials: FranceTravailCredentials, scope: String): String = lock.withLock {
        tokens[scope]?.takeIf { it.second > clock() }?.let { return it.first }
        val form = FormBody.Builder()
            .add("grant_type", "client_credentials")
            .add("client_id", credentials.clientId)
            .add("client_secret", credentials.clientSecret)
            .add("scope", scope)
            .build()
        val (code, body) = http.call(Request.Builder().url(tokenUrl).post(form).build())
        if (code != 200) throw HttpStatusException(code)
        val o = json.parseToJsonElement(body).jsonObject
        val token = requireNotNull(o["access_token"]?.jsonPrimitive?.contentOrNull) { "no access_token" }
        val ttl = o["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 600
        tokens[scope] = token to clock() + (ttl - 30) * 1000
        token
    }

    fun forgetTokens() {
        tokens.clear()
    }

    companion object {
        const val TOKEN_URL_NAME = "franceTravailTokenUrl"
        const val API_URL_NAME = "franceTravailApiUrl"
        const val DEFAULT_TOKEN_URL =
            "https://entreprise.francetravail.fr/connexion/oauth2/access_token?realm=%2Fpartenaire"
        const val DEFAULT_API_URL = "https://api.francetravail.io"
        const val OFFERS_SCOPE = "api_offresdemploiv2 o2dsoffre"
        const val LBB_SCOPE = "api_labonneboitev2"
    }
}

/** La bonne alternance (api.apprentissage.beta.gouv.fr): disabled without a token (spec 3.1). */
@Singleton
class LaBonneAlternanceClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    private val limiter = RateLimiter(minIntervalMs = 500)

    suspend fun search(
        token: String,
        rome: String,
        latitude: Double,
        longitude: Double,
        radiusKm: Int,
    ): List<SignalHit> {
        val url = "$baseUrl/api/job/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("romes", rome)
            .addQueryParameter("latitude", latitude.toString())
            .addQueryParameter("longitude", longitude.toString())
            .addQueryParameter("radius", radiusKm.coerceIn(1, 200).toString())
            .build()
        val request = Request.Builder().url(
            url,
        ).header("Authorization", "Bearer $token").header("Accept", "application/json").get().build()
        val (code, body) = limiter.run { http.call(request) }
        return when (code) {
            200 -> SiretHits.collect(json.parseToJsonElement(body), title = {
                it.string("title")
                    ?: it.string("intitule")
            })

            204, 404 -> emptyList()

            else -> throw HttpStatusException(code)
        }
    }

    companion object {
        const val BASE_URL_NAME = "lbaBaseUrl"
        const val DEFAULT_BASE_URL = "https://api.apprentissage.beta.gouv.fr"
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
