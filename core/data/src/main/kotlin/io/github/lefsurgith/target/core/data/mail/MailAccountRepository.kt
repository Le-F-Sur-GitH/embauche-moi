package io.github.lefsurgith.target.core.data.mail

import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.entity.MailAccountEntity
import io.github.lefsurgith.target.core.datastore.SecretKey
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.mail.MailClient
import io.github.lefsurgith.target.core.mail.MailFailure
import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.MailProvider
import io.github.lefsurgith.target.core.model.mail.Security
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Mailboxes (spec 7.1). An account is saved only after a successful connection test. */
@Singleton
class MailAccountRepository @Inject constructor(
    private val dao: MailDao,
    private val secrets: SecretStore,
    private val client: MailClient,
) {
    var clock: () -> Long = System::currentTimeMillis

    val accounts: Flow<List<MailAccount>> = dao.observeAccounts().map { list -> list.map { it.toModel() } }

    /** @return null when the account was tested and saved, else the reason in French. */
    suspend fun add(account: MailAccount, password: String): String? {
        if (!account.provider.supported) return "${account.provider.label} n'est pas encore pris en charge."
        if (!account.email.matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) return "Adresse e-mail invalide."
        try {
            client.test(account, password)
        } catch (e: MailFailure) {
            return e.message
        }
        val id = dao.upsertAccount(account.copy(verifiedAtEpochMillis = clock()).toEntity())
        val savedId = if (id > 0) id else requireNotNull(dao.accounts().first { it.email == account.email }.id)
        secrets.put(passwordKey(savedId), password)
        return null
    }

    suspend fun setQuota(id: Long, quota: Int) {
        val account = dao.account(id) ?: return
        dao.upsertAccount(account.copy(dailyQuota = quota.coerceIn(1, MailAccount.MAX_DAILY_QUOTA)))
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        val account = dao.account(id) ?: return
        dao.upsertAccount(account.copy(enabled = enabled))
    }

    suspend fun remove(id: Long) {
        dao.deleteAccount(id)
        secrets.remove(passwordKey(id))
    }

    suspend fun password(id: Long): String? = secrets.get(passwordKey(id))

    companion object {
        fun passwordKey(id: Long) = SecretKey("mail.$id")

        fun MailAccountEntity.toModel() = MailAccount(
            id = id,
            provider = runCatching { MailProvider.valueOf(provider) }.getOrDefault(MailProvider.CUSTOM),
            email = email,
            displayName = displayName,
            smtpHost = smtpHost,
            smtpPort = smtpPort,
            smtpSecurity = runCatching { Security.valueOf(smtpSecurity) }.getOrDefault(Security.SSL),
            imapHost = imapHost,
            imapPort = imapPort,
            dailyQuota = dailyQuota,
            enabled = enabled,
            verifiedAtEpochMillis = verifiedAt,
        )

        fun MailAccount.toEntity() = MailAccountEntity(
            id = id,
            provider = provider.name,
            email = email,
            displayName = displayName,
            smtpHost = smtpHost,
            smtpPort = smtpPort,
            smtpSecurity = smtpSecurity.name,
            imapHost = imapHost,
            imapPort = imapPort,
            dailyQuota = dailyQuota.coerceIn(1, MailAccount.MAX_DAILY_QUOTA),
            enabled = enabled,
            verifiedAt = verifiedAtEpochMillis,
        )
    }
}
