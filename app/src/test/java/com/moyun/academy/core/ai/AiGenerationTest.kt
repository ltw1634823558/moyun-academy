package com.moyun.academy.core.ai

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.AiConfigStore
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.ContentPackageEntity
import com.moyun.academy.core.data.room.entity.KpAnswerRow
import com.moyun.academy.core.data.room.entity.KpCardKind
import com.moyun.academy.core.data.room.entity.KpPrereqEntity
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.usecase.AiGateway
import com.moyun.academy.core.usecase.DraftReview
import com.moyun.academy.core.usecase.GenerateQuestionsUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** P33：AI 出题多题型 + 质检 + 答案口径回归 + 可追溯字段。 */
class AiGenerationTest {

    private val now = 1_760_000_000_000L

    private class FakeStore : AiConfigStore {
        override suspend fun load() = AiConfig(enabled = true, baseUrl = "http://x", model = "m")
        override suspend fun save(config: AiConfig) = Unit
        override suspend fun setEnabled(enabled: Boolean) = Unit
    }

    private class FakeProvider(private val reply: String) : AiProvider {
        var lastPrompt = ""
        override suspend fun chat(
            config: AiConfig,
            messages: List<ChatMessage>,
            temperature: Double?,
            maxTokens: Int?
        ): AiResult<String> {
            lastPrompt = messages.joinToString("\n") { it.content }
            return AiResult.Ok(reply)
        }
    }

