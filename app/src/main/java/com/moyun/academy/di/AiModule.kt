package com.moyun.academy.di

import com.moyun.academy.core.ai.AiProvider
import com.moyun.academy.core.ai.OpenAiCompatProvider
import com.moyun.academy.core.data.AiConfigRepository
import com.moyun.academy.core.data.AiConfigStore
import com.moyun.academy.core.usecase.AiGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** core-ai 依赖图（P2-7）。Provider 单例复用同一个 HttpClient，避免每次请求新建连接池。 */
@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    @Provides @Singleton
    fun provideAiProvider(): AiProvider = OpenAiCompatProvider()

    @Provides @Singleton
    fun provideAiGateway(repo: AiConfigRepository, provider: AiProvider): AiGateway =
        AiGateway(repo as AiConfigStore, provider)
}
