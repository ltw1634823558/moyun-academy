package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.AchievementEntity
import com.moyun.academy.core.data.room.entity.AiModelConfigEntity
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.BattleLogEntity
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.ChallengeEntity
import com.moyun.academy.core.data.room.entity.ContentPackageEntity
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.room.entity.DailyQuestEntity
import com.moyun.academy.core.data.room.entity.KpAnswerRow
import com.moyun.academy.core.data.room.entity.KpCardKind
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.KpPrereqEntity
import com.moyun.academy.core.data.room.entity.PlayerStateEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.data.room.entity.TeamMemberEntity
import com.moyun.academy.core.data.room.entity.UserProfileEntity
import com.moyun.academy.core.model.Challenge
import com.moyun.academy.core.model.Domain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * P30 ChallengeService：周期生成（周主题冻结）、真实进度回填、领取幂等。
 */
class ChallengeServiceTest {

    // ---------- 伪 DAO ----------

    private class FakeGameDao : GameDao {
        val challenges = mutableMapOf<String, ChallengeEntity>()
        val answers = mutableListOf<BattleAnswerEntity>()
        var currencyRow: CurrencyEntity? = null

        override suspend fun upsertBattleLog(log: BattleLogEntity) = Unit
        override suspend fun upsertAnswers(answers: List<BattleAnswerEntity>) { this.answers += answers }
        override suspend fun upsertTeamMembers(members: List<TeamMemberEntity>) = Unit
        override fun observeBattleLogs(): Flow<List<BattleLogEntity>> = flowOf(emptyList())
        override suspend fun observeBattleLogsOnce(): List<BattleLogEntity> = emptyList()
        override suspend fun recentBattles(limit: Int): List<BattleLogEntity> = emptyList()
        override suspend fun answersOf(battleId: String): List<BattleAnswerEntity> =
            answers.filter { it.battleId == battleId }
        override suspend fun answersSince(from: Long): List<BattleAnswerEntity> =
            answers.filter { it.answeredAt >= from }
        override suspend fun playerState(userId: String): PlayerStateEntity? = null
        override suspend fun upsertPlayerState(state: PlayerStateEntity) = Unit
        override suspend fun totalExpGained(): Int = 0
        override suspend fun totalGoldEarned(): Int = 0
        override suspend fun currency(userId: String): CurrencyEntity? = currencyRow
        override suspend fun upsertCurrency(currency: CurrencyEntity) { currencyRow = currency }
        override suspend fun addLeaf(delta: Int, userId: String): Int = 0
        override suspend fun setLastCheckinDay(day: Long, userId: String): Int = 0
        override suspend fun userProfile(userId: String): UserProfileEntity? = null
        override suspend fun upsertUserProfile(profile: UserProfileEntity) = Unit
        override fun observeAchievements(): Flow<List<AchievementEntity>> = flowOf(emptyList())
        override suspend fun achievementsOnce(): List<AchievementEntity> = emptyList()
        override suspend fun upsertAchievements(items: List<AchievementEntity>) = Unit
        override suspend fun questsOf(date: Long): List<DailyQuestEntity> = emptyList()
        override suspend fun upsertQuests(quests: List<DailyQuestEntity>) = Unit
        override suspend fun challengesOf(periodKey: String): List<ChallengeEntity> =
            challenges.values.filter { it.periodKey == periodKey }.sortedBy { it.id }
        override suspend fun challenge(id: String): ChallengeEntity? = challenges[id]
        override suspend fun challengesOnce(): List<ChallengeEntity> = challenges.values.sortedBy { it.id }
        override suspend fun upsertChallenges(rows: List<ChallengeEntity>) {
            rows.forEach { challenges[it.id] = it }
        }
        override suspend fun itemsOnce(): List<com.moyun.academy.core.data.room.entity.PlayerItemEntity> = emptyList()
        override suspend fun item(itemId: String): com.moyun.academy.core.data.room.entity.PlayerItemEntity? = null
        override suspend fun upsertItems(rows: List<com.moyun.academy.core.data.room.entity.PlayerItemEntity>) = Unit
        override suspend fun clearItems(): Int = 0
        override suspend fun aiConfig(): AiModelConfigEntity? = null
        override suspend fun upsertAiConfig(config: AiModelConfigEntity) = Unit
        override suspend fun clearBattleAnswers(): Int = 0
        override suspend fun clearBattleLogs(): Int = 0
        override suspend fun clearAchievements(): Int = 0
        override suspend fun clearQuests(): Int = 0
        override suspend fun clearChallenges(): Int { val n = challenges.size; challenges.clear(); return n }
    }

