package io.github.lefsurgith.target.feature.outbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.mail.LetterCard
import io.github.lefsurgith.target.core.data.mail.MailAccountRepository
import io.github.lefsurgith.target.core.data.mail.OutboxItem
import io.github.lefsurgith.target.core.data.mail.OutboxRepository
import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.MailProvider
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountDialog(
    val provider: MailProvider = MailProvider.YAHOO,
    val email: String = "",
    val displayName: String = "",
    val password: String = "",
    val quota: Int = MailAccount.DEFAULT_DAILY_QUOTA,
    val smtpHost: String = "",
    val imapHost: String = "",
    val testing: Boolean = false,
    val error: String? = null,
)

data class EditDialog(
    val card: LetterCard,
    val body: String,
    val emailBody: String,
    val problems: List<String> = emptyList(),
)

data class OutboxUiState(
    val loading: Boolean = true,
    val accounts: List<MailAccount> = emptyList(),
    val paused: Boolean = false,
    val deck: List<LetterCard> = emptyList(),
    val items: List<OutboxItem> = emptyList(),
    val accountDialog: AccountDialog? = null,
    val editDialog: EditDialog? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class OutboxViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val accounts: MailAccountRepository,
) : ViewModel() {

    private val local = MutableStateFlow(OutboxUiState())

    val state: StateFlow<OutboxUiState> = combine(
        local,
        accounts.accounts,
        outbox.settings.paused,
        outbox.deck,
        outbox.items,
    ) {
            l,
            acc,
            paused,
            deck,
            items,
        ->
        l.copy(loading = false, accounts = acc, paused = paused, deck = deck, items = items)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutboxUiState())

    /** Right swipe: queued, never sent at once (spec 4.2, 7.2). */
    fun send(card: LetterCard) = act { outbox.send(card) ?: "Candidature programmée pour ${card.legalName}." }

    fun reject(card: LetterCard) = act {
        outbox.reject(card)
        "Lettre écartée."
    }

    fun folderOnly(card: LetterCard) = act {
        outbox.folderOnly(card)
        "Rangée en dossier seulement."
    }

    fun cancel(applicationId: Long) = act {
        outbox.cancel(applicationId)
        "Envoi annulé."
    }

    fun setPaused(paused: Boolean) = act {
        outbox.setPaused(paused)
        if (paused) "Envois en pause." else "Envois repris."
    }

    fun openEdit(card: LetterCard) = local.update { it.copy(editDialog = EditDialog(card, card.body, card.emailBody)) }

    fun changeEdit(body: String, emailBody: String) = local.update { s ->
        s.copy(editDialog = s.editDialog?.copy(body = body, emailBody = emailBody))
    }

    fun saveEdit() {
        val dialog = local.value.editDialog ?: return
        viewModelScope.launch {
            val problems = outbox.edit(dialog.card, dialog.body, dialog.emailBody)
            local.update {
                if (problems.isEmpty()) {
                    it.copy(editDialog = null, message = "Lettre modifiée et contrôlée.")
                } else {
                    it.copy(editDialog = dialog.copy(problems = problems))
                }
            }
        }
    }

    fun closeEdit() = local.update { it.copy(editDialog = null) }

    fun openAccount() = local.update { it.copy(accountDialog = AccountDialog()) }

    fun changeAccount(change: (AccountDialog) -> AccountDialog) = local.update { s ->
        s.copy(accountDialog = s.accountDialog?.let(change)?.copy(error = null))
    }

    fun closeAccount() = local.update { it.copy(accountDialog = null) }

    /** Saved only after a successful SMTP and IMAP test (spec 7.1). */
    fun testAndSaveAccount() {
        val d = local.value.accountDialog ?: return
        local.update { it.copy(accountDialog = d.copy(testing = true)) }
        viewModelScope.launch {
            var account = MailAccount.from(
                d.provider,
                d.email,
                d.displayName.ifBlank {
                    d.email
                },
            ).copy(dailyQuota = d.quota)
            if (d.provider ==
                MailProvider.CUSTOM
            ) {
                account = account.copy(smtpHost = d.smtpHost.trim(), imapHost = d.imapHost.trim())
            }
            val error = accounts.add(account, d.password)
            local.update {
                if (error == null) {
                    it.copy(accountDialog = null, message = "Boîte ${account.email} vérifiée et ajoutée.")
                } else {
                    it.copy(accountDialog = d.copy(testing = false, error = error))
                }
            }
        }
    }

    fun removeAccount(id: Long) = act {
        accounts.remove(id)
        "Boîte retirée."
    }

    fun consumeMessage() = local.update { it.copy(message = null) }

    private fun act(block: suspend () -> String) {
        if (local.value.busy) return
        local.update { it.copy(busy = true) }
        viewModelScope.launch {
            val message = block()
            local.update { it.copy(busy = false, message = message) }
        }
    }
}
