package io.github.lefsurgith.target.core.data.contact

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.entity.ContactEntity
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.model.contact.Contact
import io.github.lefsurgith.target.core.model.contact.ContactExtraction
import io.github.lefsurgith.target.core.model.contact.ContactKind
import io.github.lefsurgith.target.core.model.contact.ContactLevel
import io.github.lefsurgith.target.core.model.contact.Gender
import io.github.lefsurgith.target.core.network.source.DnsClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** "Adresses déduites" option of spec 6.2, off by default. */
@Singleton
class ContactSettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("contact_settings") }

    val allowDeduced: Flow<Boolean> = store.data.map { it[ALLOW_DEDUCED] ?: false }

    suspend fun setAllowDeduced(value: Boolean) {
        store.edit { it[ALLOW_DEDUCED] = value }
    }

    private companion object {
        val ALLOW_DEDUCED = booleanPreferencesKey("allow_deduced")
    }
}

/**
 * Finds who to write to (spec 6.1), from the pages of the validated site only, and ranks the
 * result by confidence level (6.2). Never invents an address from a person's name.
 */
@Singleton
class ContactFinder @Inject constructor(
    private val companies: CompanyDao,
    private val dns: DnsClient,
    private val settings: ContactSettingsRepository,
    private val mail: io.github.lefsurgith.target.core.database.dao.MailDao,
) {
    var clock: () -> Long = System::currentTimeMillis

    suspend fun find(siren: String): List<Contact> {
        val company = requireNotNull(companies.get(siren))
        val site = company.validatedSite?.toHttpUrlOrNull()
        val contacts = if (site == null) {
            listOf(none(siren, "Pas de site officiel validé : dossier de candidature seulement."))
        } else {
            fromSite(siren, site.host)
        }
        companies.replaceContacts(siren, contacts.map { it.toEntity() })
        if (site != null) savePhones(siren)
        return contacts.sortedBy { it.level }
    }

    /** Numbers published on the validated site, kept only to recognise incoming calls (spec 7.9). */
    private suspend fun savePhones(siren: String) {
        val phones = companies.observeExcerpts(siren).first().flatMap { e ->
            io.github.lefsurgith.target.core.model.mail.PhoneNumbers.extract(e.text).map {
                io.github.lefsurgith.target.core.database.entity.CompanyPhoneEntity(siren, it, e.url)
            }
        }.distinctBy { it.number }
        if (phones.isNotEmpty()) mail.insertPhones(phones)
    }

    private suspend fun fromSite(siren: String, domain: String): List<Contact> {
        val excerpts = companies.observeExcerpts(siren).first()
        val people = excerpts.flatMap { ContactExtraction.people(it.text, it.url) }
        // Spec 6.1 rank 2: an address published in a France Travail offer of the same SIREN, after the
        // site's own, and under the same domain rule.
        val offers = companies.signals(
            siren,
            since =
                clock() - io.github.lefsurgith.target.core.data.search.SignalCollector.SIGNAL_TTL_MS,
        )
            .filter { it.source == io.github.lefsurgith.target.core.data.search.SignalSource.OFFER.name }
        val emails = (
            excerpts.flatMap { ContactExtraction.emails(it.text, it.url, domain) } +
                offers.flatMap { ContactExtraction.emails(it.text, it.url, domain) }
            ).distinctBy { it.email }

        val found = emails.map { e ->
            val person = if (e.kind ==
                ContactKind.HR_EMAIL
            ) {
                people.singleOrNull { it.sourceUrl == e.sourceUrl }
            } else {
                null
            }
            when {
                // Spec 6.2: the e-mail domain must be the site's; another domain is never sent to automatically.
                !e.sameDomain -> Contact(
                    siren, e.email, person?.name, person?.role, person?.gender, e.sourceUrl, ContactLevel.D, e.kind,
                    note = "Adresse d'un autre domaine que le site officiel : envoi manuel seulement.",
                )

                e.kind == ContactKind.HR_EMAIL -> Contact(
                    siren,
                    e.email,
                    person?.name,
                    person?.role,
                    person?.gender,
                    e.sourceUrl,
                    ContactLevel.A,
                    e.kind,
                )

                else -> Contact(siren, e.email, null, null, null, e.sourceUrl, ContactLevel.B, e.kind)
            }
        }.toMutableList()

        if (found.none { it.level == ContactLevel.A || it.level == ContactLevel.B }) {
            if (settings.allowDeduced.first() && mxOk(domain)) {
                DEDUCED.forEach { local ->
                    found += Contact(
                        siren,
                        "$local@${domain.removePrefix(
                            "www.",
                        )}",
                        null, null, null, null, ContactLevel.C, ContactKind.DEDUCED_EMAIL,
                        note = "Adresse déduite, non publiée : le domaine reçoit bien des e-mails (MX).",
                    )
                }
            }
            excerpts.firstOrNull {
                it.category == ExcerptCategory.CONTACT.name ||
                    it.category == ExcerptCategory.CAREERS.name
            }?.let {
                found +=
                    Contact(
                        siren, null, null, null, null, it.url, ContactLevel.D, ContactKind.FORM,
                        note = "Formulaire ou page de contact du site.",
                    )
            }
        }
        // A published HR person without e-mail still gives a name for the salutation, never an address.
        if (found.none { it.name != null }) {
            people.firstOrNull()?.let { p ->
                found.indexOfFirst { it.kind == ContactKind.HR_EMAIL || it.kind == ContactKind.GENERIC_EMAIL }.takeIf {
                    it >=
                        0
                }?.let { i ->
                    found[i] = found[i].copy(name = p.name, role = p.role, gender = p.gender)
                }
            }
        }
        return found.ifEmpty { listOf(none(siren, "Aucune adresse publiée sur le site officiel.")) }
    }

    private suspend fun mxOk(domain: String): Boolean = try {
        dns.hasMx(domain.removePrefix("www."))
    } catch (_: IOException) {
        false
    } catch (_: kotlinx.serialization.SerializationException) {
        false
    }

    private fun none(siren: String, note: String) =
        Contact(siren, null, null, null, null, null, ContactLevel.D, ContactKind.NONE, note)

    private fun Contact.toEntity() = ContactEntity(
        siren = siren,
        email = email,
        name = name,
        role = role,
        gender = gender?.name,
        sourceUrl = sourceUrl,
        level = level.name,
        kind = kind.name,
        note = note,
        foundAt = clock(),
    )

    companion object {
        /** Spec 6.1 step 4, in this order. */
        val DEDUCED = listOf("recrutement", "rh", "jobs", "carrieres")

        fun ContactEntity.toModel() = Contact(
            siren = siren,
            email = email,
            name = name,
            role = role,
            gender = gender?.let { runCatching { Gender.valueOf(it) }.getOrNull() },
            sourceUrl = sourceUrl,
            level = runCatching { ContactLevel.valueOf(level) }.getOrDefault(ContactLevel.D),
            kind = runCatching { ContactKind.valueOf(kind) }.getOrDefault(ContactKind.NONE),
            note = note,
        )
    }
}
