package io.github.lefsurgith.target.core.data.tracking

import android.telecom.Call
import android.telecom.CallScreeningService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.model.mail.PhoneNumbers
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

data class CallMatch(val siren: String, val title: String, val text: String)

/** Matches an incoming number against the numbers published by companies applied to (spec 7.9). */
@Singleton
class CallRecognizer @Inject constructor(
    private val mail: MailDao,
    private val companies: CompanyDao,
    private val settings: TrackingSettings,
) {
    /** Nothing about the call is stored; only a match produces a notification. */
    suspend fun recognize(rawNumber: String?): CallMatch? {
        if (!settings.current().callScreening) return null
        val number = PhoneNumbers.normalize(rawNumber) ?: return null
        val matches = mail.phoneMatches(number)
        val exact = matches.filter { it.number == number }
        val best = (exact.ifEmpty { matches }).maxByOrNull { it.appliedAt } ?: return null
        val name = companies.get(best.siren)?.legalName ?: return null
        val date = DATE.format(Instant.ofEpochMilli(best.appliedAt).atZone(SendSchedule.ZONE))
        return if (exact.isNotEmpty()) {
            CallMatch(best.siren, "Probablement $name", "Candidature du $date")
        } else {
            CallMatch(best.siren, "Possiblement $name (même standard)", "Candidature du $date")
        }
    }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH)
    }
}

/** Never blocks, rejects or silences a call: it only lets it through, then notifies on a match. */
class TargetCallScreeningService : CallScreeningService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun recognizer(): CallRecognizer

        fun notifier(): TrackingNotifier
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(details: Call.Details) {
        respondToCall(details, CallResponse.Builder().build())
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return
        val number = details.handle?.schemeSpecificPart
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        scope.launch {
            runCatching { deps.recognizer().recognize(number) }.getOrNull()?.let {
                deps.notifier().incomingCall(it.siren, it.title, it.text)
            }
        }
    }
}
