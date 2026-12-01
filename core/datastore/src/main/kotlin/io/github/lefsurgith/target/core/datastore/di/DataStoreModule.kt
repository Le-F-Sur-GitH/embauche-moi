package io.github.lefsurgith.target.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.datastore.SecretStore
import io.github.lefsurgith.target.core.datastore.TinkSecretStore
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SecretsDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AiSettingsDataStore

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    private const val KEYSET_NAME = "target_secrets_keyset"
    private const val KEYSET_PREFS = "target_secrets_keyset_prefs"
    private const val MASTER_KEY_URI = "android-keystore://target_secrets_master"

    @Provides
    @Singleton
    @SecretsDataStore
    fun provideSecretsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("secrets") }

    @Provides
    @Singleton
    @AiSettingsDataStore
    fun provideAiSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("ai_settings") }

    @Provides
    @Singleton
    fun provideSecretStore(
        @ApplicationContext context: Context,
        @SecretsDataStore dataStore: DataStore<Preferences>,
    ): SecretStore = TinkSecretStore(dataStore, Dispatchers.IO) {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Provides
    @Singleton
    fun provideAiSettingsRepository(@AiSettingsDataStore dataStore: DataStore<Preferences>): AiSettingsRepository =
        AiSettingsRepository(dataStore)
}
