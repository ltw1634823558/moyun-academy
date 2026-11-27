package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.ItemCatalog
import com.moyun.academy.core.model.Rarity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * P31 消耗侧：喂经验书升级（只加属性不碰 mastery）+ 突破扣真玉樱（银/金分层、不扣花诏令）。
 */
class ItemConsumeTest {

    // ---------- 伪 DAO（只背书用到的方法）----------

    private class FakeGameDao : GameDao {
        val items = mutableMapOf<String, PlayerItemEntity>()
        var currencyRow: CurrencyEntity? = CurrencyEntity(token = 300)
        override suspend fun itemsOnce(): List<PlayerItemEntity> = items.values.toList()
        override suspend fun item(itemId: String): PlayerItemEntity? = items[itemId]
        override suspend fun upsertItems(rows: List<PlayerItemEntity>) { rows.forEach { items[it.itemId] = it } }
        override suspend fun clearItems(): Int { val n = items.size; items.clear(); return n }
        override suspend fun currency(userId: String): CurrencyEntity? = currencyRow
        override suspend fun upsertCurrency(currency: CurrencyEntity) { currencyRow = currency }
        override suspend fun upsertBattleLog(log: BattleLogEntity) = Unit
        override suspend fun upsertAnswers(answers: List<BattleAnswerEntity>) = Unit
        override suspend fun upsertTeamMembers(members: List<TeamMemberEntity>) = Unit
        override fun observeBattleLogs(): Flow<List<BattleLogEntity>> = flowOf(emptyList())
        override suspend fun observeBattleLogsOnce(): List<BattleLogEntity> = emptyList()
        override suspend fun recentBattles(limit: Int): List<BattleLogEntity> = emptyList()
        override suspend fun answersOf(battleId: String): List<BattleAnswerEntity> = emptyList()
        override suspend fun answersSince(from: Long): List<BattleAnswerEntity> = emptyList()
        override suspend fun playerState(userId: String): PlayerStateEntity? = null
        override suspend fun upsertPlayerState(state: PlayerStateEntity) = Unit
        override suspend fun totalExpGained(): Int = 0
        override suspend fun totalGoldEarned(): Int = 0
        override suspend fun addLeaf(delta: Int, userId: String): Int = 0
        override suspend fun setLastCheckinDay(day: Long, userId: String): Int = 0
        override suspend fun userProfile(userId: String): UserProfileEntity? = null
        override suspend fun upsertUserProfile(profile: UserProfileEntity) = Unit
        override fun observeAchievements(): Flow<List<AchievementEntity>> = flowOf(emptyList())
        override suspend fun achievementsOnce(): List<AchievementEntity> = emptyList()
        override suspend fun upsertAchievements(items: List<AchievementEntity>) = Unit
        override suspend fun questsOf(date: Long): List<DailyQuestEntity> = emptyList()
        override suspend fun upsertQuests(quests: List<DailyQuestEntity>) = Unit
        override suspend fun challengesOf(periodKey: String): List<ChallengeEntity> = emptyList()
        override suspend fun challenge(id: String): ChallengeEntity? = null
        override suspend fun challengesOnce(): List<ChallengeEntity> = emptyList()
        override suspend fun upsertChallenges(rows: List<ChallengeEntity>) = Unit
        override suspend fun aiConfig(): AiModelConfigEntity? = null
        override suspend fun upsertAiConfig(config: AiModelConfigEntity) = Unit
        override suspend fun clearBattleAnswers(): Int = 0
        override suspend fun clearBattleLogs(): Int = 0
        override suspend fun clearAchievements(): Int = 0
        override suspend fun clearQuests(): Int = 0
        override suspend fun clearChallenges(): Int = 0
    }

