package io.github.lefsurgith.target.core.data.search

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.model.campaign.BonusSignal
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.network.signal.FranceTravailClient
import io.github.lefsurgith.target.core.network.signal.LaBonneAlternanceClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignalCollectorTest {

    private lateinit var db: TargetDatabase
    private lateinit var server: MockWebServer
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val json = Json { ignoreUnknownKeys = true }

    private class Keys(private val values: Map<SecretKey, String>) : SecretStore {
        override suspend fun put(key: SecretKey, value: String) = Unit
        override suspend fun get(key: SecretKey) = values[key]
        override suspend fun remove(key: SecretKey) = Unit
        override fun observeStoredKeys(): Flow<Set<SecretKey>> = flowOf(values.keys)
        override suspend fun clear() = Unit
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, TargetDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    val body = when {
                        path.endsWith("/token") -> """{"access_token":"t","expires_in":1499}"""

                        path.contains("offresdemploi") ->
                            """{"resultats":[
                            {"id":"OFF1","intitule":"Développeur mobile","entreprise":{"siret":"55210055400013"},
                             "contact":{"courriel":"jobs@exemple-logiciel.fr"}},
                            {"id":"OFF2","intitule":"Développeur","entreprise":{"siret":"99999999900011"}}]}"""

                        path.contains(
                            "labonneboite",
                        ) -> """{"items":[{"siret":"55210055400013","company_name":"EXEMPLE"}]}"""

                        else -> return MockResponse.Builder().code(404).build()
                    }
                    return MockResponse.Builder().code(200).body(body).build()
                }
            }
            start()
        }
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private suspend fun collector(
        keys: Map<SecretKey, String>,
        bonus: Set<BonusSignal> = BonusSignal.entries.toSet(),
    ): Pair<SignalCollector, Long> {
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        val id = campaigns.create("C")
        val c = campaigns.get(id)!!
        campaigns.save(
            c.copy(
                criteria = c.criteria.copy(
                    contracts = setOf(ContractType.ALTERNANCE),
                    romeJobs = listOf(RomeRef("M1805", "Développeur")),
                    bonusSignals = bonus,
                ),
            ),
        )
        val dao = db.companyDao()
        listOf("552100554", "999999999").forEach { siren ->
            dao.upsertRegisterData(
                siren, "EXEMPLE $siren", "EXEMPLE", "62.01Z", "12", "5710", false, false, true,
                null, null, false, "", 1,
            )
        }
        dao.insertCandidate(
            CampaignCompanyEntity(
                id, "552100554", null, "1 RUE", "13100", "AIX", "13", 43.5, 5.4, true, true, 3.0,
                CandidateStatus.KEPT, "", 1,
            ),
        )
        // Not kept: its offers must be ignored.
        dao.insertCandidate(
            CampaignCompanyEntity(
                id, "999999999", null, "1 RUE", "13100", "AIX", "13", 43.5, 5.4, true, true, 3.0,
                CandidateStatus.REJECTED, "", 1,
            ),
        )
        val base = server.url("/").toString().trimEnd('/')
        val http = OkHttpClient()
        return SignalCollector(
            dao,
            campaigns,
            Keys(keys),
            FranceTravailClient(http, json, "$base/token", base),
            LaBonneAlternanceClient(http, json, base),
        ) to id
    }

    private val ftKeys = mapOf(SignalCollector.SECRET_FT_ID to "id", SignalCollector.SECRET_FT_SECRET to "secret")

    @Test
    fun keptCompaniesGetSourcedSignalsMatchedBySiret() = runTest {
        val (collector, id) = collector(ftKeys)
        assertThat(collector.collect(id)).isEqualTo(1)
        val signals = db.companyDao().signals("552100554", 0)
        assertThat(signals.map { it.source }).containsExactly("OFFER", "LA_BONNE_BOITE")
        assertThat(
            signals.first {
                it.source == "OFFER"
            }.url,
        ).isEqualTo("https://candidat.francetravail.fr/offres/recherche/detail/OFF1")
        assertThat(signals.first { it.source == "OFFER" }.text).contains("jobs@exemple-logiciel.fr")
        assertThat(db.companyDao().signals("999999999", 0)).isEmpty()
    }

    @Test
    fun noKeyOrSignalTurnedOffMeansNoCall() = runTest {
        val (collector, id) = collector(emptyMap())
        assertThat(collector.collect(id)).isEqualTo(0)
        assertThat(server.requestCount).isEqualTo(0)

        val (onlyOffers, id2) = collector(ftKeys, bonus = setOf(BonusSignal.ACTIVE_OFFERS))
        onlyOffers.collect(id2)
        assertThat(db.companyDao().signals("552100554", 0).map { it.source }).containsExactly("OFFER")
    }
}
