package io.github.lefsurgith.target.core.mail

import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.Security
import jakarta.activation.DataHandler
import jakarta.mail.AuthenticationFailedException
import jakarta.mail.Flags
import jakarta.mail.Folder
import jakarta.mail.Message
import jakarta.mail.MessagingException
import jakarta.mail.Session
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import jakarta.mail.util.ByteArrayDataSource
import java.io.ByteArrayOutputStream
import java.util.Properties
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Attachment(val fileName: String, val mimeType: String, val bytes: ByteArray)

data class OutgoingMail(
    val to: String,
    val subject: String,
    val body: String,
    val attachments: List<Attachment> = emptyList(),
    /** Follow-ups stay in the same thread (spec 7.3). */
    val inReplyTo: String? = null,
    val references: List<String> = emptyList(),
)

/** A sent mail: its Message-ID (to thread replies and follow-ups) and its raw .eml bytes (spec 8). */
data class SentMail(val messageId: String, val eml: ByteArray)

sealed class MailFailure(message: String) : Exception(message) {
    class Auth :
        MailFailure("Identifiants refusés. Pour Yahoo, Gmail et iCloud, utilisez un mot de passe d'application.")

    class Connection(detail: String?) :
        MailFailure(
            "Serveur de messagerie injoignable${detail?.let {
                " ($it)"
            } ?: ""}.",
        )

    class Rejected(detail: String?) : MailFailure("Envoi refusé par le serveur${detail?.let { " : $it" } ?: ""}.")
}

/** SMTP and IMAP with Jakarta Mail (Angus), compatible with Android (spec 7.1). */
@Singleton
class MailClient @Inject constructor() {

    var timeoutMs: Int = 20_000

    /** Mandatory before an account is activated (spec 7.1): SMTP authentication and IMAP login. */
    suspend fun test(account: MailAccount, password: String) = withContext(Dispatchers.IO) {
        mapErrors {
            session(account, password).getTransport("smtp").use {
                it.connect(account.smtpHost, account.smtpPort, account.email, password)
            }
            session(account, password).getStore("imap").use {
                it.connect(account.imapHost, account.imapPort, account.email, password)
            }
        }
    }

