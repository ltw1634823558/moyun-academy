package com.moyun.academy.core.data.importer

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.*
import kotlinx.coroutines.flow.Flow
import org.junit.Test

/**
 * 地基修复回归测试（P1 UI 批次）：
 *  1. 内容包导入后 extra_json 必须保留选项，否则出题引擎只能读回 answer 占位项（战斗显示「A. 0」）。
 *  2. 全卡池首启即全开放、无锁（常驻 + 8 领域 + 新手 = 10 基础池 + P36 二级领域专精池）。
 */
class ContentImporterTest {

    /** 捕获写入的 CardEntity 的极简 DAO：只需要 importPackage 存卡、contentPackage 返回已导入的包。 */
    private class CaptureDao(private val importedIds: Set<String> = emptySet()) : LearningDao {
        var captured: List<CardEntity> = emptyList()
        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>, pkg: ContentPackageEntity
        ) { captured = cards }
        override suspend fun importPackage(
            kps: List<KnowledgePointEntity>, prereqs: List<KpPrereqEntity>,
            cards: List<CardEntity>, states: List<SrsStateEntity>,
            supplementCards: List<CardEntity>, supplementStates: List<SrsStateEntity>,
            pkg: ContentPackageEntity
        ) { captured = cards + supplementCards }
        override suspend fun contentPackage(id: String): ContentPackageEntity? =
            if (id in importedIds) ContentPackageEntity(id, 1, 0L, 0, 0, 1) else null
        override suspend fun upsertKps(kps: List<KnowledgePointEntity>) = Unit
        override suspend fun upsertPrereqs(prereqs: List<KpPrereqEntity>) = Unit
        override suspend fun upsertCards(cards: List<CardEntity>) = Unit
        override suspend fun upsertSrsStates(states: List<SrsStateEntity>) = Unit
        override suspend fun allKps(): List<KnowledgePointEntity> = emptyList()
        override suspend fun kpsByDomain(prefix: String): List<KnowledgePointEntity> = emptyList()
        override suspend fun kp(id: String): KnowledgePointEntity? = null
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
        // P25：检定就绪度查询（导入器用不到，返回空即可）
        override suspend fun recentCorrectByKp(kpId: String, limit: Int): List<Boolean> = emptyList()
        override suspend fun recentAnswersWithKp(limit: Int): List<KpAnswerRow> = emptyList()
        override suspend fun publishedCardKinds(): List<KpCardKind> = emptyList()
        override suspend fun insertContentPackage(pkg: ContentPackageEntity) = Unit
    }

    private fun load(path: String): String {
        javaClass.classLoader?.getResourceAsStream(path)?.bufferedReader()?.use { return it.readText() }
        val name = path.substringAfterLast('/')
        val file = java.io.File("src/main/assets/content/$name")
        check(file.isFile) { "找不到内容包 $name（当前目录 ${file.absolutePath}）" }
        return file.readText()
    }

    /** 冷启动快路径：只读文件头就能判断已导入，不必把 102 个包整份读出来。 */
    @Test
    fun `只凭文件头就能判断已导入`() = kotlinx.coroutines.runBlocking {
        val raw = load("content/d3-basic-v1.json")
        val head = raw.take(4096)
        val id = ContentImporter.packageIdOf(head) ?: error("包头的 package_id 没取到")
        assertThat(id).isEqualTo(ContentImporter.packageIdOf(raw))

        val done = ContentImporter(CaptureDao(importedIds = setOf(id)))
        assertThat(done.alreadyImported(head)).isTrue()
        // 没导入过 / 头里没有 id：都不能误判成「已导入」
        val fresh = ContentImporter(CaptureDao())
        assertThat(fresh.alreadyImported(head)).isFalse()
        assertThat(fresh.alreadyImported("{ 还没写到 package_id")).isFalse()
    }

    @Test
    fun `导入后 extra_json 保留全部选项文本`() = kotlinx.coroutines.runBlocking {
        val dao = CaptureDao()
        val result = ContentImporter(dao).import(load("content/d3-basic-v1.json"))
        assertThat(result).isInstanceOf(ContentImporter.ImportResult.Success::class.java)
        // 第一张卡是「冯·诺依曼体系结构核心思想」，4 个选项
        val first = dao.captured.first()
        assertThat(first.extraJson).contains("存储程序")
        assertThat(first.extraJson).contains("并行计算")
        assertThat(first.extraJson).contains("options")
        // 选项数 = 4（统计 "text": 字段出现次数，避免正则特殊字符陷阱）
        val optionCount = first.extraJson.split("\"text\":").size - 1
        assertThat(optionCount).isEqualTo(4)
    }

    /** P2-11：半自动抓取脚本 promote 产物必须直接通过 App 真实校验闸门与导入器。 */
    @Test
    fun `抓取脚本提升包可过ContentValidator并导入`() = kotlinx.coroutines.runBlocking {
        val raw = load("scraped_sample_package.json")
        assertThat(raw).doesNotContain("\"review\"")
        assertThat(raw).doesNotContain("\"evidence\"")

        val validated = ContentValidator().validate(raw)
        assertThat(validated).isInstanceOf(ContentValidator.ValidationResult.Ok::class.java)
        val ok = validated as ContentValidator.ValidationResult.Ok
        assertThat(ok.pkg.kps).hasSize(3)
        assertThat(ok.pkg.cards).hasSize(6)

        val dao = CaptureDao()
        val result = ContentImporter(dao).import(raw)
        assertThat(result).isInstanceOf(ContentImporter.ImportResult.Success::class.java)
        val success = result as ContentImporter.ImportResult.Success
        assertThat(success.kpCount).isEqualTo(3)
        assertThat(success.cardCount).isEqualTo(6)
        assertThat(dao.captured).hasSize(6)
        // 选择题按 correct_ids 写下标记回，不写答案文本（P33 答案口径）
        assertThat(dao.captured.map { it.answer }.toSet()).isEqualTo(setOf("0", "1"))
        assertThat(dao.captured.all { it.extraJson.contains("options") }).isTrue()
        assertThat(dao.captured.all { it.sourceRef.startsWith("https://example.org/docs") }).isTrue()
        assertThat(dao.captured.all { it.generatedBy == "manual" && it.status == 1 }).isTrue()
    }

}
