package io.github.lefsurgith.target.core.network.source

import io.github.lefsurgith.target.core.model.company.Company
import io.github.lefsurgith.target.core.model.company.Establishment
import io.github.lefsurgith.target.core.network.geo.get
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * One query to the "API Recherche d'entreprises" (recherche-entreprises.api.gouv.fr, no key).
 * Only active legal units are asked for; every other criterion is re-checked locally.
 */
data class CompanyQuery(
    /** NAF subclasses ("62.01Z"); empty when [nafSection] is used. */
    val nafCodes: List<String> = emptyList(),
    val nafSection: String? = null,
    val department: String? = null,
    val region: String? = null,
    /**
     * Radius search (`near_point`), at most [MAX_RADIUS_KM]. Last resort only: that endpoint ignores
     * the size filter, so a radius zone is asked as a list of [communes] instead.
     */
    val near: Near? = null,
    val sizeBands: List<String> = emptyList(),
    /** INSEE commune codes (`code_commune`); every other filter, size included, still applies. */
    val communes: List<String> = emptyList(),
    /** Centre of a radius zone: of a company's matching establishments, the closest one is kept. */
    val origin: Origin? = null,
) {
    data class Near(val latitude: Double, val longitude: Double, val radiusKm: Double)

    data class Origin(val latitude: Double, val longitude: Double)

    companion object {
        const val MAX_RADIUS_KM = 50.0
    }
}

data class CompanyHit(val company: Company, val establishment: Establishment)

data class CompanyPage(val hits: List<CompanyHit>, val page: Int, val totalPages: Int, val totalResults: Int)

