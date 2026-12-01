package io.github.lefsurgith.target.core.data.tracking

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class TrackingPrefs(
    /** Spec 7.3: one follow-up, can be turned off. */
    val followUpEnabled: Boolean = true,
    val followUpWorkdays: Int = 10,
    /** Spec 7.5: IMAP polling every 30 minutes, adjustable. */
    val pollMinutes: Int = 30,
    /** Spec 7.9: incoming call recognition, off until the user enables it. */
    val callScreening: Boolean = false,
)

@Singleton
class TrackingSettings @Inject constructor(@ApplicationContext context: Context) {
    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("tracking_settings") }

    val prefs: Flow<TrackingPrefs> = store.data.map {
        TrackingPrefs(
            followUpEnabled = it[FOLLOW_UP] ?: true,
            followUpWorkdays = it[FOLLOW_UP_DAYS] ?: 10,
            pollMinutes = it[POLL] ?: 30,
            callScreening = it[CALLS] ?: false,
        )
    }

    suspend fun current() = prefs.first()

    suspend fun setFollowUp(enabled: Boolean, workdays: Int) {
        store.edit {
            it[FOLLOW_UP] = enabled
            it[FOLLOW_UP_DAYS] = workdays.coerceIn(MIN_DAYS, MAX_DAYS)
        }
    }

    suspend fun setPollMinutes(minutes: Int) {
        store.edit { it[POLL] = minutes.coerceIn(MIN_POLL, MAX_POLL) }
    }

    suspend fun setCallScreening(enabled: Boolean) {
        store.edit { it[CALLS] = enabled }
    }

    companion object {
        const val MIN_DAYS = 5
        const val MAX_DAYS = 20

        /** WorkManager's minimum period. */
        const val MIN_POLL = 15
        const val MAX_POLL = 240
        private val FOLLOW_UP = booleanPreferencesKey("follow_up")
        private val FOLLOW_UP_DAYS = intPreferencesKey("follow_up_days")
        private val POLL = intPreferencesKey("poll_minutes")
        private val CALLS = booleanPreferencesKey("call_screening")
    }
}
