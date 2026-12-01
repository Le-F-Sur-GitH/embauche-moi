package io.github.lefsurgith.target.core.data.tracking

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.icegreen.greenmail.user.GreenMailUser
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.LlmRequest
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.ai.reply.ReplyClassifier
import io.github.lefsurgith.target.core.data.mail.MailAccountRepository
import io.github.lefsurgith.target.core.data.mail.OutboxSettings
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.ContactEntity
import io.github.lefsurgith.target.core.database.entity.asEntity
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.mail.MailClient
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.TaskAssignment
import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.MailProvider
import io.github.lefsurgith.target.core.model.mail.Security
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import io.github.lefsurgith.target.core.model.profile.Profile
import jakarta.mail.Message
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import java.io.File
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReplyTrackerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: TargetDatabase
    private lateinit var greenMail: GreenMail
    private lateinit var camille: GreenMailUser
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val trackingSettings by lazy { TrackingSettings(context) }
    private val outboxSettings by lazy { OutboxSettings(context) }
    private val siren = "552100554"
    private val firstId = "<a1@example.org>"

    /** Tuesday 1 December 2026, 10:00 in Paris; the application left 15 workdays earlier. */
    private val now = LocalDateTime.of(2026, 12, 1, 10, 0).atZone(SendSchedule.ZONE).toInstant().toEpochMilli()
    private val sentAt = LocalDateTime.of(2026, 11, 10, 9, 0).atZone(SendSchedule.ZONE).toInstant().toEpochMilli()

    private class Answers(vararg answers: String) : LlmProvider {
        val queue = ArrayDeque(answers.toList())
        var calls = 0
        override val id = "fake"

        override suspend fun complete(request: LlmRequest): LlmResult {
            calls++
            return LlmResult.Success(queue.removeFirst(), TokenUsage(1, 1), 1)
        }

        override suspend fun estimateCost(request: LlmRequest) = CostEstimate(0, 0, null, null)

        override suspend fun listModels() = Result.success(emptyList<String>())
    }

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
            camille = setUser("camille@example.org", "camille@example.org", "secret")
            setUser("rh@exemple-logiciel.fr", "rh@exemple-logiciel.fr", "x")
        }
    }

    @After
    fun tearDown() {
        db.close()
        greenMail.stop()
    }

    private val reminders = mutableListOf<Pair<Long, Long>>()

    private suspend fun tracker(fake: Answers): Pair<ReplyTracker, Long> {
        db.profileDao().upsert(
            Profile("Camille", "Martin", "0600000000", "camille@example.org", "Aix-en-Provence").asEntity(1),
        )
        val campaignId = CampaignRepository(db.campaignDao(), db.cvDao()).create("C")
        val dao = db.companyDao()
        dao.upsertRegisterData(
            siren, "EXEMPLE LOGICIEL", "EXEMPLE LOGICIEL", "62.01Z", "12", "5710", false, false, true,
            null, null, false, "", 1,
        )
        dao.replaceContacts(
            siren,
            listOf(
                ContactEntity(
                    0, siren, "rh@exemple-logiciel.fr", null, null, null, "https://exemple-logiciel.fr/",
                    "A", "HR_EMAIL", null, 1,
                ),
            ),
        )
        val accounts = MailAccountRepository(db.mailDao(), MemorySecrets(), MailClient())
        val account = MailAccount(
            provider = MailProvider.CUSTOM,
            email = "camille@example.org",
            displayName = "Camille Martin",
            smtpHost = "127.0.0.1",
            smtpPort = ServerSetupTest.SMTP.port,
            smtpSecurity = Security.NONE,
            imapHost = "127.0.0.1",
            imapPort = ServerSetupTest.IMAP.port,
        )
        assertThat(accounts.add(account, "secret")).isNull()
        val accountId = db.mailDao().accounts().single().id
        val appId = db.mailDao().insertApplication(
            ApplicationEntity(
                campaignId = campaignId, siren = siren, tone = "PRO_SOBRE", accountId = accountId,
                toEmail = "rh@exemple-logiciel.fr", contactLevel = "A", subject = "Candidature spontanée",
                status = "SENT", scheduledAt = sentAt, sentAt = sentAt, messageId = firstId, attempts = 0,
                error = null, createdAt = sentAt,
            ),
        )
        val ai = AiSettingsRepository(PreferenceDataStoreFactory.create { File(tmp.newFolder(), "ai.preferences_pb") })
        ai.setAssignment(TaskAssignment(LlmTask.REPLY_CLASSIFY, AiProviderId.ANTHROPIC, "test-haiku-5-5"))
        val factory = object : LlmProviderFactory {
            override suspend fun create(provider: AiProviderId): LlmProvider = fake
            override fun createWithKey(provider: AiProviderId, apiKey: String?, baseUrl: String?) = error("unused")
        }
        val classifier = ReplyClassifier(
            AiTaskRunner(ai, factory) {},
            PromptRepository({ File("../ai/src/main/assets/$it").takeIf(File::exists)?.readText() }),
        )
        val tracker = ReplyTracker(
            db.mailDao(), dao, db.exclusionDao(), db.profileDao(), accounts, MailClient(), classifier,
            trackingSettings, outboxSettings, TrackingNotifier(context),
        ).also {
            it.clock = { now }
            it.scheduleReminder = { id, at -> reminders += id to at }
        }
        return tracker to appId
    }

    private fun deliver(
        from: String,
        subject: String,
        text: String,
        inReplyTo: String? = firstId,
        headers: Map<String, String> = emptyMap(),
    ) {
        val session = jakarta.mail.Session.getInstance(java.util.Properties())
        val m = MimeMessage(session).apply {
            setFrom(InternetAddress(from))
            setRecipients(Message.RecipientType.TO, "camille@example.org")
            this.subject = subject
            inReplyTo?.let { setHeader("In-Reply-To", it) }
            headers.forEach { (k, v) -> setHeader(k, v) }
            setText(text, "UTF-8")
            saveChanges()
        }
        camille.deliver(m)
    }

    @Test
    fun interviewReplyIsStoredOnceWithReminderAndNoFollowUp() = runTest(timeout = 3.minutes) {
        val fake = Answers(
            """{"classification":"INTERVIEW","summary":"Entretien proposé le 8 décembre à 14 h.",
               "interview":{"date":"2026-12-08","time":"14:00","place":"Aix-en-Provence","video_link":null,"contact_name":null},
               "draft_reply":"Bonjour, merci pour votre retour."}""",
        )
        val (tracker, appId) = tracker(fake)
        deliver(
            "rh@exemple-logiciel.fr",
            "RE: Candidature spontanée",
            "Bonjour, pouvez-vous venir le 8 décembre à 14 h ?",
        )

        assertThat(tracker.run()).isEqualTo(1)
        assertThat(tracker.run()).isEqualTo(0)

        val reply = db.mailDao().replies(appId).single()
        assertThat(reply.classification).isEqualTo("INTERVIEW")
        assertThat(reply.draftReply).isNotEmpty()
        assertThat(db.mailDao().applicationById(appId)!!.status).isEqualTo("REPLIED_INTERVIEW")
        val expected = LocalDateTime.of(2026, 12, 7, 14, 0).atZone(SendSchedule.ZONE).toInstant().toEpochMilli()
        assertThat(reminders.single().second).isEqualTo(expected)
        assertThat(fake.calls).isEqualTo(1)
        // Answered: no follow-up goes to the company.
        assertThat(greenMail.getReceivedMessagesForDomain("exemple-logiciel.fr")).isEmpty()
    }

    @Test
    fun bounceAndStopAreHandledByRulesWithoutAi() = runTest(timeout = 3.minutes) {
        val fake = Answers()
        val (tracker, appId) = tracker(fake)
        deliver(
            "MAILER-DAEMON@mx.exemple-logiciel.fr",
            "Undelivered Mail",
            "Delivery failed.\nMessage-ID: $firstId",
            inReplyTo = null,
        )
        tracker.run()
        assertThat(db.mailDao().replies(appId).single().classification).isEqualTo("BOUNCE")
        assertThat(db.companyDao().contacts(siren).single().level).isEqualTo("D")

        deliver("rh@exemple-logiciel.fr", "RE: Candidature", "STOP\n\nLe 10 nov. 2026, Camille a écrit :\n> Madame,")
        tracker.run()
        assertThat(db.mailDao().replies(appId).map { it.classification }).containsExactly("BOUNCE", "OPT_OUT")
        assertThat(db.exclusionDao().exists(ExclusionType.COMPANY, siren)).isTrue()
        assertThat(fake.calls).isEqualTo(0)
    }

    @Test
    fun followUpGoesOnceInTheSameThread() = runTest(timeout = 3.minutes) {
        val (tracker, appId) = tracker(Answers())
        deliver(
            "rh@exemple-logiciel.fr",
            "Absence",
            "Je suis absente jusqu'au 15.",
            headers = mapOf("Auto-Submitted" to "auto-replied"),
        )

        tracker.run()
        tracker.run()

        val sent = greenMail.getReceivedMessagesForDomain("exemple-logiciel.fr").filter {
            it.getHeader("In-Reply-To") !=
                null
        }
        assertThat(sent.map { it.messageID }.distinct()).hasSize(1)
        val followUp = sent.first()
        assertThat(followUp.getHeader("In-Reply-To").single()).isEqualTo(firstId)
        assertThat(followUp.subject).isEqualTo("RE: Candidature spontanée")
        assertThat(
            ((followUp.content as jakarta.mail.Multipart).getBodyPart(0).content as String),
        ).contains("candidature spontanée envoyée le 10 novembre")
        val app = db.mailDao().applicationById(appId)!!
        assertThat(app.status).isEqualTo(ReplyTracker.FOLLOWED_UP)
        assertThat(app.followUpMessageId).isEqualTo(followUp.messageID)
    }

    @Test
    fun aiOutageKeepsTheReplyAsOther() = runTest(timeout = 3.minutes) {
        val (tracker, appId) = tracker(Answers("pas du json", "toujours pas"))
        deliver("rh@exemple-logiciel.fr", "RE: Candidature", "Bonjour, merci pour votre message.")
        tracker.run()
        assertThat(db.mailDao().replies(appId).single().classification).isEqualTo("OTHER")
    }
}
