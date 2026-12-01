package io.github.lefsurgith.target.core.ai.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.ai.DefaultLlmProviderFactory
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import java.io.FileNotFoundException
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AiModule {

    @Binds
    abstract fun bindProviderFactory(impl: DefaultLlmProviderFactory): LlmProviderFactory

    companion object {
        @Provides
        @Singleton
        fun providePromptRepository(@ApplicationContext context: Context): PromptRepository = PromptRepository(
            readAsset = { path ->
                try {
                    context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
                } catch (_: FileNotFoundException) {
                    null
                }
            },
        )
    }
}
