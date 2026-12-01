package io.github.lefsurgith.target.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.ai.AiCallRecorder
import io.github.lefsurgith.target.core.data.repository.RoomAiCallRecorder

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    abstract fun bindAiCallRecorder(impl: RoomAiCallRecorder): AiCallRecorder
}
