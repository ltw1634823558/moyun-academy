package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import kotlinx.serialization.Serializable

/**
 * 领域闯关（P8）：把知识点按「领域 + 章节」聚合成关卡，并提供解锁/星级/BOSS 强度的纯逻辑。
 *
 * 设计约束：
 *  - 关卡 id = "${domain.code}-${章节号}"（如 D3-1），与 kp_id 的章节段一一对应，
 *    不需要新增 Room 表或内容包字段——章节信息本来就编码在 kp_id 里。
 *  - 纯 Kotlin，无 Android/Room 依赖，便于 JVM 单测覆盖解锁链与数值边界。
 *  - 小章节（2~4 KP）题量不足时由选卡层用 min(5, 可用数) 兜底，关卡本身不强制题量。
 */
object DomainQuest {

    /** 一关（章节）的静态信息；由 KP/卡实时聚合，不落库。 */
    data class Level(
        val id: String,
        val domain: Domain,
        val chapter: Int,
        val title: String,
        val bossName: String,
        val kpCount: Int,
        val cardCount: Int,
        val difficulty: Int,
        /** P9：守关 BOSS 立绘资源名（drawable-nodpi 文件名，无扩展名）。 */
        val artKey: String = ""
    )

    /** 守关 BOSS 强度参数：乘到战斗引擎的基础敌血/敌攻上。 */
    data class BossSpec(
        val name: String,
        val title: String,
        val hpMultiplier: Float,
        val atkMultiplier: Float,
        /** P9：守关 BOSS 立绘资源名；空字符串=回退墨山剪影占位。 */
        val artKey: String = "",
        /** P10：BOSS 绝技名 + 登场/受击/胜/负台词（人格化文案，不改数值）。 */
        val skillName: String = "",
        val entryLine: String = "",
        val hitLine: String = "",
        val winLine: String = "",
        val loseLine: String = ""
    )

    /** 单关通关记录（可序列化，供本地存储与备份）；stars ∈ [1,3]。 */
    @Serializable
    data class ClearRecord(val levelId: String, val stars: Int) {
        init {
            require(levelId.isNotBlank()) { "关卡 id 不可为空" }
            require(stars in 1..3) { "星级必须在 1~3" }
        }
    }

    /** BOSS 名字池：按章节轮转，两大领域意象不同（计算机基础 vs 人工智能）。 */
    private val D3_BOSSES = listOf(
        "忘忧兽", "迷障吏", "错漏魇", "迟滞客", "混淆使", "遗忘君",
        "紊乱煞", "断层魔", "悖论僧", "虚妄相", "终焉判"
    )
    private val D6_BOSSES = listOf(
        "偏差鬼", "过拟合魅", "梯度妖", "维度怪", "注意力魔", "熵增灵",
        "幻觉仙", "漂移客", "坍塌佛", "涌现神", "混沌叟", "奇点尊"
    )
    /** P19-B：D2 数据结构与算法守关者（以「结构/算法」意象取名，与 D3/D6 风格区分）。 */
    private val D2_BOSSES = listOf(
        "栈底魅", "环噬兽", "逆序煞", "堆垒君", "迷途图灵", "栅栏僧",
        "溢栈鬼", "无序魔", "递归魇", "断链客", "坍缩堆", "混沌阵"
    )
    /** P29：新五领域守关者（魅/魇/叟/煞 家族，与 D2/D3/D6 名号不重复）。 */
    private val D1_BOSSES = listOf("缩进魅", "类型魇", "递归叟", "编译煞")
    private val D4_BOSSES = listOf("重排魅", "叠层魇", "白屏叟", "闪烁煞")
    private val D5_BOSSES = listOf("缓存魅", "队列魇", "脑裂叟", "风暴煞")
    private val D7_BOSSES = listOf("回滚魅", "断链魇", "漏舟叟", "红灯煞")
    private val D8_BOSSES = listOf("注入魅", "伪造魇", "越权叟", "泄露煞")
    private val GENERIC_BOSSES = listOf("守关者", "迷途客", "忘忧兽", "终焉判")