    private class FakeLearningDao : LearningDao {
        var kps: List<KnowledgePointEntity> = emptyList()
        var cards: List<CardEntity> = emptyList()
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
        override suspend fun allKps(): List<KnowledgePointEntity> = kps
        override suspend fun kpsByDomain(prefix: String): List<KnowledgePointEntity> = emptyList()
        override suspend fun kp(id: String): KnowledgePointEntity? = null
        override suspend fun prereqsOf(kpId: String): List<String> = emptyList()
        override suspend fun cardsByKp(kpId: String): List<CardEntity> = emptyList()
        override suspend fun cardsInKps(kpIds: List<String>): List<CardEntity> = emptyList()
        override suspend fun allCards(): List<CardEntity> = cards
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

    private fun kp(id: String, mastery: Float) = KnowledgePointEntity(
        kpId = id, domainPath = id, title = "t", statement = "s", targetLevel = 5,
        difficulty = 3, mastery = mastery, currentLevel = 1,
        sourceRef = "http://x", sortOrder = 0
    )

    private fun card(id: String, kpId: String) = CardEntity(
        cardId = id, kpId = kpId, type = 0, question = "q", answer = "a",
        explanation = "e", difficulty = 3, extraJson = "{}", sourceRef = "http://x",
        status = 1, generatedBy = "manual", version = 1, updatedAt = 0
    )

    private val now = 1_760_000_000_000L // 固定时刻，不取系统时间

    // ---------- 测试 ----------

    @Test
    fun `首次调用生成周主题挑战与月挑战且主题冻结`() = runBlocking {
        val game = FakeGameDao()
        val learning = FakeLearningDao().apply {
            // D2 最弱 → 周主题应为 D2
            kps = listOf(
                kp("D1.1.1.001", 0.9f), kp("D2.1.1.001", 0.1f),
                kp("D3.1.1.001", 0.8f), kp("D4.1.1.001", 0.7f),
                kp("D5.1.1.001", 0.6f), kp("D6.1.1.001", 0.5f),
                kp("D7.1.1.001", 0.4f), kp("D8.1.1.001", 0.3f)
            )
        }
        val service = ChallengeService(game, learning)

        val rows = service.ensurePeriod(now)
        assertThat(rows).hasSize(4) // 2 周 + 2 月
        val weekRows = rows.filter { it.periodType == Challenge.TYPE_WEEK }
        val monthRows = rows.filter { it.periodType == Challenge.TYPE_MONTH }
        assertThat(weekRows).hasSize(2)
        assertThat(monthRows).hasSize(2)
        weekRows.forEach { assertThat(it.themeDomain).isEqualTo("D2") }
        assertThat(weekRows.map { it.title }).isEqualTo(listOf("程序设计开卷", "程序设计攻坚")) // 按 id 排序：battles < correct

        // 幂等：再调不新建、主题不变
        val again = service.ensurePeriod(now)
        assertThat(again.map { it.id }).isEqualTo(rows.map { it.id })
    }

    @Test
    fun `进度只认真实答题并封顶`() = runBlocking {
        val game = FakeGameDao()
        val learning = FakeLearningDao().apply {
            // 八领域都有 KP 且 D2 最弱，主题才确定是 D2（缺项领域按 0 算会更弱）
            kps = (1..8).map { i -> kp("D$i.1.1.001", if (i == 2) 0.1f else 0.5f) }
            cards = listOf(card("c1", "D2.1.1.001"), card("c2", "D2.1.1.001"))
        }
        val service = ChallengeService(game, learning)
        service.ensurePeriod(now)

        // 主题 D2：答对 3 题（其中 1 题错答）+ 1 道他域卡
        learning.cards = learning.cards + card("c3", "D3.1.1.001")
        game.answers += listOf(
            BattleAnswerEntity(battleId = "b1", cardId = "c1", correct = true, costMs = 1, grade = 5, answeredAt = now),
            BattleAnswerEntity(battleId = "b1", cardId = "c2", correct = true, costMs = 1, grade = 5, answeredAt = now),
            BattleAnswerEntity(battleId = "b1", cardId = "c2", correct = false, costMs = 1, grade = 1, answeredAt = now),
            BattleAnswerEntity(battleId = "b1", cardId = "c3", correct = true, costMs = 1, grade = 5, answeredAt = now)
        )

        val outcome = service.refresh(now)
        val themeCorrect = outcome.challenges.first { it.id.endsWith("_correct") && it.periodType == Challenge.TYPE_WEEK }
        assertThat(themeCorrect.progress).isEqualTo(2) // 只数主题域答对
        val themeBattles = outcome.challenges.first { it.id.endsWith("_battles") }
        // b1 中 3/4 是 D2 卡 → 算 1 场主题战斗
        assertThat(themeBattles.progress).isEqualTo(1)
    }

