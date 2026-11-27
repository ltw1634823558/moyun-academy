package com.moyun.academy.di

import com.moyun.academy.core.data.importer.ContentImporter
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.domain.*
import com.moyun.academy.core.usecase.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import android.content.Context
import com.moyun.academy.core.data.BalanceConfigHolder
import com.moyun.academy.core.data.BattleStateStore
import com.moyun.academy.core.data.DomainQuestStore
import com.moyun.academy.core.data.TeamStore
import javax.inject.Singleton

/** P1 引擎与 UseCase 依赖图。 */
@Module
@InstallIn(SingletonComponent::class)
object UseCaseModule {

    @Provides @Singleton fun provideQuestionEngine(): QuestionEngine = QuestionEngine()
    @Provides @Singleton fun provideGrowthEngine(): GrowthEngine = GrowthEngine()
    @Provides @Singleton fun provideBattleStateStore(@ApplicationContext context: Context): BattleStateStore =
        BattleStateStore(context)
    @Provides @Singleton fun provideTeamStore(@ApplicationContext context: Context): TeamStore =
        TeamStore(context)
    @Provides @Singleton fun provideDomainQuestStore(@ApplicationContext context: Context): DomainQuestStore =
        DomainQuestStore(context)

    @Provides @Singleton fun provideStartBattle(
        l: LearningDao, s: ScholarDao, q: QuestionEngine, b: BattleEngine
    ) = StartBattleUseCase(l, s, q, b)

    @Provides @Singleton fun provideSubmitAnswer(b: BattleEngine) = SubmitAnswerUseCase(b)

    @Provides @Singleton fun provideSettleBattle(
        g: GameDao, l: LearningDao, s: SrsScheduler, a: AcademyProgressUseCase,
        sd: ScholarDao, ge: GrowthEngine, le: LeafEconomyUseCase, holder: BalanceConfigHolder
    ) = SettleBattleUseCase(g, l, s, a, sd, ge, le) { holder.current }

    /** P24：金叶子唯一写入入口（签到/胜利/里程碑共用一把锁，防重复发与丢更新）。 */
    @Provides @Singleton fun provideLeafEconomy(g: GameDao) = LeafEconomyUseCase(g)

    /** P21：书院状态唯一读写入口（等级/体力/金币，懒惰恢复 + 读改写串行化）。 */
    @Provides @Singleton fun provideAcademyProgress(
        g: GameDao, e: AcademyEngine
    ) = AcademyProgressUseCase(g, e)

    @Provides @Singleton fun provideLevelUpKp(l: LearningDao) = LevelUpKpUseCase(l)

    /**
     * P25：升级检定（知识点 L1~L5 / 名士星级）。
     * [LevelUpKpUseCase] 自 P1 起就是「有实现、有 DI、零调用」的死代码——本用例是它唯一的调用方。
     */
    @Provides @Singleton fun provideExam(
        l: LearningDao, s: ScholarDao, e: GrowthEngine,
        g: GrowScholarUseCase, lv: LevelUpKpUseCase
    ) = ExamUseCase(l, s, e, g, lv)

    @Provides @Singleton fun provideDraw(s: ScholarDao, g: GachaEngine) = DrawUseCase(s, g)

    @Provides @Singleton fun provideTeamEditor(s: ScholarDao) = TeamEditorUseCase(s)

    @Provides @Singleton fun provideGrowScholar(
        s: ScholarDao, g: GameDao, l: LearningDao, e: GrowthEngine, a: AcademyProgressUseCase
    ) = GrowScholarUseCase(s, g, l, e, a)

    /** P19：知识点传记读取（好感达标才返回正文；只读不写库）。 */
    @Provides @Singleton fun provideGetBiography(s: ScholarDao, l: LearningDao) =
        GetBiographyUseCase(s, l)

    @Provides @Singleton fun provideContentImporter(l: LearningDao) = ContentImporter(l)

    @Provides @Singleton fun provideBackup(
        @ApplicationContext context: Context, l: LearningDao, g: GameDao, s: ScholarDao,
        q: DomainQuestStore, a: AcademyProgressUseCase, d: DeckUseCase
    ) = BackupUseCase(context, l, g, s, q, a, d)

    @Provides @Singleton fun provideAchievementService(
        g: GameDao, l: LearningDao, s: ScholarDao, h: GetHabitUseCase
    ) = AchievementService(g, l, s, h)

    @Provides @Singleton fun provideDailyQuestService(g: GameDao) = DailyQuestService(g)

    @Provides @Singleton fun provideChallengeService(g: GameDao, l: LearningDao) = ChallengeService(g, l)

    @Provides @Singleton fun provideFeedBooks(
        s: ScholarDao, g: GameDao, e: com.moyun.academy.core.domain.GrowthEngine
    ) = FeedBooksUseCase(s, g, e)

    // ---- P2 AI（P2-8 / P2-10）----
    @Provides @Singleton fun provideGenerateQuestions(l: LearningDao, g: AiGateway) =
        GenerateQuestionsUseCase(l, g)

    @Provides @Singleton fun providePublishDrafts(l: LearningDao) = PublishDraftsUseCase(l)

    @Provides @Singleton fun provideReschedule(l: LearningDao) = RescheduleUseCase(l)

    @Provides @Singleton fun provideResetProgress(
        l: LearningDao, g: GameDao, s: ScholarDao, q: DailyQuestService, qs: DomainQuestStore,
        d: DeckUseCase
    ) = ResetProgressUseCase(l, g, s, q, qs, d)

    @Provides @Singleton fun provideJudgeAnswer(g: AiGateway) = JudgeAnswerUseCase(g)

    @Provides @Singleton fun provideExplainMistake(g: AiGateway) = ExplainMistakeUseCase(g)

    @Provides @Singleton fun provideBootstrap(
        @ApplicationContext context: Context,
        importer: ContentImporter,
        g: GameDao,
        s: ScholarDao,
        q: DailyQuestService,
        ch: ChallengeService,
        b: com.moyun.academy.core.data.BootstrapState,
        a: AcademyProgressUseCase
    ) = BootstrapUseCase(context, importer, g, s, q, ch, b, a)
}
