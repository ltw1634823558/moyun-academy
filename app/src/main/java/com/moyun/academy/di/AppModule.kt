package com.moyun.academy.di

import android.content.Context
import com.moyun.academy.core.domain.CodeJudge
import com.moyun.academy.core.domain.SessionEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.judge.WebViewCodeJudge
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideSessionEngine(): SessionEngine = SessionEngine()

    @Provides @Singleton
    fun provideSrsScheduler(): SrsScheduler = SrsScheduler()

    /** C10 代码判题（P4）：无状态，可复用；内部按次创建/销毁 WebView 沙箱。 */
    @Provides @Singleton
    fun provideCodeJudge(@ApplicationContext context: Context): CodeJudge =
        WebViewCodeJudge(context)
}