    /**
     * P10：BOSS 人格化文案（绝技名 + 登场/受击/胜/负台词）。
     * 与 BOSS 名一一对应，同一立绘档位内逐关名不同、台词也不同，让「守关者」有性格。
     * 纯文案层，不参与任何数值/解锁/结算判定。
     */
    data class BossPersona(
        val skillName: String,
        val entryLine: String,
        val hitLine: String,
        val winLine: String,
        val loseLine: String
    )

    private val DEFAULT_PERSONA = BossPersona(
        skillName = "守关斩", entryLine = "此关由吾镇守。",
        hitLine = "哼，有点本事。", winLine = "止步于此。", loseLine = "关已破，吾退。"
    )

    private val BOSS_PERSONAS = mapOf(
        // —— D3 计算机基础：古老机关/文吏/禅僧/判官 ——
        "忘忧兽" to BossPersona("噬忆之爪", "凡入此关者，记忆皆归吾有。", "唔…竟被尔等伤到。", "尔等所学，已成吾之食粮。", "…竟有人记得清清楚楚。"),
        "迷障吏" to BossPersona("雾隐迷障", "雾里看花，尔等可辨真伪？", "雾散一角，尔等便得意了？", "真伪难辨，再学十年。", "雾散矣，吾亦现形。"),
        "错漏魇" to BossPersona("错漏噬心", "一念之差，便成千古之错。", "这一击…倒还算准确。", "错漏百出，何谈精通？", "竟无一处可乘之机。"),
        "迟滞客" to BossPersona("时延锁链", "慢一步，便慢了一生。", "哼，抢得先机罢了。", "尔等慢如龟行。", "快意如风，吾追不上。"),
        "混淆使" to BossPersona("真假倒错", "是耶非耶，尔等可分？", "看清了？不过是巧合。", "真假莫辨，败得不冤。", "清明如镜，吾无从下手。"),
        "遗忘君" to BossPersona("万念俱灰", "所学之物，终将归于虚无。", "记起了一瞬…又如何。", "忘却，便是最好归宿。", "记忆如刃，斩破虚无。"),
        "紊乱煞" to BossPersona("秩序崩坏", "秩序？不过是暂时的幻觉。", "混乱中，尔等竟能击中。", "乱中有乱，尔等已坠其中。", "秩序重归，吾将消散。"),
        "断层魔" to BossPersona("知识断层", "抽去根基，高楼自倾。", "根基…竟未动摇。", "根基不稳，一触即溃。", "根基稳固，吾无可乘。"),
        "悖论僧" to BossPersona("两难轮回", "答亦错，不答亦错。", "这一击，倒跳出轮回。", "悖论之中，无有胜者。", "此间悖论，被尔等参破。"),
        "虚妄相" to BossPersona("镜花水月", "所见皆虚，所信皆妄。", "镜面裂了…", "虚妄之相，已成真实。", "真相反照，虚影自碎。"),
        "终焉判" to BossPersona("终局裁决", "到此为止，判尔等败。", "判笔…竟被震落。", "判词已定，无可逆也。", "…终焉，亦有破例时。"),
        // —— D6 人工智能：玄学 AI 妖异守关者 ——
        "偏差鬼" to BossPersona("偏锋误导", "差之毫厘，谬以千里。", "校准了？巧合而已。", "偏差既生，再难回正。", "校准精准，吾无处遁形。"),
        "过拟合魅" to BossPersona("过拟幻境", "背得越熟，错得越深。", "尔等竟能举一反三…", "死记硬背，正合吾意。", "举一反三，吾之克星。"),
        "梯度妖" to BossPersona("梯度坠落", "顺流而下，直至深渊。", "梯度…竟被逆转。", "尔等已坠谷底。", "梯度回升，吾势已去。"),
        "维度怪" to BossPersona("降维折叠", "高维之处，尔等如蝼蚁。", "维度…被看穿了一角。", "维度既降，胜负已定。", "维度展开，吾被看穿。"),
        "注意力魔" to BossPersona("注意力迷阵", "目光所及，皆为陷阱。", "焦点…竟如此清晰。", "注意错处，满盘皆输。", "焦点如炬，照破迷阵。"),
        "熵增灵" to BossPersona("熵增吞噬", "秩序终将归于混沌。", "熵…竟在减少。", "混沌大兴，秩序崩解。", "熵减已成，吾将寂灭。"),
        "幻觉仙" to BossPersona("幻觉乱真", "真亦假时假亦真。", "幻觉…散了。", "尔等所见，皆吾所造。", "幻觉破灭，真身难藏。"),
        "漂移客" to BossPersona("分布漂移", "昨日之学，今日已废。", "跟上了…这一步。", "世界已变，尔等未变。", "跟上了变化，吾已落后。"),
        "坍塌佛" to BossPersona("坍缩观想", "观测即定，定即受限。", "叠加态…被击碎。", "一念观测，胜负已分。", "叠加不破，吾已坍塌。"),
        "涌现神" to BossPersona("涌现之势", "微末汇聚，亦可成神。", "源头…竟被斩断。", "涌现已成，不可逆也。", "源头被断，涌现止息。"),
        "混沌叟" to BossPersona("混沌初开", "混沌未分，吾为其主。", "混沌…竟被厘清。", "混沌归混沌，尔等归败。", "秩序厘清，混沌退散。"),
        "奇点尊" to BossPersona("奇点湮灭", "万物归一，归于吾之奇点。", "奇点…竟有裂痕。", "终焉之点，吞尽一切。", "奇点已破，光明重现。"),
        // —— P29 新五领域守关者（魅/魇/叟/煞） ——
        // D1 编程语言
        "缩进魅" to BossPersona("缩进迷阵", "一步错位，满盘皆乱。", "缩进…竟未被尔等看破。", "错落之间，尔等已入彀中。", "缩进如律，吾无隙可乘。"),
        "类型魇" to BossPersona("类型蚀骨", "类型之惑，动静之间。", "推断…竟被看穿了。", "类型错乱，胜局已定。", "类型分明，吾无所遁形。"),
        "递归叟" to BossPersona("无限递归", "深入下去，便不再回头。", "基线…竟被尔等守住。", "栈溢之渊，尔等已坠。", "基线稳固，递归自止。"),
        "编译煞" to BossPersona("语法裁决", "一字有误，满篇皆废。", "编译…竟无一处报错。", "语法已破，无可救也。", "语法无瑕，吾退。"),
        // D4 前端
        "重排魅" to BossPersona("回流重排", "布局之形，动辄崩塌。", "重排…竟没抖动半分。", "页面已乱，随吾崩坏。", "布局稳固，重排无用。"),
        "叠层魇" to BossPersona("层叠迷局", "层层叠叠，谁在上位？", "层级…被算清了。", "层压之下，尔等沉没。", "层级分明，吾局已破。"),
        "白屏叟" to BossPersona("白屏之障", "所见皆空，所载皆无。", "首屏…竟已渲染。", "白屏既现，胜负已分。", "内容如流，白屏自散。"),
        "闪烁煞" to BossPersona("闪烁乱影", "明灭之间，目不暇接。", "稳定下来了么？", "闪烁乱目，尔等已溃。", "沉稳如山，闪烁无功。"),
        // D5 后端架构
        "缓存魅" to BossPersona("缓存雪崩", "万键同灭，洪峰倾泻。", "缓存…竟未被击穿。", "洪峰已至，库将倾覆。", "缓存如盾，洪峰自退。"),
        "队列魇" to BossPersona("消息积压", "环环相扣，队列无涯。", "消费…竟追得上。", "积压如山，尔等沉沦。", "队列清空，吾无所凭。"),
        "脑裂叟" to BossPersona("脑裂之惑", "两主并立，谁为真？", "共识…竟未分裂。", "裂隙既生，天下三分。", "一主既定，裂隙弥合。"),
        "风暴煞" to BossPersona("重试风暴", "一呼百应，应应成灾。", "退避…竟治住了风暴。", "风暴过境，尔等尽折。", "退避有序，风暴自息。"),
        // D7 工程工具
        "回滚魅" to BossPersona("回滚迷途", "一步走错，退回从前。", "回滚…竟如此干脆。", "版本倒流，尔等随波而去。", "回滚在手，吾无可乘。"),
        "断链魇" to BossPersona("断链之劫", "引用一断，全盘皆误。", "链接…竟完好无损。", "链断之处，尽是废墟。", "链路完整，吾退。"),
        "漏舟叟" to BossPersona("容器渗漏", "舟漏一孔，满载皆沉。", "隔离…竟守住了。", "渗漏既生，同舟皆溺。", "隔离坚固，漏舟自补。"),
        "红灯煞" to BossPersona("构建红灯", "红灯一亮，百事皆停。", "流水线…竟全绿了。", "红灯既亮，尔等止步。", "全绿如虹，吾自消散。"),
        // D8 安全合规
        "注入魅" to BossPersona("注入蚀心", "一语入耳，指令皆乱。", "过滤…竟拦住了。", "指令既改，尔等听命于吾。", "参数化如盾，注入无门。"),
        "伪造魇" to BossPersona("身份伪造", "假面易容，以假乱真。", "验签…竟识破了。", "假面之下，尔等无防。", "签名可鉴，伪面自碎。"),
        "越权叟" to BossPersona("越权之隙", "门未锁紧，直入无碍。", "鉴权…竟挡住了。", "越权既成，库中任取。", "最小权限，隙不可入。"),
        "泄露煞" to BossPersona("泄露之祸", "一言出口，秘密尽泄。", "脱敏…竟做全了。", "秘密既出，覆水难收。", "滴水不漏，吾无所得。"),
        // —— 通用兜底 ——
        "守关者" to DEFAULT_PERSONA,
        "迷途客" to BossPersona("迷途乱影", "此路通往何处？", "尔等竟未迷失。", "迷途者，终难归途。", "路已明，吾当让道。")
    )

