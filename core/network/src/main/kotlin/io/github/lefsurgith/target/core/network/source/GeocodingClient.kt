package io.github.lefsurgith.target.core.network.source

import io.github.lefsurgith.target.core.network.geo.get
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

data class GeocodedAddress(val latitude: Double, val longitude: Double, val score: Double, val label: String)

/**
 * Address geocoding with the national address base (BAN), served by the IGN Géoplateforme
 * (data.geopf.fr, no key). Fallback when the registers give no coordinates (spec 3.2).
 */
@Singleton
class GeocodingClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    private val limiter = RateLimiter(minIntervalMs = 100)

    /** Best match, or null when nothing reaches [minScore] (a wrong position is worse than none). */
    suspend fun geocode(address: String, minScore: Double = 0.6): GeocodedAddress? {
        if (address.isBlank()) return null
        val url = "$baseUrl/geocodage/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", address.take(200))
            .addQueryParameter("limit", "1")
            .build()
        val dto = json.decodeFromString(FeatureCollection.serializer(), limiter.run { http.get(url) })
        val feature = dto.features.firstOrNull() ?: return null
        if (feature.properties.score < minScore || feature.geometry.coordinates.size != 2) return null
        return GeocodedAddress(
            latitude = feature.geometry.coordinates[1],
            longitude = feature.geometry.coordinates[0],
            score = feature.properties.score,
            label = feature.properties.label,
        )
    }

    @Serializable
    private data class FeatureCollection(val features: List<Feature> = emptyList())

    @Serializable
    private data class Feature(val geometry: Geometry, val properties: Properties)

    @Serializable
    private data class Geometry(val coordinates: List<Double> = emptyList())

    @Serializable
    private data class Properties(val score: Double = 0.0, val label: String = "")

    companion object {
        const val BASE_URL_NAME = "geocodingBaseUrl"
        const val DEFAULT_BASE_URL = "https://data.geopf.fr"
    }
}
