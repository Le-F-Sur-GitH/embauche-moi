package io.github.lefsurgith.target.core.network.source

import io.github.lefsurgith.target.core.network.geo.get
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * MX lookup over DNS-over-HTTPS (spec 6.1 step 4): port 25 is blocked on mobile networks, so no
 * SMTP probing; a domain with no MX record cannot receive mail.
 */
@Singleton
class DnsClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    suspend fun hasMx(domain: String): Boolean {
        val url = "$baseUrl/resolve".toHttpUrl().newBuilder()
            .addQueryParameter("name", domain)
            .addQueryParameter("type", "MX")
            .build()
        val dto = json.decodeFromString(Answer.serializer(), http.get(url))
        return dto.status == 0 &&
            dto.answer.any { it.type == MX_TYPE && it.data.isNotBlank() && it.data.trim() != "0 ." }
    }

    @Serializable
    private data class Answer(
        @SerialName("Status") val status: Int = -1,
        @SerialName("Answer") val answer: List<Record> = emptyList(),
    )

    @Serializable
    private data class Record(val type: Int = 0, val data: String = "")

    companion object {
        const val BASE_URL_NAME = "dohBaseUrl"
        const val DEFAULT_BASE_URL = "https://dns.google"
        private const val MX_TYPE = 15
    }
}