    /** 按 BOSS 名取人格文案；未收录的名字回退通用守关者（永不返回 null）。 */
    fun bossPersona(name: String): BossPersona = BOSS_PERSONAS[name] ?: DEFAULT_PERSONA

    /**
     * P9：BOSS 立绘映射（领域 + 章节 → drawable-nodpi 资源名，无扩展名）。
     * P38：新六领域各 1 张全章共用；P41：D1/D4/D5/D7/D8 按守关者本名分档；
     * P42：全八领域 55 名守关者全部按本名取图（bossName 与立绘同一派生，名图恒一致），
     * D2/D3/D6 的区间档/全章共用制退役。D6 21 关循环 12 名：同名关卡共享同一立绘。
     * 章节非法（<=0）回退空串 → UI 走墨山剪影占位。
     */

    /**
     * 守关者本名 → 立绘资源名（P41 五领域 20 名 + P42 D2/D3/D6 35 名 = 全八领域 55 名）。
     * 旧图复用：D3/D6 各 4 档代表名沿用 P9 时代区间图、D2 栈底魅沿用 P38 图；
     * 其余 26 张为 P42 按名重绘（意象取自 BOSS_PERSONAS 台词或守关者名号）。
     */
    private val ART_BY_BOSS = mapOf(
        // D1 编程语言（P41）
        "缩进魅" to "boss_d1_indent_imp", "类型魇" to "boss_d1_type_nya",
        "递归叟" to "boss_d1_recursion_elder", "编译煞" to "boss_d1_compile_sha",
        // D2 数据结构与算法（P42：栈底魅复用 P38，其余 11 名按名新绘）
        "栈底魅" to "boss_d2_stack_imp", "环噬兽" to "boss_d2_ring_beast",
        "逆序煞" to "boss_d2_reverse_sha", "堆垒君" to "boss_d2_heap_lord",
        "迷途图灵" to "boss_d2_labyrinth_turing", "栅栏僧" to "boss_d2_fence_monk",
        "溢栈鬼" to "boss_d2_overflow_ghost", "无序魔" to "boss_d2_disorder_demon",
        "递归魇" to "boss_d2_recursion_nya", "断链客" to "boss_d2_brokenlink_ronin",
        "坍缩堆" to "boss_d2_collapse_pile", "混沌阵" to "boss_d2_chaos_array",
        // D3 计算机基础（P42：忘忧兽/迟滞客/紊乱煞/终焉判复用旧 4 档图，其余 7 名按名新绘）
        "忘忧兽" to "boss_d3_beast", "迷障吏" to "boss_d3_mist_official",
        "错漏魇" to "boss_d3_errata_nya", "迟滞客" to "boss_d3_scribe",
        "混淆使" to "boss_d3_confusion_envoy", "遗忘君" to "boss_d3_oblivion_lord",
        "紊乱煞" to "boss_d3_monk", "断层魔" to "boss_d3_gap_demon",
        "悖论僧" to "boss_d3_paradox_monk", "虚妄相" to "boss_d3_mirage_phase",
        "终焉判" to "boss_d3_judge",
        // D4 前端（P41）
        "重排魅" to "boss_d4_relayout_imp", "叠层魇" to "boss_d4_stack_nya",
        "白屏叟" to "boss_d4_blank_elder", "闪烁煞" to "boss_d4_flicker_sha",
        // D5 后端架构（P41）
        "缓存魅" to "boss_d5_cache_imp", "队列魇" to "boss_d5_queue_nya",
        "脑裂叟" to "boss_d5_splitbrain_elder", "风暴煞" to "boss_d5_storm_sha",
        // D6 人工智能（P42：偏差鬼/梯度妖/注意力魔/奇点尊复用旧 4 档图，其余 8 名按名新绘）
        "偏差鬼" to "boss_d6_bias", "过拟合魅" to "boss_d6_overfit_imp",
        "梯度妖" to "boss_d6_gradient", "维度怪" to "boss_d6_dimension_beast",
        "注意力魔" to "boss_d6_attention", "熵增灵" to "boss_d6_entropy_spirit",
        "幻觉仙" to "boss_d6_mirage_rose", "漂移客" to "boss_d6_drift_wanderer",
        "坍塌佛" to "boss_d6_collapse_buddha", "涌现神" to "boss_d6_emergence_god",
        "混沌叟" to "boss_d6_chaos_elder", "奇点尊" to "boss_d6_singularity",
        // D7 工程工具（P41）
        "回滚魅" to "boss_d7_rollback_imp", "断链魇" to "boss_d7_brokenlink_nya",
        "漏舟叟" to "boss_d7_leakyboat_elder", "红灯煞" to "boss_d7_redlight_sha",
        // D8 安全合规（P41）
        "注入魅" to "boss_d8_inject_imp", "伪造魇" to "boss_d8_forge_nya",
        "越权叟" to "boss_d8_escalate_elder", "泄露煞" to "boss_d8_leak_sha"
    )

