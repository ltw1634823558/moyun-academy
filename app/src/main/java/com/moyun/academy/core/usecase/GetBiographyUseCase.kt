package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.domain.BiographyEngine
import com.moyun.academy.core.domain.BiographyResult
import com.moyun.academy.core.domain.GrowthConfig
import com.moyun.academy.core.domain.KpBiography

/**
 * 读取某名士的知识点传记（P19，兑现 TC-P2-08）。
 *
 * 数据来源全部是**真实内容包**：
 *  - 擅长 KP 列表 → `scholar_kp` 交叉表（由 Bootstrap 按 StaticContent.kpIds 落库）
 *  - 传记正文 → `knowledge_points.title/statement` + 该 KP 首张卡 `explanation`
 * 好感未达 [GrowthConfig.biographyAffinity] 时不返回正文（判定交给纯 BiographyEngine）。
 *
 * 只读用例：不改 SRS、不写库、不影响任何战绩。
 */
class GetBiographyUseCase(
    private val scholarDao: ScholarDao,
    private val learningDao: LearningDao,
    private val engine: BiographyEngine = BiographyEngine(),
    private val config: GrowthConfig = GrowthConfig.Default
) {
    suspend fun invoke(scholarId: String): BiographyResult {
        val affinity = scholarDao.progress(scholarId)?.affinity ?: 0
        val kpIds = scholarDao.scholarKpIds(scholarId)

        // 顺序跟随 scholar_kp 的入库顺序（StaticContent.kpIds），保证可复现；
        // 查不到的 KP（内容包未导入）跳过，不编造占位正文。
        val entries = kpIds.mapNotNull { kpId ->
            val kp = learningDao.kp(kpId) ?: return@mapNotNull null
            val insight = learningDao.cardsByKp(kpId).firstOrNull()?.explanation.orEmpty()
            KpBiography(
                kpId = kp.kpId,
                title = kp.title,
                statement = kp.statement,
                insight = insight
            )
        }

        return engine.evaluate(
            affinity = affinity,
            threshold = config.biographyAffinity,
            entries = entries
        )
    }
}