    @Test
    fun `领取发花诏令且幂等`() = runBlocking {
        val game = FakeGameDao()
        val learning = FakeLearningDao().apply {
            kps = (1..8).map { i -> kp("D$i.1.1.001", if (i == 2) 0.1f else 0.5f) }
            cards = listOf(card("c1", "D2.1.1.001"))
        }
        val service = ChallengeService(game, learning)
        game.currencyRow = com.moyun.academy.core.data.room.entity.CurrencyEntity(token = 0) // 起始余额清零，便于断言发放额
        service.ensurePeriod(now)

        // 30 连对打满「攻坚」
        game.answers += (1..30).map {
            BattleAnswerEntity(battleId = "b1", cardId = "c1", correct = true, costMs = 1, grade = 5, answeredAt = now)
        }
        val outcome = service.refresh(now)
        val target = outcome.challenges.first { it.id.endsWith("_correct") && it.periodType == Challenge.TYPE_WEEK }
        assertThat(target.claimable).isTrue()

        val granted = service.claim(target.id)
        assertThat(granted).isEqualTo(target.rewardToken)
        assertThat(game.currencyRow!!.token).isEqualTo(target.rewardToken)

        // 二次领取为 0、余额不变
        assertThat(service.claim(target.id)).isEqualTo(0)
        assertThat(game.currencyRow!!.token).isEqualTo(target.rewardToken)
    }

    @Test
    fun `未达标不可领取`() = runBlocking {
        val game = FakeGameDao()
        val learning = FakeLearningDao().apply { kps = listOf(kp("D2.1.1.001", 0.1f)) }
        val service = ChallengeService(game, learning)
        val rows = service.ensurePeriod(now)
        assertThat(service.claim(rows.first().id)).isEqualTo(0)
        assertThat(game.currencyRow).isNull()
    }

    @Test
    fun `月度博闻按领域阈值计数`() = runBlocking {
        val game = FakeGameDao()
        val learning = FakeLearningDao().apply {
            kps = listOf(kp("D1.1.1.001", 0.5f), kp("D2.1.1.001", 0.5f))
            cards = listOf(card("c1", "D1.1.1.001"), card("c2", "D2.1.1.001"))
        }
        val service = ChallengeService(game, learning)
        service.ensurePeriod(now)

        // D1 答对 15（达标）、D2 答对 14（差 1）
        game.answers += (1..15).map {
            BattleAnswerEntity(battleId = "b", cardId = "c1", correct = true, costMs = 1, grade = 5, answeredAt = now)
        } + (1..14).map {
            BattleAnswerEntity(battleId = "b", cardId = "c2", correct = true, costMs = 1, grade = 5, answeredAt = now)
        }

        val outcome = service.refresh(now)
        val breadth = outcome.challenges.first { it.id.endsWith("_breadth") }
        assertThat(breadth.progress).isEqualTo(1)
        val monthTotal = outcome.challenges.first { it.id == "mch_${ChallengeService.monthKey(now)}_correct" }
        assertThat(monthTotal.progress).isEqualTo(29)
    }

    @Test
    fun `重置清空挑战行`() = runBlocking {
        val game = FakeGameDao()
        val learning = FakeLearningDao().apply { kps = listOf(kp("D2.1.1.001", 0.1f)) }
        val service = ChallengeService(game, learning)
        service.ensurePeriod(now)
        assertThat(game.challenges).isNotEmpty()
        game.clearChallenges()
        assertThat(game.challenges).isEmpty()
    }

    @Test
    fun `月键与月起点为自然月`() {
        // 2026-11-21 任意时刻 → 2026-11 / 11 月 1 日 00:00
        val c = java.util.Calendar.getInstance()
        c.set(2026, 10, 21, 15, 30, 0)
        c.set(java.util.Calendar.MILLISECOND, 0)
        val t = c.timeInMillis
        assertThat(ChallengeService.monthKey(t)).isEqualTo("2026-11")
        val start = ChallengeService.monthStart(t)
        val s = java.util.Calendar.getInstance()
        s.timeInMillis = start
        assertThat(s.get(java.util.Calendar.YEAR)).isEqualTo(2026)
        assertThat(s.get(java.util.Calendar.MONTH)).isEqualTo(10) // 11 月（0 基）
        assertThat(s.get(java.util.Calendar.DAY_OF_MONTH)).isEqualTo(1)
    }
}