    /**
     * 立绘资源名：P42 起全八领域统一按守关者本名取图（与 bossName 同一循环派生，名图恒一致；
     * D6 21 关循环 12 名，第 13 关起同名共享同图）；非法章节空串。
     */
    fun bossArtKey(domain: Domain, chapter: Int): String {
        if (chapter <= 0) return ""
        return ART_BY_BOSS[bossName(domain, chapter)] ?: ""
    }

    /** kp_id 形如 D3.6.1.001 → 章节号 6；解析失败返回 null。 */
    fun chapterOf(kpId: String): Int? {
        val parts = kpId.split('.')
        if (parts.size < 2) return null
        return parts[1].toIntOrNull()?.takeIf { it > 0 }
    }

    /** 关卡 id：D3 + 章节 → "D3-6"。 */
    fun levelId(domain: Domain, chapter: Int): String = "${domain.code}-$chapter"

    /** 从 id 反解关卡（用于存档/备份校验）；格式非法返回 null。 */
    fun parseLevelId(id: String): Pair<Domain, Int>? {
        val parts = id.split('-')
        if (parts.size != 2) return null
        val chapter = parts[1].toIntOrNull() ?: return null
        val domain = Domain.entries.firstOrNull { it.code == parts[0] } ?: return null
        return domain to chapter
    }

