package io.github.lefsurgith.target.core.network.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.network.geo.GeoApiClient
import io.github.lefsurgith.target.core.network.source.BodaccClient
import io.github.lefsurgith.target.core.network.source.DnsClient
import io.github.lefsurgith.target.core.network.source.GeocodingClient
import io.github.lefsurgith.target.core.network.source.RechercheEntreprisesClient
import io.github.lefsurgith.target.core.network.source.SireneClient
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /** Identifiable client (spec 10, crawling etiquette). No contact details: none are needed. */
    const val USER_AGENT = "TargetAndroid/0.1 (personal job application assistant)"

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /**
     * Base client. Bodies are never logged: requests carry personal data and API keys (spec 9.4).
     * AI calls can be slow, hence the generous read timeout.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    @Provides
    @Named(GeoApiClient.BASE_URL_NAME)
    fun provideGeoApiBaseUrl(): String = GeoApiClient.DEFAULT_BASE_URL

    @Provides
    @Named(RechercheEntreprisesClient.BASE_URL_NAME)
    fun provideRechercheEntreprisesBaseUrl(): String = RechercheEntreprisesClient.DEFAULT_BASE_URL

    @Provides
    @Named(BodaccClient.BASE_URL_NAME)
    fun provideBodaccBaseUrl(): String = BodaccClient.DEFAULT_BASE_URL

    @Provides
    @Named(GeocodingClient.BASE_URL_NAME)
    fun provideGeocodingBaseUrl(): String = GeocodingClient.DEFAULT_BASE_URL

    @Provides
    @Named(SireneClient.BASE_URL_NAME)
    fun provideSireneBaseUrl(): String = SireneClient.DEFAULT_BASE_URL

    @Provides
    @Named(DnsClient.BASE_URL_NAME)
    fun provideDohBaseUrl(): String = DnsClient.DEFAULT_BASE_URL

    @Provides
    @Named(io.github.lefsurgith.target.core.network.signal.FranceTravailClient.TOKEN_URL_NAME)
    fun provideFranceTravailTokenUrl(): String =
        io.github.lefsurgith.target.core.network.signal.FranceTravailClient.DEFAULT_TOKEN_URL

    @Provides
    @Named(io.github.lefsurgith.target.core.network.signal.FranceTravailClient.API_URL_NAME)
    fun provideFranceTravailApiUrl(): String =
        io.github.lefsurgith.target.core.network.signal.FranceTravailClient.DEFAULT_API_URL

    @Provides
    @Named(io.github.lefsurgith.target.core.network.signal.LaBonneAlternanceClient.BASE_URL_NAME)
    fun provideLbaBaseUrl(): String =
        io.github.lefsurgith.target.core.network.signal.LaBonneAlternanceClient.DEFAULT_BASE_URL
}
