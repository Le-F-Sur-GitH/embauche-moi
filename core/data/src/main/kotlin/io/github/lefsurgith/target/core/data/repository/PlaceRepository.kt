package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.network.geo.Commune
import io.github.lefsurgith.target.core.network.geo.GeoApiClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** City search for "ville + rayon" zones (spec 2.3). Needs the network. */
@Singleton
class PlaceRepository @Inject constructor(private val geoApi: GeoApiClient) {
    suspend fun searchCities(query: String): Result<List<Commune>> = try {
        Result.success(geoApi.searchCommunes(query))
    } catch (e: IOException) {
        Result.failure(e)
    } catch (e: kotlinx.serialization.SerializationException) {
        Result.failure(e)
    }
}
