package io.github.lefsurgith.target.core.data.letter

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.model.letter.DefaultBlacklist
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Forbidden phrases for letters (spec 2.4): the default list plus the user's own, one per line. */
@Singleton
class LetterSettingsRepository @Inject constructor(@ApplicationContext context: Context) {

    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("letter_settings") }

    val customBlacklist: Flow<List<String>> = store.data.map { prefs ->
        prefs[CUSTOM].orEmpty().lines().map(String::trim).filter(String::isNotEmpty)
    }

    val blacklist: Flow<List<String>> = customBlacklist.map { (DefaultBlacklist.PHRASES + it).distinct() }

    suspend fun setCustomBlacklist(lines: String) {
        store.edit {
            it[CUSTOM] =
                lines.lines().map(String::trim).filter(String::isNotEmpty).distinct().joinToString("\n")
        }
    }

    suspend fun current(): List<String> = blacklist.first()

    private companion object {
        val CUSTOM = stringPreferencesKey("custom_blacklist")
    }
}