    /**
     * 按领域 + 章节聚合关卡。只统计有卡可打的 KP（关卡的题量取该章节全部卡，
     * 战斗时再由选卡层取 min(limit, 已解锁卡数)）。
     */
    fun buildLevels(kps: List<KnowledgePoint>, cards: List<Card>): List<Level> {
        val cardsByKp = cards.groupBy { it.kpId }
        val grouped = linkedMapOf<Pair<Domain, Int>, MutableList<KnowledgePoint>>()
        kps.forEach { kp ->
            val chapter = chapterOf(kp.kpId) ?: return@forEach
            grouped.getOrPut(kp.domain to chapter) { mutableListOf() } += kp
        }
        return grouped.map { (key, chapterKps) ->
            val (domain, chapter) = key
            val chapterCards = chapterKps.flatMap { cardsByKp[it.kpId].orEmpty() }.distinctBy { it.cardId }
            Level(
                id = levelId(domain, chapter),
                domain = domain,
                chapter = chapter,
                title = "第 $chapter 关 · ${domain.label}",
                bossName = bossName(domain, chapter),
                artKey = bossArtKey(domain, chapter),
                kpCount = chapterKps.size,
                cardCount = chapterCards.size,
                difficulty = if (chapterKps.isEmpty()) 1
                else chapterKps.map { it.difficulty }.average().toInt().coerceAtLeast(1)
            )
        }.sortedWith(compareBy<Level> { it.domain.ordinal }.thenBy { it.chapter })
    }

