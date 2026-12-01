package io.github.lefsurgith.target.core.data.contact

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CompanyExcerptEntity
import io.github.lefsurgith.target.core.model.contact.ContactKind
import io.github.lefsurgith.target.core.model.contact.ContactLevel
import io.github.lefsurgith.target.core.network.source.DnsClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactFinderTest {

    private lateinit var db: TargetDatabase
    private lateinit var server: MockWebServer
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val siren = "552100554"
    private val site = "https://www.exemple-logiciel.fr/"
    private val settings by lazy { ContactSettingsRepository(context) }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, TargetDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private suspend fun finder(pages: List<Pair<String, String>>, allowDeduced: Boolean = false): ContactFinder {
        val dao = db.companyDao()
        dao.upsertRegisterData(
            siren, "EXEMPLE LOGICIEL", "EXEMPLE LOGICIEL", "62.01Z", "12", "5710", false, false, true,
            null, null, false, "", 1,
        )
        dao.setSite(siren, site, "VALIDATED_SIREN", site + "mentions", 1)
        dao.replaceExcerpts(
            siren,
            pages.mapIndexed { i, (category, text) ->
                CompanyExcerptEntity(0, siren, "${site}page$i", category, "", text, 1)
            },
        )
        settings.setAllowDeduced(allowDeduced)
        val dns = DnsClient(OkHttpClient(), Json { ignoreUnknownKeys = true }, server.url("/").toString().trimEnd('/'))
        return ContactFinder(dao, dns, settings, db.mailDao())
    }

    @Test
    fun hrAddressWithNamedRecruiterIsLevelA() = runTest {
        val contacts = finder(
            listOf(
                "CAREERS" to
                    "Rejoignez-nous ! Camille Martin, Chargée de recrutement. Écrivez à recrutement@exemple-logiciel.fr",
                "CONTACT" to "Contact : contact@exemple-logiciel.fr",
            ),
        ).find(siren)

        assertThat(contacts.map { it.level }).containsExactly(ContactLevel.A, ContactLevel.B).inOrder()
        val best = contacts.first()
        assertThat(best.email).isEqualTo("recrutement@exemple-logiciel.fr")
        assertThat(best.salutation).isEqualTo("Madame Martin,")
    }

    @Test
    fun addressOnAnotherDomainIsNeverSendable() = runTest {
        val contacts = finder(listOf("CONTACT" to "Candidatures : jobs@groupe-exemple.com")).find(siren)
        val c = contacts.first { it.email == "jobs@groupe-exemple.com" }
        assertThat(c.level).isEqualTo(ContactLevel.D)
        assertThat(c.level.sendable).isFalse()
    }

    @Test
    fun deducedAddressesNeedTheOptionAndAnMxRecord() = runTest {
        val noEmail = listOf("CONTACT" to "Utilisez notre formulaire.")
        assertThat(finder(noEmail).find(siren).map { it.kind }).containsExactly(ContactKind.FORM)

        server.enqueue(
            MockResponse.Builder().code(
                200,
            ).body("""{"Status":0,"Answer":[{"type":15,"data":"10 mx.exemple-logiciel.fr."}]}""").build(),
        )
        val withOption = finder(noEmail, allowDeduced = true).find(siren)
        assertThat(withOption.filter { it.level == ContactLevel.C }.map { it.email })
            .containsExactly(
                "recrutement@exemple-logiciel.fr",
                "rh@exemple-logiciel.fr",
                "jobs@exemple-logiciel.fr",
                "carrieres@exemple-logiciel.fr",
            )
        assertThat(server.takeRequest().url.queryParameter("type")).isEqualTo("MX")

        server.enqueue(MockResponse.Builder().code(200).body("""{"Status":3}""").build())
        assertThat(finder(noEmail, allowDeduced = true).find(siren).none { it.level == ContactLevel.C }).isTrue()
    }

    @Test
    fun noValidatedSiteMeansFolderOnly() = runTest {
        val f = finder(emptyList())
        db.companyDao().setSite(siren, null, "NOT_FOUND", null, 2)
        val contacts = f.find(siren)
        assertThat(contacts.single().kind).isEqualTo(ContactKind.NONE)
        assertThat(contacts.single().level).isEqualTo(ContactLevel.D)
    }
}