    private class FakeScholarDao : ScholarDao {
        val progressMap = mutableMapOf<String, ScholarProgressEntity>()
        val scholars = mutableMapOf<String, ScholarEntity>()
        override suspend fun upsertScholars(scholars: List<ScholarEntity>) { scholars.forEach { this.scholars[it.scholarId] = it } }
        override suspend fun upsertScholarKps(links: List<ScholarKpEntity>) = Unit
        override suspend fun upsertProgress(progress: List<ScholarProgressEntity>) { progress.forEach { progressMap[it.scholarId] = it } }
        override suspend fun upsertProgressOne(progress: ScholarProgressEntity) { progressMap[progress.scholarId] = progress }
        override suspend fun upsertPools(pools: List<GachaPoolEntity>) = Unit
        override suspend fun upsertPoolScholars(links: List<PoolScholarEntity>) = Unit
        override suspend fun deleteAllPoolScholars(): Int = 0
        override fun observeScholars(): Flow<List<ScholarEntity>> = flowOf(emptyList())
        override suspend fun allScholarsOnce(): List<ScholarEntity> = scholars.values.toList()
        override suspend fun scholar(id: String): ScholarEntity? = scholars[id]
        override fun observeProgress(): Flow<List<ScholarProgressEntity>> = flowOf(emptyList())
        override suspend fun observeProgressOnce(): List<ScholarProgressEntity> = progressMap.values.toList()
        override suspend fun ownedProgressOnce(): List<ScholarProgressEntity> = progressMap.values.filter { it.owned }
        override suspend fun progress(id: String): ScholarProgressEntity? = progressMap[id]
        override suspend fun scholarKpIds(scholarId: String): List<String> = emptyList()
        override fun observePools(): Flow<List<GachaPoolEntity>> = flowOf(emptyList())
        override suspend fun observePoolsOnce(): List<GachaPoolEntity> = emptyList()
        override suspend fun pool(id: String): GachaPoolEntity? = null
        override suspend fun poolMembers(poolId: String): List<PoolScholarEntity> = emptyList()
        override suspend fun currency(userId: String): CurrencyEntity? = null
        override suspend fun upsertCurrency(currency: CurrencyEntity) = Unit
        override suspend fun pity(poolId: String): PityCounterEntity? = null
        override suspend fun allPityOnce(): List<PityCounterEntity> = emptyList()
        override suspend fun upsertPity(pity: PityCounterEntity) = Unit
        override suspend fun insertDrawRecord(record: DrawRecordEntity) = Unit
        override suspend fun recentDraws(poolId: String, limit: Int): List<DrawRecordEntity> = emptyList()
        override suspend fun drawCount(): Int = 0
        override suspend fun resetScholarGrowth(): Int = 0
        override suspend fun clearPity(): Int = 0
    }

