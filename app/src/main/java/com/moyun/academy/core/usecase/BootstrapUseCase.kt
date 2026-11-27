package com.moyun.academy.core.usecase

import android.content.Context
import com.moyun.academy.core.data.BootstrapState
import com.moyun.academy.core.data.StaticContent
import com.moyun.academy.core.data.importer.ContentImporter
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.data.toEntity

/**
 * 首次启动引导（P1 数据接入）：把 assets 中的 D3/D6 骨架内容包导入 Room，并初始化
 * 玩家/货币/名士主表与进度/全卡池/每日任务。所有步骤幂等，可安全重复调用。
 *
 * 修复（P1 UI 批次）：P0 阶段只写 scholar_progress 未写 scholars 主表，导致 StartBattle
 * 用 allScholarsOnce() 取名的 map 为空、编队崩溃；此处统一补齐主表与卡池。
 */
class BootstrapUseCase(
    private val context: Context,
    private val importer: ContentImporter,
    private val gameDao: GameDao,
    private val scholarDao: ScholarDao,
    private val dailyQuests: DailyQuestService,
    private val challenges: ChallengeService,
    private val bootstrapState: BootstrapState,
    private val academy: AcademyProgressUseCase
) {
    suspend operator fun invoke() {
        // 内容包按「基础 → 进阶」顺序导入；导入天然幂等（package_id 唯一），新增包会在下次启动自动补入。
        SHIPPED_PACKAGES.forEach { importContent(it) }
        initPlayer()
        // P21：老用户回填——P0~P20 的结算经验/金币从未入账，这里按真实战斗记录补一次（幂等）
        runCatching { academy.reconcileFromBattleLogs() }
        initScholars()
        initPools()
        // 每日任务由 DailyQuestService 统一生成（跨天自动补新，修复「任务生成中」）
        dailyQuests.ensureToday()
        // P30：周/月挑战同理补齐（周主题在建行时冻结于最弱领域）
        runCatching { challenges.ensurePeriod() }
        // 通知页面：内容与初始数据已就绪，可安全刷新（避免主页显示导入前的旧统计）
        bootstrapState.markReady()
    }

    // internal 而非 private：供 ShippedContentTest 做「assets 内容包 ↔ 随包清单」一致性与顺序校验
    internal companion object {
        /** P2-12 内容扩量：44 KP → 110 KP。新增包各自是自洽 DAG（校验器拒绝跨包前置）。 */
        val SHIPPED_PACKAGES = listOf(
            "content/d3-basic-v1.json",
            "content/d6-basic-v1.json",
            "content/d3-advanced-v1.json",
            "content/d6-advanced-v1.json",
            // P3 多题型：C1/C2/C3/C4 混排，用于验证多选/判断/填空的作答与判分
            "content/d3-mixed-v1.json",
            // P3 主观题：C7 代码填空 / C8 代码输出 / C9 情景简答，验证 AI 判定与自评降级
            "content/d3-subjective-v1.json",
            // P3 卡型闭环：C5 匹配 / C6 排序（点击式交互）
            "content/d3-pairs-v1.json",
            // P3 内容纵深：D6 工程向 20 个知识点（数据/训练/推理/安全/Agent）
            "content/d6-engineering-v1.json",
            // P3 内容纵深第二批：D3 工程/性能/安全 12 + D6 多模态/推荐/搜索/RL/部署 12
            "content/d3-engineering-v1.json",
            "content/d6-frontier-v1.json",
            // P3 内容纵深第三批：D3 系统向 12 + D6 大模型工程向 12（两领域各达 100 KP）
            "content/d3-systems-v1.json",
            "content/d6-llmops-v1.json",
            // P4 代码真判题：C10 代码实现题（JS 沙箱运行），D3/D6 各 6 KP
            "content/d3-code-v1.json",
            "content/d6-code-v1.json",
            // P19-B 领域横向扩展：D2 数据结构与算法首批主干（6 章 38 KP，DAG 包内自洽）
            "content/d2-fundamentals-v1.json",
            // P19-B2 D2 代码实现题（C10，JS 沙箱真运行判题）
            "content/d2-code-v1.json",
            // P19-C 内容扩量：D3 工程实践 24 KP + D6 大模型对齐与推理 24 KP
            "content/d3-practice-v1.json",
            "content/d6-alignment-v1.json",
            // P19-C 第二批：D2 算法思想 24 + D3 并发与性能 24 + D6 ML 工程 24
            "content/d2-algorithms-v1.json",
            "content/d3-concurrency-v1.json",
            "content/d6-mlops2-v1.json",
            // P19-C 第三批：D2 树图进阶 24 + D3 操作系统进阶 24 + D6 大模型系统 23
            "content/d2-trees-graphs-v1.json",
            "content/d3-os-advanced-v1.json",
            "content/d6-llm-systems-v1.json",
            // P19-C 第四批：题型多样化（D2 判断/多选/填空 + D3 匹配/排序）
            "content/d2-tf-v1.json",
            "content/d2-multi-v1.json",
            "content/d2-fill-v1.json",
            "content/d3-pairs2-v1.json",
            // P19-C 第五批：C7 代码填空 / C8 代码输出 / C9 情景简答 各扩 12
            "content/d3-codefill2-v1.json",
            "content/d3-codeout2-v1.json",
            "content/d3-scenario2-v1.json",
            // P19-C 第六批：D6 题型补齐（多选/填空/匹配/排序）
            "content/d6-multi-v1.json",
            "content/d6-fill-v1.json",
            "content/d6-pairs-v1.json",
            "content/d6-order-v1.json",
            // P19-C 第七批：拉齐题型覆盖（D6 的 C7/C8/C9 + D2 的 C5/C6）
            "content/d6-codefill-v1.json",
            "content/d6-codeout-v1.json",
            "content/d6-scenario-v1.json",
            "content/d2-pairs-v1.json",
            "content/d2-order-v1.json",
            // P19-C 第八批：补齐 D2 的 C7/C8/C9，三领域题型覆盖拉平
            "content/d2-codefill-v1.json",
            "content/d2-codeout-v1.json",
            "content/d2-scenario-v1.json",
            // P27 检定解锁：补卡包（只带新卡、挂既有 KP，让 626 个 KP 全部凑得出 2 道检定题）
            "content/d2-supp-a-v1.json",
            "content/d2-supp-b-v1.json",
            "content/d2-supp-c-v1.json",
            "content/d2-supp-d-v1.json",
            "content/d3-supp-a-v1.json",
            "content/d3-supp-b-v1.json",
            "content/d3-supp-c-v1.json",
            "content/d3-supp-d-v1.json",
            "content/d3-supp-e-v1.json",
            "content/d6-supp-a-v1.json",
            "content/d6-supp-b-v1.json",
            "content/d6-supp-c-v1.json",
            "content/d6-supp-d-v1.json",
            "content/d6-supp-e-v1.json",
            // P28 内容横向扩量：五个新领域（设计 4.1 八大主干补齐）+ 全库 1000+ KP
            "content/d1-python-v1.json",
            "content/d1-jsts-v1.json",
            "content/d1-paradigms-v1.json",
            "content/d4-htmlcss-v1.json",
            "content/d4-browser-v1.json",
            "content/d4-frameworks-v1.json",
            "content/d5-webapi-v1.json",
            "content/d5-mq-cache-v1.json",
            "content/d5-distributed-v1.json",
            "content/d7-git-v1.json",
            "content/d7-linux-docker-v1.json",
            "content/d7-cicd-test-v1.json",
            "content/d8-websec-v1.json",
            "content/d8-crypto-v1.json",
            "content/d8-privacy-v1.json",
            // P43 检定 3 题局：给全库 1006 个 KP 各补第 3 张卡（题型锚定 KP 能力目标语句），
            // 使 ExamPlanner 的 limit=3 真正凑得满。必须排在全部定义包之后——补卡包只挂不存在 KP 会导入失败。
            "content/d1-supp3-v1.json",
            "content/d2-supp3-v1.json",
            "content/d3-supp3-v1.json",
            "content/d4-supp3-v1.json",
            "content/d5-supp3-v1.json",
            "content/d6-supp3-v1.json",
            "content/d7-supp3-v1.json",
            "content/d8-supp3-v1.json"
        )
    }

    private suspend fun importContent(assetPath: String) {
        val json = context.assets.open(assetPath).bufferedReader().use { it.readText() }
        importer.import(json) // 已导入则自动跳过
    }

    private suspend fun initPlayer() {
        if (gameDao.playerState() == null) gameDao.upsertPlayerState(PlayerStateEntity())
        if (gameDao.currency() == null) gameDao.upsertCurrency(CurrencyEntity())
    }

    /** 名士主表 + 默认已拥有进度（前 4 名赠送，保证编队/战斗可用）+ 擅长 KP 交叉表。 */
    private suspend fun initScholars() {
        scholarDao.upsertScholars(StaticContent.scholars.map { it.toEntity() })
        listOf("sch_net", "sch_os", "sch_arch", "sch_ml").forEach { id ->
            if (scholarDao.progress(id) == null) {
                scholarDao.upsertProgressOne(ScholarProgressEntity(scholarId = id, owned = true))
            }
        }
        // P19 修复：原先 scholar_kp 交叉表在生产代码零写入，导致 GrowScholarUseCase.evolveStar
        // 取不到擅长 KP、恒返回「该名士尚未绑定知识点」——设计里唯一涨战力的路径实际不可用。
        // 这里按 StaticContent 的 kpIds 幂等落库（REPLACE，重复调用无副作用）。
        scholarDao.upsertScholarKps(
            StaticContent.scholars.flatMap { s ->
                s.kpIds.map { kpId -> ScholarKpEntity(scholarId = s.id, kpId = kpId) }
            }
        )
    }

    /** 全部卡池首启落库且恒开放（P1-11：无任何锁）。 */
    private suspend fun initPools() {
        scholarDao.upsertPools(StaticContent.allPools.map { it.toEntity() })
        // P29：整体替换池成员（旧实现逐池 upsert 只增不删，领域池配置变化后旧成员永久残留）
        scholarDao.replaceAllPoolScholars(
            StaticContent.allPools.flatMap { pool ->
                pool.members.map { it.toEntity(pool.id) }
            }
        )
    }
}