@Singleton
class RechercheEntreprisesClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @Named(BASE_URL_NAME) private val baseUrl: String,
) {
    /** The API allows 7 requests per second; stay well below. */
    private val limiter = RateLimiter(minIntervalMs = 250)

    suspend fun search(query: CompanyQuery, page: Int): CompanyPage {
        val url = buildUrl(query, page)
        val body = limiter.run { http.get(url) }
        val dto = json.decodeFromString(SearchDto.serializer(), body)
        return CompanyPage(
            hits = dto.results.mapNotNull { it.toHit(query) },
            page = dto.page,
            totalPages = dto.total_pages,
            totalResults = dto.total_results,
        )
    }

    /**
     * Public directors of a company, for the briefing only: never stored in the database,
     * written only in the user's own briefing file.
     */
    suspend fun directors(siren: String): List<String> {
        val url = "$baseUrl/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", siren)
            .addQueryParameter("per_page", "1")
            .build()
        val dto = json.decodeFromString(DirectorsDto.serializer(), limiter.run { http.get(url) })
        return dto.results.firstOrNull { it.siren == siren }?.dirigeants.orEmpty().mapNotNull { d ->
            when (d.type_dirigeant) {
                "personne physique" -> listOfNotNull(d.prenoms?.split(' ')?.firstOrNull(), d.nom).joinToString(" ")
                    .takeIf(String::isNotBlank)?.let { name -> d.qualite?.let { "$name, $it" } ?: name }

                "personne morale" -> d.denomination?.let { name -> d.qualite?.let { "$name, $it" } ?: name }

                else -> null
            }
        }.distinct().take(10)
    }

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class DirectorsDto(val results: List<DirectorsResult> = emptyList())

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class DirectorsResult(val siren: String, val dirigeants: List<DirectorDto> = emptyList())

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class DirectorDto(
        val type_dirigeant: String? = null,
        val nom: String? = null,
        val prenoms: String? = null,
        val denomination: String? = null,
        val qualite: String? = null,
    )

    internal fun buildUrl(query: CompanyQuery, page: Int): HttpUrl {
        val near = query.near
        val builder = "$baseUrl/${if (near != null) "near_point" else "search"}".toHttpUrl().newBuilder()
        if (near != null) {
            builder.addQueryParameter("lat", near.latitude.toString())
            builder.addQueryParameter("long", near.longitude.toString())
            builder.addQueryParameter("radius", near.radiusKm.coerceIn(0.1, CompanyQuery.MAX_RADIUS_KM).toString())
        }
        if (query.nafCodes.isNotEmpty()) {
            builder.addQueryParameter(
                "activite_principale",
                query.nafCodes.joinToString(","),
            )
        }
        query.nafSection?.let { builder.addQueryParameter("section_activite_principale", it) }
        query.department?.let { builder.addQueryParameter("departement", it) }
        if (query.communes.isNotEmpty()) builder.addQueryParameter("code_commune", query.communes.joinToString(","))
        query.region?.let { builder.addQueryParameter("region", it) }
        if (query.sizeBands.isNotEmpty()) {
            builder.addQueryParameter("tranche_effectif_salarie", query.sizeBands.joinToString(","))
        }
        return builder
            .addQueryParameter("etat_administratif", "A")
            .addQueryParameter("per_page", PER_PAGE.toString())
            .addQueryParameter("page", page.toString())
            .build()
    }

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class SearchDto(
        val results: List<ResultDto> = emptyList(),
        val page: Int = 1,
        val total_pages: Int = 0,
        val total_results: Int = 0,
    )

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class ResultDto(
        val siren: String,
        val nom_complet: String? = null,
        val nom_raison_sociale: String? = null,
        val activite_principale: String? = null,
        val tranche_effectif_salarie: String? = null,
        val nature_juridique: String? = null,
        val etat_administratif: String? = null,
        val date_creation: String? = null,
        val opposition_diffusion_commerciale: Boolean? = null,
        val siege: EtabDto? = null,
        val matching_etablissements: List<EtabDto> = emptyList(),
        val complements: ComplementsDto? = null,
        val dirigeants: List<DirigeantDto> = emptyList(),
    ) {
        fun toHit(query: CompanyQuery): CompanyHit? {
            val legalName = (nom_raison_sociale ?: nom_complet)?.trim()?.takeIf(String::isNotEmpty) ?: return null
            val company = Company(
                siren = siren,
                legalName = legalName,
                displayName = nom_complet?.trim() ?: legalName,
                naf = activite_principale,
                sizeBand = tranche_effectif_salarie,
                legalForm = nature_juridique,
                isAssociation = complements?.est_association == true,
                isPublic = complements?.est_service_public == true || complements?.est_administration == true ||
                    nature_juridique?.startsWith("7") == true,
                active = etat_administratif == "A",
                creationDate = date_creation,
                headOfficeAddress = siege?.adresse,
                commercialOptOut = opposition_diffusion_commerciale == true,
                collectiveProcedureDate = null,
                bodaccCheckedAtEpochMillis = null,
                // Only legal persons: directors who are people are personal data and are not kept.
                groupSirens = dirigeants.filter { it.type_dirigeant == "personne morale" }
                    .mapNotNull { it.siren?.filter(Char::isDigit)?.takeIf { s -> s.length == 9 && s != siren } }
                    .distinct(),
            )
            // The establishment that matched the zone: never the head office by default (homonym trap).
            val open = matching_etablissements.filter { it.etat_administratif != "F" }
            val origin = query.origin
            val nearest = origin?.let { o ->
                open.mapNotNull { e ->
                    val lat = e.latitude?.toDoubleOrNull() ?: return@mapNotNull null
                    val lon = e.longitude?.toDoubleOrNull() ?: return@mapNotNull null
                    e to (lat - o.latitude) * (lat - o.latitude) + (lon - o.longitude) * (lon - o.longitude)
                }.minByOrNull { it.second }?.first
            }
            val located = query.department != null || query.region != null || query.near != null ||
                query.communes.isNotEmpty()
            val matching = nearest
                ?: open.firstOrNull()
                ?: matching_etablissements.firstOrNull()
                ?: siege.takeIf { !located }
                ?: return null
            return CompanyHit(company, matching.toEstablishment())
        }
    }

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class EtabDto(
        val siret: String? = null,
        val adresse: String? = null,
        val code_postal: String? = null,
        val libelle_commune: String? = null,
        val departement: String? = null,
        val latitude: String? = null,
        val longitude: String? = null,
        val est_siege: Boolean? = null,
        val etat_administratif: String? = null,
    ) {
        fun toEstablishment() = Establishment(
            siret = siret,
            address = adresse,
            postalCode = code_postal,
            city = libelle_commune,
            departmentCode = departement,
            latitude = latitude?.toDoubleOrNull(),
            longitude = longitude?.toDoubleOrNull(),
            isHeadOffice = est_siege == true,
            active = etat_administratif != "F",
        )
    }

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class DirigeantDto(val type_dirigeant: String? = null, val siren: String? = null)

    @Suppress("PropertyName", "ConstructorParameterNaming")
    @Serializable
    private data class ComplementsDto(
        val est_association: Boolean? = null,
        val est_service_public: Boolean? = null,
        val est_administration: Boolean? = null,
    )

    companion object {
        const val BASE_URL_NAME = "rechercheEntreprisesBaseUrl"
        const val DEFAULT_BASE_URL = "https://recherche-entreprises.api.gouv.fr"
        const val PER_PAGE = 25

        /** The API serves at most 10,000 results per query (400 pages of 25). */
        const val MAX_PAGE = 400
    }
}
