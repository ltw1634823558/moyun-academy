package com.moyun.academy.core.data.importer

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.model.CardType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * P27 补卡包管线：
 *  - `card_supplements` 只带新卡、挂到既有 KP，导入时**只插卡 + SRS，不碰 KP 行**
 *    （掌握度/等级/里程碑标记都在 KP 行上，补卡覆盖它们等于抹掉学习进度）。
 *  - 目标 KP 不存在则整包拒绝（半导入比不导入更糟）。
 *  - 补卡复用与普通卡完全相同的校验规则（buildCard 统一收口）。
 */
class ContentSupplementTest {

    /** 可配置「已有 KP」的极简 DAO，捕获 7 参数 importPackage 的全部入参。 */
    private class FakeDao(
        private val existingKps: Map<String, KnowledgePointEntity> = emptyMap()
    ) : LearningDao {
        var capturedKps: List<KnowledgePointEntity> = emptyList()
        var capturedCards: List<CardEntity> = emptyList()
        var capturedSupplements: List<CardEntity> = emptyList()
        var capturedRecord: ContentPackageEntity? = null
        var capturedSupplementStates: List<SrsStateEntity> = emptyList()

        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>, pkg: ContentPackageEntity
        ) {
            capturedKps = kps; capturedCards = cards; capturedRecord = pkg
        }

        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>,
            supplementCards: List<CardEntity>, supplementStates: List<SrsStateEntity>,
            pkg: ContentPackageEntity
        ) {
            capturedKps = kps
            capturedCards = cards
            capturedSupplements = supplementCards
            capturedSupplementStates = supplementStates
            capturedRecord = pkg
        }

        override suspend fun contentPackage(id: String): ContentPackageEntity? = null
        override suspend fun upsertKps(kps: List<KnowledgePointEntity>) = Unit
        override suspend fun upsertPrereqs(prereqs: List<KpPrereqEntity>) = Unit
        override suspend fun upsertCards(cards: List<CardEntity>) = Unit
        override suspend fun upsertSrsStates(states: List<SrsStateEntity>) = Unit
        override suspend fun allKps(): List<KnowledgePointEntity> = existingKps.values.toList()
        override suspend fun kpsByDomain(prefix: String): List<KnowledgePointEntity> = emptyList()
        override suspend fun kp(id: String): KnowledgePointEntity? = existingKps[id]
        override suspend fun prereqsOf(kpId: String): List<String> = emptyList()
        override suspend fun answeredKpIds(): List<String> = emptyList()
        override suspend fun cardsByKp(kpId: String): List<CardEntity> = emptyList()
        override suspend fun cardsInKps(kpIds: List<String>): List<CardEntity> = emptyList()
        override suspend fun cardsByIds(cardIds: List<String>): List<CardEntity> = emptyList()
        override suspend fun manualWrongCards(): List<CardEntity> = emptyList()
        override suspend fun installedCards(prefix: String): List<CardEntity> = emptyList()
        override suspend fun renameCard(old: String, fresh: String, status: Int) = Unit
        override suspend fun moveSrs(old: String, fresh: String) = Unit
        override suspend fun moveAnswers(old: String, fresh: String) = Unit
        override suspend fun moveManual(old: String, fresh: String) = Unit
        override suspend fun moveDeckCards(old: String, fresh: String) = Unit
        override suspend fun diagnosisCards(): List<DiagnosisCardRow> = emptyList()
        override suspend fun clearPrereqs(ids: List<String>) = Unit
        override suspend fun insertNewSchedules(rows: List<SrsStateEntity>) = Unit
        override suspend fun manualWrongRows(): List<ManualWrongEntity> = emptyList()
        override suspend fun manualWrongIds(): List<String> = emptyList()
        override suspend fun addManualWrong(row: ManualWrongEntity) = Unit
        override suspend fun removeManualWrong(cardId: String): Int = 0
        override suspend fun isManualWrong(cardId: String): Int = 0
        override suspend fun clearAllManualWrong(): Int = 0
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
        override suspend fun allPrereqs(): List<KpPrereqEntity> = emptyList()
        override suspend fun cardKpRows(): List<CardKpRow> = emptyList()
        override suspend fun reviewDueCount(now: Long, threshold: Float): Int = 0
        override suspend fun cardCount(): Int = 0
        override suspend fun allContentPackages(): List<ContentPackageEntity> = emptyList()
        override fun observeContentPackages(): Flow<List<ContentPackageEntity>> =
            kotlinx.coroutines.flow.flowOf(emptyList())
        override suspend fun nemesisCards(): List<CardEntity> = emptyList()
        override suspend fun cardsByType(type: Int): List<CardEntity> = emptyList()
        override suspend fun updateKpProgress(kpId: String, mastery: Float, level: Int) = Unit
        override suspend fun masteredKps(threshold: Float): List<KnowledgePointEntity> = emptyList()
        override suspend fun recentCorrectByKp(kpId: String, limit: Int): List<Boolean> = emptyList()
        override suspend fun recentAnswersWithKp(limit: Int): List<KpAnswerRow> = emptyList()
        override suspend fun publishedCardKinds(): List<KpCardKind> = emptyList()
        override suspend fun insertContentPackage(pkg: ContentPackageEntity) = Unit
    }

    private fun kpEntity(id: String, sourceRef: String = "https://example.org/kp") = KnowledgePointEntity(
        kpId = id, domainPath = "D2 数据结构与算法", title = "T", statement = "S",
        targetLevel = 3, difficulty = 3, mastery = 0.42f, currentLevel = 2,
        sourceRef = sourceRef, sortOrder = 1, leafMilestoneAwarded = true
    )

    private fun supplementJson(
        packageId: String = "T-supp-v1",
        kpId: String = "D2.1.1.001",
        question: String = "补卡题面：进程与线程的根本区别是？",
        type: String = "C1"
    ): String = """
        {
          "schema_version": 1,
          "package_id": "$packageId",
          "knowledge_points": [],
          "card_supplements": [
            {
              "kp_id": "$kpId",
              "cards": [
                {
                  "type": "$type",
                  "question": "$question",
                  "answer": "资源分配的单位不同",
                  "explanation": "进程是资源分配单位，线程是 CPU 调度单位。",
                  "difficulty": 2,
                  "extra": {
                    "options": [
                      {"id": "A", "text": "资源分配的单位不同"},
                      {"id": "B", "text": "是否占据内存"},
                      {"id": "C", "text": "是否使用 CPU"},
                      {"id": "D", "text": "是否需要系统调用"}
                    ],
                    "correct_ids": ["A"]
                  }
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `补卡导入只写卡与SRS且不碰KP行`() = runBlocking {
        val dao = FakeDao(mapOf("D2.1.1.001" to kpEntity("D2.1.1.001")))
        val result = ContentImporter(dao).import(supplementJson())
        assertThat(result).isInstanceOf(ContentImporter.ImportResult.Success::class.java)
        // 不写任何 KP 行（目标 KP 的掌握度/等级保持不动）
        assertThat(dao.capturedKps).isEmpty()
        // 补卡以 -S 命名空间落卡，挂在既有 KP 上
        assertThat(dao.capturedCards).isEmpty()
        assertThat(dao.capturedSupplements).hasSize(1)
        val card = dao.capturedSupplements.first()
        assertThat(card.cardId).contains("-S1")
        assertThat(card.kpId).isEqualTo("D2.1.1.001")
        // sourceRef 从目标 KP 行回填（补卡包不重复声明 KP 元数据）
        assertThat(card.sourceRef).isEqualTo("https://example.org/kp")
        // 新卡 SRS 起始可学，但到期时间摊在未来 7 天内（不再恒为 0）
        //
        // 旧断言是 `dueDate == 0L`（「起始即到期」）。那会让首装时全库 5000+ 张卡
        // 同一瞬间到期，首页显示「有 5517 张卡到期」，真机上「开始复习」失去意义。
        // 现在按 cardId 稳定哈希摊到 [今天, 今天+7)，语义仍是「未学过、可学」：
        // repetitions/interval/ease/lapses 一律保持初始值。
        assertThat(dao.capturedSupplementStates).hasSize(1)
        val state = dao.capturedSupplementStates.first()
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60 * 60 * 1000
        val todayStart = now - (now % dayMs)
        assertThat(state.repetitions).isEqualTo(0)
        assertThat(state.intervalDays).isEqualTo(0)
        assertThat(state.lapses).isEqualTo(0)
        assertThat(state.dueDate).isAtLeast(todayStart)
        assertThat(state.dueDate).isLessThan(todayStart + 7 * dayMs)
        // 包记录 cardCount 含补卡
        assertThat(dao.capturedRecord!!.cardCount).isEqualTo(1)
    }

    @Test
    fun `补卡引用不存在的KP整包拒绝`() = runBlocking {
        val dao = FakeDao() // 什么 KP 都没有
        val result = ContentImporter(dao).import(supplementJson(kpId = "D2.9.9.999"))
        assertThat(result).isInstanceOf(ContentImporter.ImportResult.Rejected::class.java)
        val reason = (result as ContentImporter.ImportResult.Rejected).reason
        assertThat(reason).contains("D2.9.9.999")
        // 没有任何写入
        assertThat(dao.capturedSupplements).isEmpty()
        assertThat(dao.capturedRecord).isNull()
    }

    @Test
    fun `文本类补卡存参考答案文本而非下标`() = runBlocking {
        val json = """
        {
          "schema_version": 1,
          "package_id": "T-supp-fill",
          "knowledge_points": [],
          "card_supplements": [
            {
              "kp_id": "D2.1.1.001",
              "cards": [
                {"type": "C4", "question": "虚拟内存的作用是？", "answer": "让进程觉得独占连续内存",
                 "explanation": "页表把虚拟地址映射到物理页。", "difficulty": 2,
                 "extra": {"options": [], "correct_ids": []}}
              ]
            }
          ]
        }
        """.trimIndent()
        val dao = FakeDao(mapOf("D2.1.1.001" to kpEntity("D2.1.1.001")))
        val result = ContentImporter(dao).import(json)
        assertThat(result).isInstanceOf(ContentImporter.ImportResult.Success::class.java)
        assertThat(dao.capturedSupplements.first().answer).isEqualTo("让进程觉得独占连续内存")
    }

    @Test
    fun `同包定义KP又补卡被拒`() {
        val json = """
        {
          "schema_version": 1,
          "package_id": "T-mixed",
          "knowledge_points": [
            {"kp_id": "D2.1.1.001", "domain_path": "D2 数据结构与算法", "title": "T", "statement": "S",
             "source_ref": "https://example.org/kp",
             "cards": [{"type": "C3", "question": "判断题面", "answer": "对",
                        "extra": {"options": [{"id":"A","text":"对"},{"id":"B","text":"错"}],
                                  "correct_ids": ["A"]}}]}
          ],
          "card_supplements": [
            {"kp_id": "D2.1.1.001",
             "cards": [{"type": "C3", "question": "另一道判断", "answer": "错",
                        "extra": {"options": [{"id":"A","text":"对"},{"id":"B","text":"错"}],
                                  "correct_ids": ["B"]}}]}
          ]
        }
        """.trimIndent()
        val result = ContentValidator().validate(json)
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("本包已定义")
    }

    @Test
    fun `空包被拒`() {
        val json = """{"schema_version": 1, "package_id": "T-empty", "knowledge_points": []}"""
        val result = ContentValidator().validate(json)
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("包为空")
    }

    @Test
    fun `补卡kp_id重复被拒`() {
        val json = """
        {
          "schema_version": 1,
          "package_id": "T-dup",
          "knowledge_points": [],
          "card_supplements": [
            {"kp_id": "D2.1.1.001", "cards": [{"type": "C3", "question": "Q1", "answer": "对",
               "extra": {"options": [{"id":"A","text":"对"},{"id":"B","text":"错"}], "correct_ids": ["A"]}}]},
            {"kp_id": "D2.1.1.001", "cards": [{"type": "C3", "question": "Q2", "answer": "对",
               "extra": {"options": [{"id":"A","text":"对"},{"id":"B","text":"错"}], "correct_ids": ["A"]}}]}
          ]
        }
        """.trimIndent()
        val result = ContentValidator().validate(json)
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("补卡 kp_id 重复")
    }

    @Test
    fun `补卡与普通卡共用同一套结构规则`() {
        val json = """
        {
          "schema_version": 1,
          "package_id": "T-badcard",
          "knowledge_points": [],
          "card_supplements": [
            {"kp_id": "D2.1.1.001",
             "cards": [{"type": "C1", "question": "单选却两个正确项", "answer": "x",
                        "extra": {"options": [{"id":"A","text":"t1"},{"id":"B","text":"t2"}],
                                  "correct_ids": ["A", "B"]}}]}
          ]
        }
        """.trimIndent()
        val result = ContentValidator().validate(json)
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("单选题必须恰好 1 个正确项")
    }

    @Test
    fun `补卡条目无卡被拒`() {
        val json = """
        {
          "schema_version": 1,
          "package_id": "T-nocard",
          "knowledge_points": [],
          "card_supplements": [{"kp_id": "D2.1.1.001", "cards": []}]
        }
        """.trimIndent()
        val result = ContentValidator().validate(json)
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("没有任何卡")
    }

    @Test
    fun `补卡解析出的题型与选项无损`() = runBlocking {
        val dao = FakeDao(mapOf("D2.1.1.001" to kpEntity("D2.1.1.001")))
        ContentImporter(dao).import(supplementJson(question = "无损校验题面？"))
        val card = dao.capturedSupplements.first()
        assertThat(card.type).isEqualTo(CardType.SINGLE_CHOICE.ordinal)
        assertThat(card.question).isEqualTo("无损校验题面？")
        assertThat(card.extraJson).contains("资源分配的单位不同")
        assertThat(card.extraJson).contains("\"correct_ids\"")
    }
}