    private class StubLearningDao : LearningDao {
        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>, pkg: ContentPackageEntity
        ) = Unit
        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>,
            supplementCards: List<CardEntity>, supplementStates: List<SrsStateEntity>,
            pkg: ContentPackageEntity
        ) = Unit
        override suspend fun contentPackage(id: String): ContentPackageEntity? = null
        override suspend fun upsertKps(kps: List<KnowledgePointEntity>) = Unit
        override suspend fun upsertPrereqs(prereqs: List<KpPrereqEntity>) = Unit
        override suspend fun upsertCards(cards: List<CardEntity>) = Unit
        override suspend fun upsertSrsStates(states: List<SrsStateEntity>) = Unit
        override suspend fun allKps(): List<KnowledgePointEntity> = emptyList()
        override suspend fun kpsByDomain(prefix: String): List<KnowledgePointEntity> = emptyList()
        override suspend fun kp(id: String): KnowledgePointEntity? = null
        override suspend fun prereqsOf(kpId: String): List<String> = emptyList()
        override suspend fun cardsByKp(kpId: String): List<CardEntity> = emptyList()
        override suspend fun cardsInKps(kpIds: List<String>): List<CardEntity> = emptyList()
        override suspend fun allCards(): List<CardEntity> = emptyList()
        override suspend fun card(id: String): CardEntity? = null
        override suspend fun srs(cardId: String): SrsStateEntity? = null
        override suspend fun publishedQuestions(): List<String> = emptyList()
        override suspend fun drafts(): List<CardEntity> = emptyList()
        override suspend fun draftCount(): Int = 0
        override suspend fun publishDrafts(): Int = 0
        override suspend fun setDraftStatus(cardId: String, status: Int): Int = 0
        override suspend fun resetKpProgress(): Int = 0
        override suspend fun markLeafMilestone(kpId: String): Int = 0
        override suspend fun resetSrs(): Int = 0
        override suspend fun allSrs(): List<SrsStateEntity> = emptyList()
        override suspend fun upsertSrs(state: SrsStateEntity) = Unit
        override suspend fun getDueCards(now: Long, limit: Int): List<CardEntity> = emptyList()
        override suspend fun dueCount(now: Long): Int = 0
        override fun observeDueCount(now: Long): Flow<Int> = flowOf(0)
        override suspend fun allContentPackages(): List<ContentPackageEntity> = emptyList()
        override fun observeContentPackages(): Flow<List<ContentPackageEntity>> = flowOf(emptyList())
        override suspend fun nemesisCards(): List<CardEntity> = emptyList()
        override suspend fun cardsByType(type: Int): List<CardEntity> = emptyList()
        override suspend fun updateKpProgress(kpId: String, mastery: Float, level: Int) = Unit
        override suspend fun masteredKps(threshold: Float): List<KnowledgePointEntity> = emptyList()
        override suspend fun recentCorrectByKp(kpId: String, limit: Int): List<Boolean> = emptyList()
        override suspend fun recentAnswersWithKp(limit: Int): List<KpAnswerRow> = emptyList()
        override suspend fun publishedCardKinds(): List<KpCardKind> = emptyList()
        override suspend fun insertContentPackage(pkg: ContentPackageEntity) = Unit
    }

    private fun scholarEntity(id: String, rarity: Rarity) = ScholarEntity(
        scholarId = id, name = id, archetype = 0,
        rarity = com.moyun.academy.core.data.rarityToInt(rarity),
        mainDomain = "D3", subDomain = "", skillType = 0, baseHp = 100, baseAtk = 50,
        baseDef = 10, skillId = ""
    )

    // ---------- 喂经验书 ----------

    @Test
    fun `喂书加经验达阈值自动升级且不动掌握度`() = runBlocking {
        val game = FakeGameDao()
        val scholars = FakeScholarDao()
        scholars.progressMap["s1"] = ScholarProgressEntity(scholarId = "s1", owned = true, level = 1, exp = 0)
        game.items[ItemCatalog.EXP_S] = PlayerItemEntity(ItemCatalog.EXP_S, 2)
        val feed = FeedBooksUseCase(scholars, game, GrowthEngine())

        // 礼记 +600：Lv.1→2 需 50，600 能连升多级（曲线 50/100/150…封顶 20 级）
        val r = feed.feed("s1", ItemCatalog.EXP_S, 1).getOrThrow()
        assertThat(r.expGained).isEqualTo(600)
        assertThat(r.levelsGained).isGreaterThan(1)
        assertThat(r.bookRemaining).isEqualTo(1)
        // 升级只动 level/exp——mastery 本就不在 ScholarProgress 里，starLevel 不动
        val p = scholars.progressMap["s1"]!!
        assertThat(p.level).isEqualTo(r.growth!!.level)
        assertThat(p.starLevel).isEqualTo(1)
    }

    @Test
    fun `道具不足或非经验书直接失败`() = runBlocking {
        val game = FakeGameDao()
        val scholars = FakeScholarDao()
        scholars.progressMap["s1"] = ScholarProgressEntity(scholarId = "s1", owned = true)
        game.items[ItemCatalog.EXP_S] = PlayerItemEntity(ItemCatalog.EXP_S, 1)
        val feed = FeedBooksUseCase(scholars, game, GrowthEngine())

        assertThat(feed.feed("s1", ItemCatalog.EXP_S, 2).isFailure).isTrue()
        assertThat(feed.feed("s1", ItemCatalog.JADE_S, 1).isFailure).isTrue() // 玉樱不是书
        assertThat(feed.feed("ghost", ItemCatalog.EXP_S, 1).isFailure).isTrue()
        // 失败不扣书
        assertThat(game.items[ItemCatalog.EXP_S]!!.count).isEqualTo(1)
    }

    // ---------- 突破扣真玉樱 ----------

    @Test
    fun `突破扣银纹玉樱不动花诏令`() = runBlocking {
        val game = FakeGameDao()
        val scholars = FakeScholarDao()
        scholars.scholars["s1"] = scholarEntity("s1", Rarity.SSR)
        scholars.progressMap["s1"] = ScholarProgressEntity(
            scholarId = "s1", owned = true, breakthrough = 0, fragments = 30
        )
        game.items[ItemCatalog.JADE_S] = PlayerItemEntity(ItemCatalog.JADE_S, 1)
        val grow = GrowScholarUseCase(
            scholars, game, StubLearningDao(), GrowthEngine(),
            AcademyProgressUseCase(game, AcademyEngine())
        )

        val r = grow.breakthrough("s1")
        assertThat(r).isInstanceOf(GrowScholarUseCase.Result.Ok::class.java)
        // 银纹 -1（梯度 1+0），花诏令一分不动
        assertThat(game.items[ItemCatalog.JADE_S]!!.count).isEqualTo(0)
        assertThat(game.currencyRow!!.token).isEqualTo(300)
        assertThat(scholars.progressMap["s1"]!!.breakthrough).isEqualTo(1)
    }

    @Test
    fun `UR 突破只认金纹银纹不够不放行`() = runBlocking {
        val game = FakeGameDao()
        val scholars = FakeScholarDao()
        scholars.scholars["turing"] = scholarEntity("turing", Rarity.UR)
        scholars.progressMap["turing"] = ScholarProgressEntity(
            scholarId = "turing", owned = true, breakthrough = 1, fragments = 50
        )
        // 只给银纹（+1 突破需 2 个金纹）
        game.items[ItemCatalog.JADE_S] = PlayerItemEntity(ItemCatalog.JADE_S, 5)
        val grow = GrowScholarUseCase(
            scholars, game, StubLearningDao(), GrowthEngine(),
            AcademyProgressUseCase(game, AcademyEngine())
        )

        val fail = grow.breakthrough("turing")
        assertThat(fail).isInstanceOf(GrowScholarUseCase.Result.Fail::class.java)
        assertThat((fail as GrowScholarUseCase.Result.Fail).reason).contains("金纹玉樱")

        // 补足金纹 2 个 → 成功且扣金纹
        game.items[ItemCatalog.JADE_L] = PlayerItemEntity(ItemCatalog.JADE_L, 2)
        assertThat(grow.breakthrough("turing")).isInstanceOf(GrowScholarUseCase.Result.Ok::class.java)
        assertThat(game.items[ItemCatalog.JADE_L]!!.count).isEqualTo(0)
        // 银纹没被误扣
        assertThat(game.items[ItemCatalog.JADE_S]!!.count).isEqualTo(5)
        // 突破梯度：+1 → +2
        assertThat(scholars.progressMap["turing"]!!.breakthrough).isEqualTo(2)
    }

    @Test
    fun `碎片不足提示碎片且不动玉樱`() = runBlocking {
        val game = FakeGameDao()
        val scholars = FakeScholarDao()
        scholars.scholars["s1"] = scholarEntity("s1", Rarity.SR)
        scholars.progressMap["s1"] = ScholarProgressEntity(
            scholarId = "s1", owned = true, breakthrough = 0, fragments = 5
        )
        game.items[ItemCatalog.JADE_S] = PlayerItemEntity(ItemCatalog.JADE_S, 3)
        val grow = GrowScholarUseCase(
            scholars, game, StubLearningDao(), GrowthEngine(),
            AcademyProgressUseCase(game, AcademyEngine())
        )
        val fail = grow.breakthrough("s1")
        assertThat((fail as GrowScholarUseCase.Result.Fail).reason).contains("碎片不足")
        assertThat(game.items[ItemCatalog.JADE_S]!!.count).isEqualTo(3)
    }
}
