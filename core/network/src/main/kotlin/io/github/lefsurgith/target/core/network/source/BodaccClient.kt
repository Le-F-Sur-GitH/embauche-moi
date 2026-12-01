package io.github.lefsurgith.target.core.network.source

import io.github.lefsurgith.target.core.network.geo.get
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * BODACC commercial notices (OpenDataSoft API of DILA, no key). Used for one thing only: finding
 * collective procedures (safeguard, receivership, liquidation) to exclude (spec 3.2).
 */
@Singleton
class BodaccClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    private val limiter = RateLimiter(minIntervalMs = 300)

    /**
     * @return for each SIREN with at least one collective-procedure notice published since
     *   [sinceDate] (yyyy-MM-dd), the date of the latest one.
     */
    suspend fun collectiveProcedures(sirens: Collection<String>, sinceDate: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        sirens.distinct().chunked(BATCH).forEach { batch ->
            var offset = 0
            while (true) {
                val where = "familleavis=\"collective\" and dateparution>=date'$sinceDate' and registre in (" +
                    batch.joinToString(",") { "\"$it\"" } + ")"
                val url = "$baseUrl/api/explore/v2.1/catalog/datasets/annonces-commerciales/records".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("where", where)
                    .addQueryParameter("select", "registre,dateparution")
                    .addQueryParameter("limit", PAGE.toString())
                    .addQueryParameter("offset", offset.toString())
                    .build()
                val dto = json.decodeFromString(RecordsDto.serializer(), limiter.run { http.get(url) })
                dto.results.forEach { record ->
                    val siren =
                        record.registre.map { it.filter(Char::isDigit) }.firstOrNull { it in batch } ?: return@forEach
                    val previous = result[siren]
                    if (previous == null || record.dateparution > previous) result[siren] = record.dateparution
                }
                offset += dto.results.size
                if (dto.results.size < PAGE || offset >= dto.total_count) break
            }
        }
        return result
    }

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class RecordsDto(val total_count: Int = 0, val results: List<RecordDto> = emptyList())

    @Serializable
    private data class RecordDto(val registre: List<String> = emptyList(), val dateparution: String = "")

    companion object {
        const val BASE_URL_NAME = "bodaccBaseUrl"
        const val DEFAULT_BASE_URL = "https://bodacc-datadila.opendatasoft.com"
        const val BATCH = 50
        const val PAGE = 100
    }
}