    private class FakeLearning : LearningDao {
        var kps: List<KnowledgePointEntity> = emptyList()
        val stored = mutableListOf<CardEntity>()
        override suspend fun allKps() = kps
        override suspend fun upsertCards(cards: List<CardEntity>) { stored += cards }
        override suspend fun publishedQuestions(): List<String> = emptyList()
        override suspend fun drafts(): List<CardEntity> = stored.filter { it.status == 0 }
        override suspend fun setDraftStatus(cardId: String, status: Int): Int {
            val idx = stored.indexOfFirst { it.cardId == cardId && it.status == 0 }
            if (idx < 0) return 0
            stored[idx] = stored[idx].copy(status = status)
            return 1
        }

        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>, pkg: ContentPackageEntity
        ) = Unit
        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>,
            supplementCards: List<CardEntity>, supplementStates: List<SrsStateEntity>, pkg: ContentPackageEntity
        ) = Unit
        override suspend fun contentPackage(id: String): ContentPackageEntity? = null
        override suspend fun upsertKps(kps: List<KnowledgePointEntity>) = Unit
        override suspend fun upsertPrereqs(prereqs: List<KpPrereqEntity>) = Unit
        override suspend fun upsertSrsStates(states: List<SrsStateEntity>) = Unit
        override suspend fun kpsByDomain(prefix: String): List<KnowledgePointEntity> = emptyList()
        override suspend fun kp(id: String): KnowledgePointEntity? = null
        override suspend fun prereqsOf(kpId: String): List<String> = emptyList()
        override suspend fun cardsByKp(kpId: String): List<CardEntity> = emptyList()
        override suspend fun cardsInKps(kpIds: List<String>): List<CardEntity> = emptyList()
        override suspend fun allCards(): List<CardEntity> = stored
        override suspend fun card(id: String): CardEntity? = null
        override suspend fun srs(cardId: String): SrsStateEntity? = null
        override suspend fun draftCount(): Int = stored.count { it.status == 0 }
        override suspend fun publishDrafts(): Int = 0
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
        override suspend fun recentCorrectByKp(kpId: String, limit: Int): List<Boolean> = emptyList()
        override suspend fun recentAnswersWithKp(limit: Int): List<KpAnswerRow> = emptyList()
        override suspend fun publishedCardKinds(): List<KpCardKind> = emptyList()
        override suspend fun markLeafMilestone(kpId: String): Int = 0
        override suspend fun resetKpProgress(): Int = 0
        override suspend fun resetSrs(): Int = 0
        override suspend fun masteredKps(threshold: Float): List<KnowledgePointEntity> = emptyList()
        override suspend fun insertContentPackage(pkg: ContentPackageEntity) = Unit
    }

    private fun kp(statement: String = "存储程序思想把指令和数据统一放进存储器，CPU 按序自动执行。") =
        KnowledgePointEntity(
            kpId = "D3.1.1.001", domainPath = "D3.1.1", title = "存储程序",
            statement = statement, targetLevel = 5, difficulty = 3,
            mastery = 0.1f, currentLevel = 1, sourceRef = "https://example.org/kp", sortOrder = 0
        )

    private fun useCase(reply: String, learning: FakeLearning): Pair<GenerateQuestionsUseCase, FakeProvider> {
        val provider = FakeProvider(reply)
        return GenerateQuestionsUseCase(learning, AiGateway(FakeStore(), provider)) to provider
    }

    @Test
    fun `单选题把正确项下标而不是文本写进answer`() = runBlocking {
        val reply = """{"questions":[{"type":"C1","question":"存储程序的核心思想是什么？本题选第三项。","options":["并行计算","量子叠加","存储程序","分布式存储"],"correct_indexes":[2],"explanation":"指令与数据统一存放于存储器，按序自动执行，这是存储程序的核心。","difficulty":3}]}"""
        val learning = FakeLearning().apply { kps = listOf(kp()) }
        val (uc) = useCase(reply, learning)

        val outcome = uc(GenerateQuestionsUseCase.Params(now = now)).getOrThrow()

        assertThat(outcome.accepted).isEqualTo(1)
        val card = learning.stored.single()
        assertThat(card.type).isEqualTo(CardType.SINGLE_CHOICE.ordinal)
        // 这是真缺陷回归：旧实现写 options[2] 文本，读回时被当作下标 0
        assertThat(card.answer).isEqualTo("2")
        assertThat(card.status).isEqualTo(0)
        assertThat(card.generatedBy).isEqualTo("ai:v1")
        assertThat(card.promptVersion).isEqualTo("v1")
        assertThat(card.generatedAt).isEqualTo(now)
        assertThat(card.extraJson).contains("correct_ids")
    }

    @Test
    fun `多选题保留全部正确项下标`() = runBlocking {
        val reply = """{"questions":[{"type":"C2","question":"下面哪些属于存储程序体系的组成部分？请选出两项。","options":["存储器","控制器","区块链","神经元"],"correct_indexes":[0,1],"explanation":"存储程序体系包含存储器与控制器，存储指令和数据并按序执行。","difficulty":3}]}"""
        val learning = FakeLearning().apply { kps = listOf(kp()) }
        val (uc) = useCase(reply, learning)

        uc(GenerateQuestionsUseCase.Params(cardType = "C2", now = now)).getOrThrow()

        val card = learning.stored.single()
        assertThat(card.type).isEqualTo(CardType.MULTIPLE_CHOICE.ordinal)
        assertThat(card.answer).isEqualTo("0,1")
    }

    @Test
    fun `填空题把参考答案文本写进answer且不生成选项`() = runBlocking {
        val reply = """{"questions":[{"type":"C4","question":"把指令和数据统一存放、按序自动执行的体系结构叫什么？","options":[],"reference":"存储程序","explanation":"这是冯诺依曼体系的核心思想，指令与数据都以二进制形式存放于同一存储器。","difficulty":2}]}"""
        val learning = FakeLearning().apply { kps = listOf(kp()) }
        val (uc) = useCase(reply, learning)

        val outcome = uc(GenerateQuestionsUseCase.Params(cardType = "C4", now = now)).getOrThrow()

        assertThat(outcome.accepted).isEqualTo(1)
        val card = learning.stored.single()
        assertThat(card.type).isEqualTo(CardType.FILL_BLANK.ordinal)
        assertThat(card.answer).isEqualTo("存储程序")
        assertThat(card.extraJson).contains("存储程序")
    }

    @Test
    fun `未命中来源锚点时标记待人工而不是谎报通过`() = runBlocking {
        val reply = """{"questions":[{"type":"C1","question":"令牌桶算法在限速场景中如何工作？这里描述一个完整的限速过程。","options":["按令牌数放行","按队列长度放行","按包大小放行","按连接数放行"],"correct_indexes":[0],"explanation":"令牌桶按固定速率生成令牌，请求消耗令牌后才被放行。","difficulty":3}]}"""
        val learning = FakeLearning().apply { kps = listOf(kp()) } // statement 讲的是存储程序，与题无关
        val (uc) = useCase(reply, learning)

        val outcome = uc(GenerateQuestionsUseCase.Params(now = now)).getOrThrow()

        assertThat(outcome.accepted).isEqualTo(1) // 结构合格，仍以草稿入库
        assertThat(outcome.needsReview).isEqualTo(1)
        assertThat(outcome.warnings).isNotEmpty()
        assertThat(outcome.warnings.first()).contains("来源锚点")
    }

    @Test
    fun `代码题用例合法才通过且带离线闸门标记`() = runBlocking {
        val reply = """{"questions":[{"type":"C8","question":"若 arr 为 [1,2,3]，map(x => x * 2) 的输出是什么？","options":[],"reference":"[2,4,6]","explanation":"map 对每个元素乘以二并保持数组顺序不变。","difficulty":3,"test_cases":[{"args":"[[1,2,3]]","expect":"[2,4,6]"}]}]}"""
        val learning = FakeLearning().apply { kps = listOf(kp()) }
        val (uc) = useCase(reply, learning)

        val outcome = uc(GenerateQuestionsUseCase.Params(cardType = "C8", now = now)).getOrThrow()

        assertThat(outcome.needsReview).isEqualTo(1)
        assertThat(outcome.warnings.any { it.contains("离线闸门") }).isTrue()
        assertThat(learning.stored.single().extraJson).contains("test_cases")
    }

    @Test
    fun `结构不合格的题整批拒绝而不是半入库`() = runBlocking {
        val reply = """{"questions":[{"type":"C1","question":"存储程序的核心是什么？请选择正确的一项。","options":["只有两个选项","另一个"],"correct_indexes":[0],"explanation":"这是结构校验用的解析文本，长度足够通过。","difficulty":3}]}"""
        val learning = FakeLearning().apply { kps = listOf(kp()) }
        val (uc) = useCase(reply, learning)

        val result = runCatching { uc(GenerateQuestionsUseCase.Params(now = now)).getOrThrow() }

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()!!.message).contains("选项数不是 4")
        assertThat(learning.stored).isEmpty()
    }

    @Test
    fun `旧版AI选择题被抽检标记答案口径风险`() {
        val warnings = DraftReview.warnings(
            generatedBy = "ai",
            cardTypeOrdinal = CardType.SINGLE_CHOICE.ordinal,
            question = "存储程序的核心思想是什么？",
            explanation = "指令与数据统一存放在存储器。",
            sourceStatement = "存储程序思想把指令和数据放进存储器"
        )
        assertThat(warnings.any { it.contains("旧版 AI 选择题") }).isTrue()
    }

    @Test
    fun `新题型解析保留类型与多选下标`() {
        val parsed = AiOutputParser.parseQuestions(
            """{"questions":[{"type":"C2","question":"下列关于存储程序的说法中正确的有哪些？","options":["A","B","C","D"],"correct_indexes":[1,3],"explanation":"这是一段足够长的解析文本用来通过结构校验。","difficulty":3}]}"""
        ).getOrThrow().single()
        assertThat(parsed.type).isEqualTo("C2")
        assertThat(parsed.effectiveIndexes).isEqualTo(listOf(1, 3))
        assertThat(QuestionQualityGate.rejectReason(parsed, emptyList())).isNull()
    }
}
