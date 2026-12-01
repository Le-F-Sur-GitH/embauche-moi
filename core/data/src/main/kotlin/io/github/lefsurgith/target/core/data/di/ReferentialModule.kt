package io.github.lefsurgith.target.core.data.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
object ReferentialModule {
    @Provides
    @Singleton
    fun provideReferentialRepository(@ApplicationContext context: Context): ReferentialRepository =
        ReferentialRepository(
            readAsset = { path -> context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() } },
            ioDispatcher = Dispatchers.IO,
        )
}
