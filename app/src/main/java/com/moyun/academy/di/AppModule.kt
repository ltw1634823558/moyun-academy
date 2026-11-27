package com.moyun.academy.di

import android.content.Context
import com.moyun.academy.core.data.BalanceConfigHolder
import com.moyun.academy.core.data.BalanceConfigRepository
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.BattleEngine
import com.moyun.academy.core.domain.CodeJudge
import com.moyun.academy.core.domain.GachaEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.judge.WebViewCodeJudge
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 引擎依赖图：引擎为无状态单例。
 * P1 起会话态（名士/编队/货币/保底）全部由 Room + UseCase 承载，P0 的 GameSession 内存态已移除。
 * P2-6 起数值配置可外部覆盖：引擎按调用取值，重载配置无需重启。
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

    @Provides @Singleton
    fun provideBattleEngine(holder: BalanceConfigHolder): BattleEngine = BattleEngine { holder.current }

    @Provides @Singleton
    fun provideGachaEngine(holder: BalanceConfigHolder): GachaEngine = GachaEngine { holder.current }

    @Provides @Singleton
    fun provideSrsScheduler(): SrsScheduler = SrsScheduler()

    /** P21：书院养成（等级/体力/金币）纯计算引擎，与战斗/抽卡一样按调用取运行时数值。 */
    @Provides @Singleton
    fun provideAcademyEngine(holder: BalanceConfigHolder): AcademyEngine = AcademyEngine { holder.current }

    /** C10 代码判题（P4）：无状态，可复用；内部按次创建/销毁 WebView 沙箱。 */
    @Provides @Singleton
    fun provideCodeJudge(@ApplicationContext context: Context): CodeJudge =
        WebViewCodeJudge(context)
}
