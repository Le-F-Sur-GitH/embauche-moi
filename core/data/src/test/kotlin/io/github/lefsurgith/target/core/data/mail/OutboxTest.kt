package io.github.lefsurgith.target.core.data.mail

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import io.github.lefsurgith.target.core.data.contact.ContactSettingsRepository
import io.github.lefsurgith.target.core.data.letter.FolderExporter
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.ContactEntity
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.asEntity
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.documents.CvFileStore
import io.github.lefsurgith.target.core.mail.MailClient
import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.MailProvider
import io.github.lefsurgith.target.core.model.mail.STOP_FOOTER
import io.github.lefsurgith.target.core.model.mail.Security
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import io.github.lefsurgith.target.core.model.profile.Profile
import java.io.File
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutboxTest {

    private lateinit var db: TargetDatabase
    private lateinit var greenMail: GreenMail
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val outboxSettings by lazy { OutboxSettings(context) }

    /** Tuesday 1 December 2026, 10:00 in Paris. */
    private var now = LocalDateTime.of(2026, 12, 1, 10, 0).atZone(SendSchedule.ZONE).toInstant().toEpochMilli()

    private class MemorySecrets : SecretStore {
        val values = MutableStateFlow<Map<SecretKey, String>>(emptyMap())
        override suspend fun put(key: SecretKey, value: String) {
            values.value = values.value + (key to value)
        }
        override suspend fun get(key: SecretKey) = values.value[key]
        override suspend fun remove(key: SecretKey) {
            values.value = values.value - key
        }
        override fun observeStoredKeys(): Flow<Set<SecretKey>> = values.map { it.keys }
        override suspend fun clear() {
            values.value = emptyMap()
        }
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, TargetDatabase::class.java).allowMainThreadQueries().build()
        greenMail = GreenMail(arrayOf(ServerSetupTest.SMTP, ServerSetupTest.IMAP)).apply {
            start()
            setUser("camille@example.org", "camille@example.org", "secret")
            setUser("rh@exemple-logiciel.fr", "rh@exemple-logiciel.fr", "x")
        }
    }

    @After
    fun tearDown() {
        db.close()
        greenMail.stop()
    }

    private suspend fun outbox(siteStatus: String = "VALIDATED_SIREN", quota: Int = 30): Pair<Outbox, Long> {
        db.profileDao().upsert(
            Profile("Camille", "Martin", "0600000000", "camille@example.org", "Aix-en-Provence").asEntity(1),
        )
        val cvFiles = CvFileStore(context)
        File(context.filesDir, "cv").mkdirs()
        cvFiles.file("cv.pdf").writeBytes("%PDF-1.7 cv".toByteArray())
        db.cvDao().insertDocument(
            CvDocumentEntity(
                0,
                "CV",
                "cv.pdf",
                1,
                1,
                true,
                "x",
                io.github.lefsurgith.target.core.model.cv.CvParseState.VALIDATED,
            ),
        )
        val campaigns = CampaignRepository(db.campaignDao(), db.cvDao())
        val id = campaigns.create("C")
        val dao = db.companyDao()
        dao.upsertRegisterData(
            "552100554", "EXEMPLE LOGICIEL", "EXEMPLE LOGICIEL", "62.01Z", "12", "5710", false, false, true,
            null, null, false, "", 1,
        )
        dao.setSite("552100554", "https://exemple-logiciel.fr/", siteStatus, null, 1)
        dao.replaceContacts(
            "552100554",
            listOf(
                ContactEntity(
                    0, "552100554", "rh@exemple-logiciel.fr", null, null, null, "https://exemple-logiciel.fr/",
                    "A", "HR_EMAIL", null, 1,
                ),
            ),
        )
        dao.upsertLetter(
            LetterEntity(
                id, "552100554", "PRO_SOBRE", "Candidature spontanée - Alternance Développeuse - Camille Martin",
                "Madame, Monsieur,", "Corps de la lettre.", "Mail court pour EXEMPLE LOGICIEL.", "[]", "READY",
                "[]", 1, 1,
            ),
        )
        val secrets = MemorySecrets()
        val accounts = MailAccountRepository(db.mailDao(), secrets, MailClient())
        val account = MailAccount(
            provider = MailProvider.CUSTOM, email = "camille@example.org", displayName = "Camille Martin",
            smtpHost = "127.0.0.1", smtpPort = ServerSetupTest.SMTP.port, smtpSecurity = Security.NONE,
            imapHost = "127.0.0.1", imapPort = ServerSetupTest.IMAP.port, dailyQuota = quota,
        )
        assertThat(accounts.add(account, "secret")).isNull()
        val folders = FolderExporter(
            context,
            dao,
            db.profileDao(),
            db.cvDao(),
            cvFiles,
            ReferentialRepository({ File("src/main/assets/$it").readText() }, Dispatchers.Unconfined),
        )
        val outbox = Outbox(
            context, db.mailDao(), dao, db.exclusionDao(), campaigns, db.profileDao(), accounts, MailClient(), folders,
            ContactSettingsRepository(context), outboxSettings,
        ).also {
            it.clock = { now }
            it.scheduleWork = {}
            it.letterPdf =
                { letter -> "Lettre de motivation - EXEMPLE LOGICIEL.pdf" to "%PDF-1.7 ${letter.siren}".toByteArray() }
        }
        return outbox to id
    }

    @Test
    fun queuedMailIsSentWithAttachmentsFooterAndHistory() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()

        assertThat(outbox.queue(id, "552100554", "PRO_SOBRE")).isNull()
        outbox.sendDue()

        // The delivered mail plus its copy filed in "Sent" (provider that does not file it itself).
        val all = greenMail.getReceivedMessagesForDomain("exemple-logiciel.fr")
        assertThat(all.map { it.messageID }.distinct()).hasSize(1)
        assertThat(all).hasLength(2)
        val received = all.first()
        assertThat(received.allRecipients.single().toString()).isEqualTo("rh@exemple-logiciel.fr")
        val raw = String(java.io.ByteArrayOutputStream().also { received.writeTo(it) }.toByteArray())
        assertThat(raw).contains("Lettre de motivation")
        assertThat(raw).contains("CV - Camille Martin.pdf")
        val text = (received.content as jakarta.mail.internet.MimeMultipart).getBodyPart(0).content as String
        assertThat(text).startsWith("Madame, Monsieur,")
        assertThat(text).endsWith(STOP_FOOTER)
        val app = db.mailDao().application(id, "552100554")!!
        assertThat(app.status).isEqualTo(AppStatus.SENT)
        assertThat(app.messageId).isNotNull()
        assertThat(db.companyDao().appliedSince(0)).containsExactly("552100554")
    }

    @Test
    fun sameCompanyCannotBeQueuedTwiceInThePeriod() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()
        outbox.queue(id, "552100554", "PRO_SOBRE")
        outbox.sendDue()
        assertThat(outbox.queue(id, "552100554", "PRO_SOBRE")).contains("Déjà candidaté")
    }

    @Test
    fun siteValidatedByNameOnlyIsNeverSentTo() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox(siteStatus = "VALIDATED_NAME")
        assertThat(outbox.queue(id, "552100554", "PRO_SOBRE")).contains("non validé par le SIREN")
        assertThat(greenMail.receivedMessages).isEmpty()
    }

    @Test
    fun nothingLeavesOutsideTheWindowOrWhenPaused() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()
        now = LocalDateTime.of(2026, 12, 5, 11, 0).atZone(SendSchedule.ZONE).toInstant().toEpochMilli() // Saturday
        outbox.queue(id, "552100554", "PRO_SOBRE")
        val app = db.mailDao().application(id, "552100554")!!
        val monday = LocalDateTime.of(2026, 12, 7, 8, 30).atZone(SendSchedule.ZONE).toInstant().toEpochMilli()
        assertThat(app.scheduledAt).isEqualTo(monday)
        outbox.sendDue()
        assertThat(greenMail.receivedMessages).isEmpty()

        now = monday + 60_000
        outboxSettings.setPaused(true)
        outbox.sendDue()
        assertThat(greenMail.receivedMessages).isEmpty()
    }

    @Test
    fun mailFromTheUsersOwnAppIsPreparedThenRecordedOnce() = runTest(timeout = 3.minutes) {
        // Yahoo refuses other apps: the mail opens in Yahoo Mail, filled in, with its attachments.
        val (outbox, id) = outbox()
        val dir = java.nio.file.Files.createTempDirectory("manual").toFile()
        val prep = outbox.manualMail(id, "552100554", "PRO_SOBRE", dir)
        assertThat(prep).isInstanceOf(ManualPrep.Ready::class.java)
        val mail = (prep as ManualPrep.Ready).mail
        assertThat(mail.files).hasSize(2)
        assertThat(mail.files.all { it.exists() && it.length() > 0 }).isTrue()
        assertThat(mail.body).contains(io.github.lefsurgith.target.core.model.mail.STOP_FOOTER)

        outbox.manualSent(id, "552100554", "PRO_SOBRE", mail)
        val app = db.mailDao().application(id, "552100554")!!
        assertThat(app.status).isEqualTo(AppStatus.SENT)
        assertThat(db.companyDao().appliedSince(0)).containsExactly("552100554")
        // Never twice in the period, whatever the way it left.
        assertThat(outbox.manualMail(id, "552100554", "PRO_SOBRE", dir)).isInstanceOf(ManualPrep.Problem::class.java)
        assertThat(greenMail.receivedMessages).isEmpty()
    }

    @Test
    fun formSubmittedByTheUserIsRecordedOnceWithHistory() = runTest(timeout = 3.minutes) {
        // Forms are sent by the user on the site: a site validated by name is enough.
        val (outbox, id) = outbox(siteStatus = "VALIDATED_NAME")
        assertThat(outbox.formSubmitted(id, "552100554", "PRO_SOBRE")).isNull()
        val app = db.mailDao().application(id, "552100554")!!
        assertThat(app.status).isEqualTo(AppStatus.FORM_SUBMITTED)
        assertThat(app.sentAt).isEqualTo(now)
        assertThat(db.companyDao().appliedSince(0)).containsExactly("552100554")
        assertThat(outbox.formSubmitted(id, "552100554", "PRO_SOBRE")).isNotNull()
        assertThat(greenMail.receivedMessages).isEmpty()
    }

    @Test
    fun reportAndWidgetCountWhatWasSent() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()
        outbox.queue(id, "552100554", "PRO_SOBRE")
        outbox.sendDue()
        val reports = io.github.lefsurgith.target.core.data.report.ReportRepository(
            context,
            db.mailDao(),
            db.companyDao(),
            CampaignRepository(db.campaignDao(), db.cvDao()),
            ReferentialRepository({ File("src/main/assets/$it").readText() }, Dispatchers.Unconfined),
        )
        val rows = reports.rows.first()
        assertThat(rows.single().status).isEqualTo("Envoyée")
        assertThat(rows.single().contact).isEqualTo("rh@exemple-logiciel.fr")
        assertThat(reports.dashboard.first().total.sent).isEqualTo(1)

        val widget = io.github.lefsurgith.target.core.data.tracking.WidgetSummaryProvider(
            context,
            db.mailDao(),
            io.github.lefsurgith.target.core.data.tracking.TrackingSettings(context),
        ).also { it.clock = { now } }
        val summary = widget.summary()
        assertThat(summary.sentToday).isEqualTo(1)
        assertThat(summary.nextFollowUp).isNotNull()
    }

    // --- Acceptance criteria, ---

    @Test
    fun acceptanceNothingLeavesWithoutARightSwipe() = runTest(timeout = 3.minutes) {
        val (outbox, _) = outbox()
        // A READY letter with a level A contact, but never queued by the user.
        outbox.sendDue()
        assertThat(greenMail.receivedMessages).isEmpty()
        assertThat(db.companyDao().appliedSince(0)).isEmpty()
    }

    @Test
    fun acceptanceNoDuplicateSirenAcrossCampaigns() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()
        outbox.queue(id, "552100554", "PRO_SOBRE")
        outbox.sendDue()
        val other = CampaignRepository(db.campaignDao(), db.cvDao()).create("Autre campagne")
        db.companyDao().upsertLetter(db.companyDao().getLetter(id, "552100554", "PRO_SOBRE")!!.copy(campaignId = other))
        assertThat(outbox.queue(other, "552100554", "PRO_SOBRE")).contains("Déjà candidaté")
        assertThat(
            greenMail.getReceivedMessagesForDomain("exemple-logiciel.fr").map {
                it.messageID
            }.distinct(),
        ).hasSize(1)
    }

    @Test
    fun acceptanceNeverToAnAddressOnAnotherDomain() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()
        db.companyDao().replaceContacts(
            "552100554",
            listOf(
                ContactEntity(
                    0, "552100554", "jobs@groupe-exemple.com", null, null, null, "https://exemple-logiciel.fr/",
                    "D", "HR_EMAIL", "Autre domaine", 1,
                ),
            ),
        )
        assertThat(outbox.queue(id, "552100554", "PRO_SOBRE")).contains("Aucune adresse")
        outbox.sendDue()
        assertThat(greenMail.receivedMessages).isEmpty()
    }

    @Test
    fun acceptanceABlockedLetterNeverLeaves() = runTest(timeout = 3.minutes) {
        val (outbox, id) = outbox()
        assertThat(outbox.queue(id, "552100554", "PRO_SOBRE")).isNull()
        // The letter is edited into a failing one after queueing: the final check stops it.
        db.companyDao().upsertLetter(db.companyDao().getLetter(id, "552100554", "PRO_SOBRE")!!.copy(status = "BLOCKED"))
        outbox.sendDue()
        assertThat(greenMail.receivedMessages).isEmpty()
        assertThat(db.mailDao().application(id, "552100554")!!.status).isEqualTo(AppStatus.FAILED)
        assertThat(outbox.queue(id, "552100554", "PRO_SOBRE")).isNotNull()
    }
}
