package com.moyun.academy.core.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.moyun.academy.core.data.room.entity.*
import kotlinx.coroutines.flow.Flow

/**
 * 学习域 DAO：知识点 / 前置 / 卡片 / SRS / 卡组。
 * getDueCards 按 16.3：due_date <= now 且发布状态，宿敌(lapses 高)优先，limit 边界。
 */
@Dao
interface LearningDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKps(kps: List<KnowledgePointEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrereqs(prereqs: List<KpPrereqEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCards(cards: List<CardEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSrsStates(states: List<SrsStateEntity>)

    @Query("SELECT * FROM knowledge_points ORDER BY sortOrder, kpId")
    suspend fun allKps(): List<KnowledgePointEntity>

    @Query("SELECT * FROM knowledge_points WHERE domainPath LIKE :prefix || '%' ORDER BY sortOrder, kpId")
    suspend fun kpsByDomain(prefix: String): List<KnowledgePointEntity>

    @Query("SELECT * FROM knowledge_points WHERE kpId = :id")
    suspend fun kp(id: String): KnowledgePointEntity?

    @Query("SELECT prereqId FROM kp_prereq WHERE kpId = :kpId")
    suspend fun prereqsOf(kpId: String): List<String>

    @Query("SELECT * FROM cards WHERE kpId = :kpId AND status = 1")
    suspend fun cardsByKp(kpId: String): List<CardEntity>

    /**
     * 指定知识点下的已发布卡（P2 修复）：出题必须先按「已解锁」限定范围，再在范围内排序，
     * 否则未解锁卡会挤占 LIMIT 名额，出现「有待复习卡却抽不到题」。
     */
    @Query("SELECT * FROM cards WHERE status = 1 AND kpId IN (:kpIds) ORDER BY cardId")
    suspend fun cardsInKps(kpIds: List<String>): List<CardEntity>

    @Query("SELECT * FROM cards WHERE cardId = :id")
    suspend fun card(id: String): CardEntity?

    /** 题目级卡组成员取卡（v10）：只要已发布的，草稿/待修卡不该出现在练习里。 */
    @Query("SELECT * FROM cards WHERE status = 1 AND cardId IN (:cardIds) ORDER BY cardId")
    suspend fun cardsByIds(cardIds: List<String>): List<CardEntity>

    /** 已发布题库的题干（AI 出题去重用的对照集，TC-P2-02）。 */
    @Query("SELECT question FROM cards WHERE status = 1")
    suspend fun publishedQuestions(): List<String>

    @Query("SELECT * FROM cards")
    suspend fun allCards(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE status = 0")
    suspend fun drafts(): List<CardEntity>

    @Query("SELECT COUNT(*) FROM cards WHERE status = 0")
    suspend fun draftCount(): Int

    /** 发布全部草稿（人工抽检后一键上线，P2-9 的落地形态）。 */
    @Query("UPDATE cards SET status = 1 WHERE status = 0")
    suspend fun publishDrafts(): Int

    /**
     * P33 抽检：逐条通过/退回。只动 status=0 的草稿，避免误改已发布卡或已退回卡。
     * @param status 1=发布，2=待修
     */
    @Query("UPDATE cards SET status = :status WHERE cardId = :cardId AND status = 0")
    suspend fun setDraftStatus(cardId: String, status: Int): Int

    @Query("SELECT * FROM srs_states WHERE cardId = :cardId")
    suspend fun srs(cardId: String): SrsStateEntity?

    @Query("SELECT * FROM srs_states")
    suspend fun allSrs(): List<SrsStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSrs(state: SrsStateEntity)

    /** 到期且解锁由 UseCase 侧过滤（解锁依赖 mastery，属领域逻辑）；此处按宿敌优先+到期排序。 */
    @Query(
        """
        SELECT c.* FROM cards c
        INNER JOIN srs_states s ON c.cardId = s.cardId
        WHERE c.status = 1 AND s.dueDate <= :now
        ORDER BY s.lapses DESC, s.dueDate ASC, c.cardId ASC
        LIMIT :limit
        """
    )
    suspend fun getDueCards(now: Long, limit: Int): List<CardEntity>

    @Query("SELECT COUNT(*) FROM cards c INNER JOIN srs_states s ON c.cardId = s.cardId WHERE c.status = 1 AND s.dueDate <= :now")
    suspend fun dueCount(now: Long): Int

    /** 响应式到期计数：打完一场战斗后设置页的「复习排期」按钮能立刻跟着变。 */
    @Query("SELECT COUNT(*) FROM cards c INNER JOIN srs_states s ON c.cardId = s.cardId WHERE c.status = 1 AND s.dueDate <= :now")
    fun observeDueCount(now: Long): Flow<Int>

    /** 宿敌卡（P6 错题本）：lapses>0 按答错次数降序，最近的排期靠前。 */
    @Query(
        """
        SELECT c.* FROM cards c INNER JOIN srs_states s ON c.cardId = s.cardId
        WHERE c.status = 1 AND s.lapses > 0
        ORDER BY s.lapses DESC, s.dueDate ASC, c.cardId ASC
        """
    )
    suspend fun nemesisCards(): List<CardEntity>

    // ---------------- 手动错题本（v10） ----------------

    /** 用户手动加进错题本的卡（不依赖 SRS 状态，答对重练也不会被移除）。 */
    @Query(
        """
        SELECT c.* FROM cards c INNER JOIN manual_wrong m ON c.cardId = m.cardId
        WHERE c.status = 1
        ORDER BY m.addedAt DESC, c.cardId ASC
        """
    )
    suspend fun manualWrongCards(): List<CardEntity>

    @Query("SELECT cardId FROM manual_wrong")
    suspend fun manualWrongIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addManualWrong(row: ManualWrongEntity)

    @Query("DELETE FROM manual_wrong WHERE cardId = :cardId")
    suspend fun removeManualWrong(cardId: String): Int

    @Query("SELECT COUNT(*) FROM manual_wrong WHERE cardId = :cardId")
    suspend fun isManualWrong(cardId: String): Int

    @Query("DELETE FROM manual_wrong")
    suspend fun clearAllManualWrong(): Int

    /** 按题型取卡（P6 题型专练）。 */
    @Query("SELECT * FROM cards WHERE status = 1 AND type = :type")
    suspend fun cardsByType(type: Int): List<CardEntity>

    @Query("UPDATE knowledge_points SET mastery = :mastery, currentLevel = :level WHERE kpId = :kpId")
    suspend fun updateKpProgress(kpId: String, mastery: Float, level: Int)

    /**
     * P25：某知识点最近的作答对错（时间倒序），用于「连续答对 N 次」判定。
     * 只读 `battle_answers`——练习/自测不写这张表，所以刷自测凑不出连对，与设计底线一致。
     */
    @Query(
        """
        SELECT ba.correct FROM battle_answers ba
        INNER JOIN cards c ON c.cardId = ba.cardId
        WHERE c.kpId = :kpId
        ORDER BY ba.answeredAt DESC
        LIMIT :limit
        """
    )
    suspend fun recentCorrectByKp(kpId: String, limit: Int = 30): List<Boolean>

    /**
     * P25：全库最近作答（kpId + 对错，时间倒序），一次取回给图鉴页算所有知识点的连对。
     * 图鉴有 626 个 KP，逐个查会是 626 次 IO；这里一次拉取后在内存里做「末尾连续」。
     */
    @Query(
        """
        SELECT c.kpId AS kpId, ba.correct AS correct FROM battle_answers ba
        INNER JOIN cards c ON c.cardId = ba.cardId
        ORDER BY ba.answeredAt DESC
        LIMIT :limit
        """
    )
    suspend fun recentAnswersWithKp(limit: Int = 5000): List<KpAnswerRow>

    /**
     * 有真实作答的知识点集合（「有作答即点亮」的唯一数据源）。
     *
     * 只读 `battle_answers`：练习/自测不写这张表，所以刷自测不会点亮知识点，
     * 与「练习不计掌握度」的设计底线一致。
     */
    @Query(
        """
        SELECT DISTINCT c.kpId FROM battle_answers ba
        INNER JOIN cards c ON c.cardId = ba.cardId
        """
    )
    suspend fun answeredKpIds(): List<String>

    /**
     * P26：每个知识点已发布卡的「题型 + 难度」（等级由此推导）。
     *
     * 取代 P25 的 `publishedCardCounts()`：检定要按能力等级出题，光有卡数不够，
     * 还得知道每张卡考哪一级。634 行投影一次取回，图鉴页在内存里算「本级题几道」。
     */
    @Query("SELECT kpId, type, difficulty FROM cards WHERE status = 1")
    suspend fun publishedCardKinds(): List<KpCardKind>

    /** P24：标记该知识点的掌握度里程碑已发奖（幂等的关键——置真后不再发第二次）。 */
    @Query("UPDATE knowledge_points SET leafMilestoneAwarded = 1 WHERE kpId = :kpId")
    suspend fun markLeafMilestone(kpId: String): Int

    /** 重置学习进度（P3 数据运维）：掌握度归零、SRS 回到「立即到期」，题库与卡本身不动。 */
    @Query("UPDATE knowledge_points SET mastery = 0, currentLevel = 1, leafMilestoneAwarded = 0")
    suspend fun resetKpProgress(): Int

    @Query("UPDATE srs_states SET repetitions = 0, intervalDays = 0, dueDate = 0, lapses = 0, ease = 2.5")
    suspend fun resetSrs(): Int

    @Query("SELECT * FROM knowledge_points WHERE mastery >= :threshold ORDER BY kpId")
    suspend fun masteredKps(threshold: Float): List<KnowledgePointEntity>

    @Query("SELECT * FROM content_packages WHERE packageId = :id")
    suspend fun contentPackage(id: String): ContentPackageEntity?

    /** 设置页展示「已导入内容包」：必须读库而不是硬编码（P5 修正：此前只列了前 4 个包）。 */
    @Query("SELECT * FROM content_packages ORDER BY importedAt")
    suspend fun allContentPackages(): List<ContentPackageEntity>

    /**
     * 响应式版本：设置页可能在内容包导入完成前就创建，一次性查询会把「0 个包」永久留在界面上；
     * 订阅表变化才能保证「启动瞬间进入设置页」也能显示全量清单。
     */
    @Query("SELECT * FROM content_packages ORDER BY importedAt")
    fun observeContentPackages(): Flow<List<ContentPackageEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertContentPackage(pkg: ContentPackageEntity)

    /** 事务：KP + 前置 + 卡片 + SRS + 包版本一次性写入，失败整笔回滚（16.6）。 */
    @Transaction
    suspend fun importPackage(
        kps: List<KnowledgePointEntity>,
        prereqs: List<KpPrereqEntity>,
        cards: List<CardEntity>,
        states: List<SrsStateEntity>,
        pkg: ContentPackageEntity
    ) {
        upsertKps(kps)
        upsertPrereqs(prereqs)
        upsertCards(cards)
        upsertSrsStates(states)
        insertContentPackage(pkg)
    }

    /**
     * P27 补卡包事务：在同一次写入里支持「新 KP + 既有 KP 的补卡」。
     * 补卡只写 cards/srs_states，**不碰 knowledge_points 行**——掌握度/等级/里程碑标记
     * 都存在 KP 行上，补卡覆盖它们等于用内容更新抹掉学习进度。
     * 调用前由 ContentImporter 校验补卡目标 KP 已存在（外键无强制，应用层守）。
     */
    @Transaction
    suspend fun importPackage(
        kps: List<KnowledgePointEntity>,
        prereqs: List<KpPrereqEntity>,
        cards: List<CardEntity>,
        states: List<SrsStateEntity>,
        supplementCards: List<CardEntity>,
        supplementStates: List<SrsStateEntity>,
        pkg: ContentPackageEntity
    ) {
        upsertKps(kps)
        upsertPrereqs(prereqs)
        upsertCards(cards)
        upsertSrsStates(states)
        if (supplementCards.isNotEmpty()) {
            upsertCards(supplementCards)
            upsertSrsStates(supplementStates)
        }
        insertContentPackage(pkg)
    }
}
