package com.moyun.academy.di

import android.content.Context
import com.moyun.academy.core.data.BalanceConfigHolder
import com.moyun.academy.core.data.BalanceConfigRepository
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

/**
 * 引擎依赖图：引擎为无状态单例（裁剪重构后）。
 *
 * 已移除：BattleEngine / GachaEngine / AcademyEngine（游戏层）。
 * 保留：SessionEngine（答题会话）、SrsScheduler、CodeJudge（C10 代码判题）。
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideBalanceConfigRepository(@ApplicationContext context: Context): BalanceConfigRepository =
        BalanceConfigRepository(context)

    @Provides @Singleton
    fun provideBalanceConfigHolder(repo: BalanceConfigRepository): BalanceConfigHolder =
        BalanceConfigHolder(repo)

    /** 答题会话引擎（替代原 BattleEngine）：纯函数，无状态。 */
    @Provides @Singleton
    fun provideSessionEngine(): SessionEngine = SessionEngine()

    @Provides @Singleton
    fun provideSrsScheduler(): SrsScheduler = SrsScheduler()

    /** C10 代码判题（P4）：无状态，可复用；内部按次创建/销毁 WebView 沙箱。 */
    @Provides @Singleton
    fun provideCodeJudge(@ApplicationContext context: Context): CodeJudge =
        WebViewCodeJudge(context)
}