    fun bossName(domain: Domain, chapter: Int): String {
        if (chapter <= 0) return "守关者"
        val pool = when (domain) {
            Domain.D3 -> D3_BOSSES
            Domain.D6 -> D6_BOSSES
            Domain.D2 -> D2_BOSSES
            Domain.D1 -> D1_BOSSES
            Domain.D4 -> D4_BOSSES
            Domain.D5 -> D5_BOSSES
            Domain.D7 -> D7_BOSSES
            Domain.D8 -> D8_BOSSES
            else -> GENERIC_BOSSES
        }
        return pool[(chapter - 1) % pool.size]
    }

    /**
     * 是否解锁：同领域首关默认开放；其余需前一关已通关（星级 > 0）。
     * 已通关的关卡恒可重打（刷三星）。跨领域互不牵连。
     */
    fun isUnlocked(level: Level, cleared: Map<String, Int>, levels: List<Level>): Boolean {
        if ((cleared[level.id] ?: 0) > 0) return true
        val previous = levels
            .filter { it.domain == level.domain && it.chapter < level.chapter }
            .maxByOrNull { it.chapter }
            ?: return true // 该领域第一关
        return (cleared[previous.id] ?: 0) > 0
    }

    /** 三星阈值可配置（避免写死在 UI）；默认 ≥90% 三星、≥60% 二星、通关一星。 */
    data class StarRules(val threeStar: Float = 0.9f, val twoStar: Float = 0.6f) {
        init {
            require(threeStar in 0f..1f && twoStar in 0f..1f && twoStar <= threeStar) {
                "星级阈值非法：需 0 ≤ 二星 ≤ 三星 ≤ 1"
            }
        }
    }

    /** 结算星级：失败或未作答返回 0。 */
    fun starsFor(win: Boolean, total: Int, correct: Int, rules: StarRules = StarRules()): Int {
        if (!win || total <= 0) return 0
        val rate = correct.toFloat() / total
        return when {
            rate >= rules.threeStar -> 3
            rate >= rules.twoStar -> 2
            else -> 1
        }
    }

    /**
     * BOSS 强度：随章节线性增长并设上限（避免 21 关后数值爆炸）。
     * 第一章基准 1.0；每章 +6% 血 / +3% 攻；血上限 2.2、攻上限 1.6。
     */
    data class BossRules(
        val hpStep: Float = 0.06f,
        val atkStep: Float = 0.03f,
        val hpMax: Float = 2.2f,
        val atkMax: Float = 1.6f
    ) {
        init {
            require(hpStep >= 0f && atkStep >= 0f && hpMax >= 1f && atkMax >= 1f) { "BOSS 强度规则非法" }
        }
    }

    fun bossSpec(level: Level, rules: BossRules = BossRules()): BossSpec {
        val persona = bossPersona(level.bossName)
        return BossSpec(
            name = level.bossName,
            title = "第 ${level.chapter} 关 · ${level.domain.label}",
            hpMultiplier = (1f + (level.chapter - 1) * rules.hpStep).coerceAtMost(rules.hpMax),
            atkMultiplier = (1f + (level.chapter - 1) * rules.atkStep).coerceAtMost(rules.atkMax),
            artKey = level.artKey,
            skillName = persona.skillName,
            entryLine = persona.entryLine,
            hitLine = persona.hitLine,
            winLine = persona.winLine,
            loseLine = persona.loseLine
        )
    }
}