    suspend fun send(account: MailAccount, password: String, mail: OutgoingMail): SentMail =
        withContext(Dispatchers.IO) {
            mapErrors {
                val session = session(account, password)
                val messageId = "<${UUID.randomUUID()}@${account.email.substringAfter('@')}>"
                val message = object : MimeMessage(session) {
                    override fun updateMessageID() = setHeader("Message-ID", messageId)
                }
                message.setFrom(InternetAddress(account.email, account.displayName, "UTF-8"))
                message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(mail.to, true))
                message.setSubject(mail.subject, "UTF-8")
                mail.inReplyTo?.let { message.setHeader("In-Reply-To", it) }
                if (mail.references.isNotEmpty()) message.setHeader("References", mail.references.joinToString(" "))
                val multipart = MimeMultipart()
                multipart.addBodyPart(MimeBodyPart().apply { setText(mail.body, "UTF-8") })
                mail.attachments.forEach { a ->
                    multipart.addBodyPart(
                        MimeBodyPart().apply {
                            dataHandler = DataHandler(ByteArrayDataSource(a.bytes, a.mimeType))
                            setFileName(jakarta.mail.internet.MimeUtility.encodeText(a.fileName, "UTF-8", null))
                        },
                    )
                }
                message.setContent(multipart)
                message.sentDate = java.util.Date()
                message.saveChanges()
                session.getTransport("smtp").use { transport ->
                    transport.connect(account.smtpHost, account.smtpPort, account.email, password)
                    transport.sendMessage(message, message.allRecipients)
                }
                val eml = ByteArrayOutputStream().also { message.writeTo(it) }.toByteArray()
                SentMail(messageId, eml)
            }
        }

    /** Files a copy in "Sent" when the provider does not do it (spec 7.1). */
    suspend fun appendToSent(account: MailAccount, password: String, eml: ByteArray) = withContext(Dispatchers.IO) {
        mapErrors {
            val session = session(account, password)
            session.getStore("imap").use { store ->
                store.connect(account.imapHost, account.imapPort, account.email, password)
                val folder =
                    sentFolder(store)
                        ?: store.getFolder("Sent").also { if (!it.exists()) it.create(Folder.HOLDS_MESSAGES) }
                folder.open(Folder.READ_WRITE)
                try {
                    val copy = MimeMessage(session, eml.inputStream())
                    copy.setFlag(Flags.Flag.SEEN, true)
                    folder.appendMessages(arrayOf(copy))
                } finally {
                    folder.close(false)
                }
            }
        }
    }

    /** Inbox messages received since [sinceEpochMillis], newest last (spec 7.5). Read-only, nothing is flagged. */
    suspend fun fetchInbox(
        account: MailAccount,
        password: String,
        sinceEpochMillis: Long,
        limit: Int = 200,
    ): List<IncomingMail> = withContext(Dispatchers.IO) {
        mapErrors {
            session(account, password).getStore("imap").use { store ->
                store.connect(account.imapHost, account.imapPort, account.email, password)
                val inbox = store.getFolder("INBOX")
                inbox.open(Folder.READ_ONLY)
                try {
                    // IMAP SINCE has day precision: filter again on the exact time.
                    val found = inbox.search(
                        jakarta.mail.search.ReceivedDateTerm(
                            jakarta.mail.search.ComparisonTerm.GE,
                            java.util.Date(sinceEpochMillis),
                        ),
                    )
                    found.takeLast(limit).mapNotNull { m ->
                        val received = (m.receivedDate ?: m.sentDate)?.time ?: return@mapNotNull null
                        if (received < sinceEpochMillis) return@mapNotNull null
                        toIncoming(m as MimeMessage, received)
                    }
                } finally {
                    inbox.close(false)
                }
            }
        }
    }

    private fun toIncoming(m: MimeMessage, received: Long): IncomingMail {
        val from = (m.from?.firstOrNull() as? InternetAddress)?.address.orEmpty()
        val contentType = m.contentType.orEmpty().lowercase()
        val report = "multipart/report" in contentType ||
            from.substringBefore('@').lowercase().let { it == "mailer-daemon" || it == "postmaster" }
        val auto = m.getHeader("Auto-Submitted")?.any { !it.equals("no", true) } == true ||
            m.getHeader("X-Autoreply") != null || m.getHeader("X-Autorespond") != null
        return IncomingMail(
            messageId = m.messageID,
            inReplyTo = m.getHeader("In-Reply-To")?.firstOrNull(),
            references = m.getHeader("References")?.toList().orEmpty(),
            from = from,
            subject = m.subject.orEmpty(),
            receivedAtEpochMillis = received,
            text = MailText.extract(m, includeAll = report).take(MAX_TEXT),
            isDeliveryReport = report,
            isAutoReply = auto,
        )
    }

    private fun sentFolder(store: jakarta.mail.Store): Folder? {
        val all = store.defaultFolder.list("*")
        all.firstOrNull { f ->
            (f as? org.eclipse.angus.mail.imap.IMAPFolder)?.attributes?.any { it.equals("\\Sent", true) } ==
                true
        }
            ?.let { return it }
        return all.firstOrNull { it.name.lowercase() in SENT_NAMES }
    }

    internal fun session(account: MailAccount, password: String): Session {
        val p = Properties()
        p["mail.smtp.auth"] = "true"
        p["mail.smtp.connectiontimeout"] = timeoutMs
        p["mail.smtp.timeout"] = timeoutMs
        p["mail.imap.connectiontimeout"] = timeoutMs
        p["mail.imap.timeout"] = timeoutMs
        when (account.smtpSecurity) {
            Security.SSL -> p["mail.smtp.ssl.enable"] = "true"

            Security.STARTTLS -> {
                p["mail.smtp.starttls.enable"] = "true"
                p["mail.smtp.starttls.required"] = "true"
            }

            Security.NONE -> Unit
        }
        if (account.smtpSecurity != Security.NONE) {
            p["mail.imap.ssl.enable"] = "true"
            p["mail.smtp.ssl.checkserveridentity"] = "true"
            p["mail.imap.ssl.checkserveridentity"] = "true"
        }
        return Session.getInstance(p)
    }

    private inline fun <T> mapErrors(block: () -> T): T = try {
        block()
    } catch (e: AuthenticationFailedException) {
        throw MailFailure.Auth()
    } catch (e: jakarta.mail.SendFailedException) {
        throw MailFailure.Rejected(e.message?.take(150))
    } catch (e: MessagingException) {
        if (e.message?.contains("535") == true ||
            e.message?.contains("authentication", ignoreCase = true) == true
        ) {
            throw MailFailure.Auth()
        }
        throw MailFailure.Connection(e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName)
    }

    private inline fun <T : AutoCloseable, R> T.use(block: (T) -> R): R = try {
        block(this)
    } finally {
        runCatching { close() }
    }

    private companion object {
        const val MAX_TEXT = 20_000
        val SENT_NAMES =
            setOf("sent", "envoyés", "envoyes", "sent messages", "sent items", "éléments envoyés", "inbox.sent")
    }
}
