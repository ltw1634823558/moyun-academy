package com.moyun.academy.di

import android.content.Context
import com.moyun.academy.core.data.BootstrapState
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.SessionStore
import com.moyun.academy.core.data.importer.ContentImporter
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.dao.DeckDao
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.domain.SessionEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.BootstrapUseCase
import com.moyun.academy.core.usecase.DeckUseCase
import com.moyun.academy.core.usecase.GetDiagnosisUseCase
import com.moyun.academy.core.usecase.GetForecastUseCase
import com.moyun.academy.core.usecase.GetHabitUseCase
import com.moyun.academy.core.usecase.GetLearningCurveUseCase
import com.moyun.academy.core.usecase.RescheduleUseCase
import com.moyun.academy.core.usecase.ResetProgressUseCase
import com.moyun.academy.core.usecase.SettleSessionUseCase
import com.moyun.academy.core.usecase.WrongBookUseCase
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.core.usecase.SubmitAnswerUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 引擎与 UseCase 依赖图（裁剪重构后：只保留学习闭环）。 */
@Module
@InstallIn(SingletonComponent::class)
object UseCaseModule {

    @Provides @Singleton fun provideQuestionEngine(): QuestionEngine = QuestionEngine()

    @Provides @Singleton fun provideSessionStore(@ApplicationContext context: Context, db: MoyunDatabase): SessionStore =
        SessionStore(context, db)

    @Provides @Singleton fun provideStartSession(
        l: LearningDao, g: GameDao, q: QuestionEngine, e: SessionEngine
    ) = StartSessionUseCase(l, g, q, e)

    @Provides @Singleton fun provideSubmitAnswer(e: SessionEngine) = SubmitAnswerUseCase(e)

    @Provides @Singleton fun provideSettleSession(
        g: GameDao, l: LearningDao, s: SrsScheduler, db: MoyunDatabase
    ) = SettleSessionUseCase(g, l, s, db)

    @Provides @Singleton fun provideContentImporter(l: LearningDao) = ContentImporter(l)

    @Provides @Singleton fun provideBackup(
        @ApplicationContext context: Context, l: LearningDao, g: GameDao, d: DeckUseCase, db: MoyunDatabase
    ) = BackupUseCase(context, l, g, d, db)

    @Provides @Singleton fun provideReschedule(l: LearningDao) = RescheduleUseCase(l)

    @Provides @Singleton fun provideResetProgress(l: LearningDao, g: GameDao, d: DeckUseCase, db: MoyunDatabase) =
        ResetProgressUseCase(l, g, d, db)

    @Provides @Singleton fun provideBootstrap(
        @ApplicationContext context: Context,
        importer: ContentImporter,
        b: BootstrapState, refresh: com.moyun.academy.core.data.DataRefreshSignal
    ) = BootstrapUseCase(context, importer, b, refresh)

    /** G2 学习诊断（真实逐题正确率）。 */
    @Provides @Singleton fun provideGetDiagnosis(g: GameDao, l: LearningDao) =
        GetDiagnosisUseCase(g, l)

    /** G5 复习负荷预测（未来 7 日到期曲线）。 */
    @Provides @Singleton fun provideGetForecast(l: LearningDao) = GetForecastUseCase(l)

    /** G3 研习台账（打卡热力图与连续天数）。 */
    @Provides @Singleton fun provideGetHabit(g: GameDao) = GetHabitUseCase(g)

    /** G4 学习曲线（近 8 周按周正确率）。 */
    @Provides @Singleton fun provideGetLearningCurve(g: GameDao) = GetLearningCurveUseCase(g)

    @Provides @Singleton fun provideDeckUseCase(
        d: DeckDao, l: LearningDao, p: PracticeConfigStore
    ) = DeckUseCase(d, l, p)

    /** 错题本手动加入/移出（v10）。 */
    @Provides @Singleton fun provideWrongBook(l: LearningDao, r: DataRefreshSignal) =
        WrongBookUseCase(l, r)
}
