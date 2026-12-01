package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.entity.HiringSignalEntity
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.campaign.BonusSignal
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.network.signal.FranceTravailClient
import io.github.lefsurgith.target.core.network.signal.FranceTravailCredentials
import io.github.lefsurgith.target.core.network.signal.LaBonneAlternanceClient
import io.github.lefsurgith.target.core.network.signal.SignalHit
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerializationException

enum class SignalSource(val label: String) {
    OFFER("Offre France Travail"),
    LA_BONNE_BOITE("La Bonne Boîte"),
    ALTERNANCE("La bonne alternance"),
}

/**
 * Hiring signals for the kept companies of a campaign (spec 3.1, 3.3 "Signal de recrutement"). A signal
 * only raises a score through the scorer, which cites it like any other source; it never filters. A
 * source without key, or failing, is skipped: the search goes on without it.
 */
@Singleton
class SignalCollector @Inject constructor(
    private val companies: CompanyDao,
    private val campaigns: CampaignRepository,
    private val secrets: SecretStore,
    private val franceTravail: FranceTravailClient,
    private val alternance: LaBonneAlternanceClient,
) {
    var clock: () -> Long = System::currentTimeMillis
    private val _lastError = MutableStateFlow<String?>(null)

    /** Last source failure, shown in Settings so that a wrong key does not go unnoticed. */
    val lastError: StateFlow<String?> = _lastError

    suspend fun collect(campaignId: Long): Int {
        val campaign = campaigns.get(campaignId) ?: return 0
        val romes = campaign.criteria.romeJobs.map { it.code }.distinct().take(MAX_ROMES)
        if (romes.isEmpty()) return 0
        val kept = companies.keptWithCompany(campaignId)
        val sirens = kept.map { it.candidate.siren }.toSet()
        if (sirens.isEmpty()) return 0
        val departments = kept.mapNotNull { it.candidate.departmentCode }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }.take(MAX_DEPARTMENTS)
        val bonus = campaign.criteria.bonusSignals
        val now = clock()
        val found = mutableListOf<HiringSignalEntity>()
        fun keep(source: SignalSource, hits: List<SignalHit>, text: (SignalHit) -> String, defaultUrl: String) {
            hits.filter { it.siret.take(9) in sirens }.forEach { hit ->
                found += HiringSignalEntity(hit.siret.take(9), source.name, hit.url ?: defaultUrl, text(hit), now)
            }
        }

        credentials()?.let { creds ->
            guarded(SignalSource.OFFER) {
                if (BonusSignal.ACTIVE_OFFERS in bonus) {
                    for (rome in romes) {
                        for (dep in departments) {
                            keep(SignalSource.OFFER, franceTravail.offers(creds, rome, dep), { hit ->
                                "Offre en cours publiée sur France Travail : " +
                                    "${hit.title ?: "intitulé non fourni"} (métier $rome)." +
                                    (hit.email?.let { " Contact publié dans l'offre : $it." } ?: "")
                            }, LBB_URL)
                        }
                    }
                }
            }
            guarded(SignalSource.LA_BONNE_BOITE) {
                if (BonusSignal.RECENT_HIRING in bonus) {
                    for (rome in romes) {
                        for (dep in departments) {
                            keep(SignalSource.LA_BONNE_BOITE, franceTravail.laBonneBoite(creds, rome, dep), {
                                "La Bonne Boîte (France Travail) : entreprise à fort potentiel d'embauche " +
                                    "pour le métier $rome " +
                                    "dans les 6 prochains mois (estimation statistique)."
                            }, LBB_URL)
                        }
                    }
                }
            }
        }
        val token = secrets.get(SECRET_LBA)
        val located = kept.mapNotNull { k ->
            k.candidate.latitude?.let { lat -> k.candidate.longitude?.let { lat to it } }
        }
        if (token != null && ContractType.ALTERNANCE in campaign.criteria.contracts && located.isNotEmpty() &&
            BonusSignal.ACTIVE_OFFERS in bonus
        ) {
            val lat = located.map { it.first }.average()
            val lon = located.map { it.second }.average()
            val radius = located.maxOf { (a, b) -> kmBetween(lat, lon, a, b) }.roundToInt() + 5
            guarded(SignalSource.ALTERNANCE) {
                for (rome in romes) {
                    keep(
                        SignalSource.ALTERNANCE,
                        alternance.search(
                            token,
                            rome,
                            lat,
                            lon,
                            radius.coerceAtMost(MAX_RADIUS_KM),
                        ),
                        { hit ->
                            "La bonne alternance : ${hit.title ?: "recruteur en alternance"} (métier $rome)."
                        },
                        LBA_URL,
                    )
                }
            }
        }
        val unique = found.distinctBy { Triple(it.siren, it.source, it.url) }
        if (unique.isNotEmpty()) companies.upsertSignals(unique)
        companies.purgeSignals(before = now - SIGNAL_TTL_MS)
        return unique.map { it.siren }.distinct().size
    }

    private suspend fun guarded(source: SignalSource, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: IOException) {
            _lastError.value = "${source.label} : ${e.message ?: "réseau indisponible"}"
        } catch (e: SerializationException) {
            _lastError.value = "${source.label} : réponse inattendue"
        } catch (e: IllegalArgumentException) {
            _lastError.value = "${source.label} : réponse inattendue"
        }
    }

    private suspend fun credentials(): FranceTravailCredentials? {
        val id = secrets.get(SECRET_FT_ID) ?: return null
        val secret = secrets.get(SECRET_FT_SECRET) ?: return null
        return FranceTravailCredentials(id, secret)
    }

    private fun kmBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = (lat2 - lat1) * KM_PER_DEGREE
        val dLon = (lon2 - lon1) * KM_PER_DEGREE * cos(Math.toRadians((lat1 + lat2) / 2))
        return kotlin.math.sqrt(dLat * dLat + dLon * dLon)
    }

    companion object {
        val SECRET_FT_ID = SecretKey("source.francetravail.id")
        val SECRET_FT_SECRET = SecretKey("source.francetravail.secret")
        val SECRET_LBA = SecretKey("source.lba")
        const val LBB_URL = "https://labonneboite.francetravail.fr/"
        const val LBA_URL = "https://labonnealternance.apprentissage.beta.gouv.fr/"

        /** Signals older than 60 days no longer say anything about hiring. */
        const val SIGNAL_TTL_MS = 60L * 24 * 3600 * 1000
        private const val MAX_ROMES = 5
        private const val MAX_DEPARTMENTS = 6
        private const val MAX_RADIUS_KM = 100
        private const val KM_PER_DEGREE = 111.2
    }
}
