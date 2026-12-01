package io.github.lefsurgith.target.core.mail

import com.google.common.truth.Truth.assertThat
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.MailProvider
import io.github.lefsurgith.target.core.model.mail.Security
import jakarta.mail.internet.MimeMultipart
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** Against a real local SMTP/IMAP server (GreenMail), as spec 11.1 asks. */
class MailClientTest {

    private lateinit var greenMail: GreenMail
    private lateinit var camille: com.icegreen.greenmail.user.GreenMailUser
    private val client = MailClient()

    private val account = MailAccount(
        provider = MailProvider.CUSTOM,
        email = "camille@example.org",
        displayName = "Camille Martin",
        smtpHost = "127.0.0.1",
        smtpPort = ServerSetupTest.SMTP.port,
        smtpSecurity = Security.NONE,
        imapHost = "127.0.0.1",
        imapPort = ServerSetupTest.IMAP.port,
    )

    @Before
    fun setUp() {
        greenMail = GreenMail(arrayOf(ServerSetupTest.SMTP, ServerSetupTest.IMAP)).apply {
            start()
            camille = setUser("camille@example.org", "camille@example.org", "secret")
            setUser("rh@exemple-logiciel.fr", "rh@exemple-logiciel.fr", "x")
        }
    }

    @After
    fun tearDown() = greenMail.stop()

    @Test
    fun `connection test checks SMTP and IMAP credentials`() = runTest {
        client.test(account, "secret")
        assertThrows(MailFailure.Auth::class.java) { kotlinx.coroutines.runBlocking { client.test(account, "wrong") } }
    }

    @Test
    fun `sends with attachments, threading headers and our Message-ID`() = runTest {
        val sent = client.send(
            account,
            "secret",
            OutgoingMail(
                to = "rh@exemple-logiciel.fr",
                subject = "Candidature spontanée - Alternance Développeuse - Camille Martin",
                body = "Madame, Monsieur,\n\nVeuillez trouver ma candidature.\n\nSTOP",
                attachments = listOf(
                    Attachment("Lettre de motivation - EXEMPLE.pdf", "application/pdf", "%PDF-1.7".toByteArray()),
                ),
                inReplyTo = "<first@example.org>",
                references = listOf("<first@example.org>"),
            ),
        )

        val received = greenMail.receivedMessages.single()
        assertThat(received.messageID).isEqualTo(sent.messageId)
        assertThat(received.subject).isEqualTo("Candidature spontanée - Alternance Développeuse - Camille Martin")
        assertThat(received.getHeader("In-Reply-To").single()).isEqualTo("<first@example.org>")
        val parts = received.content as MimeMultipart
        assertThat(parts.count).isEqualTo(2)
        assertThat(
            jakarta.mail.internet.MimeUtility.decodeText(parts.getBodyPart(1).fileName),
        ).isEqualTo("Lettre de motivation - EXEMPLE.pdf")
        assertThat(String(sent.eml)).contains("Message-ID: ${sent.messageId}")
    }

    @Test
    fun `files a copy in Sent over IMAP`() = runTest {
        val sent = client.send(account, "secret", OutgoingMail("rh@exemple-logiciel.fr", "Objet", "Corps"))
        client.appendToSent(account, "secret", sent.eml)

        val store = client.session(account, "secret").getStore("imap")
        store.connect("127.0.0.1", ServerSetupTest.IMAP.port, "camille@example.org", "secret")
        val sentFolder = store.getFolder("Sent")
        sentFolder.open(jakarta.mail.Folder.READ_ONLY)
        assertThat(sentFolder.messages.single().getHeader("Message-ID").single()).isEqualTo(sent.messageId)
        store.close()
    }

    @Test
    fun `reads replies and bounces from the inbox`() = runTest {
        val sent = client.send(account, "secret", OutgoingMail("rh@exemple-logiciel.fr", "Candidature", "Corps"))
        val session = client.session(account, "secret")
        val reply = jakarta.mail.internet.MimeMessage(session).apply {
            setFrom(jakarta.mail.internet.InternetAddress("rh@exemple-logiciel.fr"))
            setRecipients(jakarta.mail.Message.RecipientType.TO, "camille@example.org")
            subject = "RE: Candidature"
            setHeader("In-Reply-To", sent.messageId)
            setText("Bonjour, seriez-vous disponible mardi à 14 h ?", "UTF-8")
        }
        val bounce = jakarta.mail.internet.MimeMessage(session).apply {
            setFrom(jakarta.mail.internet.InternetAddress("MAILER-DAEMON@mx.exemple.fr"))
            setRecipients(jakarta.mail.Message.RecipientType.TO, "camille@example.org")
            subject = "Undelivered Mail Returned to Sender"
            setText("Delivery failed for rh@inconnu.fr\n\nMessage-ID: ${sent.messageId}", "UTF-8")
        }
        reply.saveChanges()
        bounce.saveChanges()
        camille.deliver(reply)
        camille.deliver(bounce)

        val inbox = client.fetchInbox(account, "secret", System.currentTimeMillis() - 3_600_000)

        val r = inbox.single { it.subject == "RE: Candidature" }
        assertThat(r.referencedIds()).containsExactly(sent.messageId)
        assertThat(r.text).contains("mardi à 14 h")
        assertThat(r.isDeliveryReport).isFalse()
        val b = inbox.single { it.isDeliveryReport }
        assertThat(b.referencedIds()).contains(sent.messageId)
    }

    @Test
    fun `html is reduced to text`() {
        assertThat(MailText.stripHtml("<p>Bonjour&nbsp;Camille</p><style>x{}</style><br>Merci"))
            .isEqualTo("Bonjour Camille\nMerci")
    }
}
