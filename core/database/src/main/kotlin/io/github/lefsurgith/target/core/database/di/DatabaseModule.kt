package io.github.lefsurgith.target.core.database.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.database.LazyOpenHelperFactory
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.crypto.DatabaseKeyFormat
import io.github.lefsurgith.target.core.database.crypto.DatabasePassphraseStore
import io.github.lefsurgith.target.core.database.crypto.KeystorePassphraseCipher
import io.github.lefsurgith.target.core.database.dao.AiCallLogDao
import io.github.lefsurgith.target.core.database.dao.CampaignDao
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import java.io.File
import javax.inject.Singleton
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun providePassphraseStore(@ApplicationContext context: Context): DatabasePassphraseStore = DatabasePassphraseStore(
        file = File(context.noBackupFilesDir, DatabasePassphraseStore.FILE_NAME),
        cipher = KeystorePassphraseCipher(),
    )

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        passphraseStore: DatabasePassphraseStore,
    ): TargetDatabase = Room.databaseBuilder(context, TargetDatabase::class.java, TargetDatabase.NAME)
        .openHelperFactory(
            LazyOpenHelperFactory {
                System.loadLibrary("sqlcipher")
                val format = DatabaseKeyFormat(
                    databaseFile = context.getDatabasePath(TargetDatabase.NAME),
                    marker = File(context.noBackupFilesDir, DatabaseKeyFormat.MARKER_NAME),
                )
                SupportOpenHelperFactory(format.keyFor(passphraseStore.getOrCreate()))
            },
        )
        .build()

    @Provides
    fun provideExclusionDao(database: TargetDatabase): ExclusionDao = database.exclusionDao()

    @Provides
    fun provideProfileDao(database: TargetDatabase): ProfileDao = database.profileDao()

    @Provides
    fun provideCvDao(database: TargetDatabase): CvDao = database.cvDao()

    @Provides
    fun provideAiCallLogDao(database: TargetDatabase): AiCallLogDao = database.aiCallLogDao()

    @Provides
    fun provideCampaignDao(database: TargetDatabase): CampaignDao = database.campaignDao()

    @Provides
    fun provideCompanyDao(database: TargetDatabase): CompanyDao = database.companyDao()

    @Provides
    fun provideMailDao(database: TargetDatabase): MailDao = database.mailDao()
}
