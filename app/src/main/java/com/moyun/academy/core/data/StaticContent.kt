package com.moyun.academy.core.data

import com.moyun.academy.core.domain.SpecialistPoolRules
import com.moyun.academy.core.model.*
import kotlin.math.abs

/**
 * P0 静态内容：20 张卡 + 名士 + 单卡池，全部写在代码数组里（设计方案 P0-5/P0-8）。
 * 不依赖数据库。题目为学习向改写内容，sourceRef 标注领域来源。
 * 名士为学科拟人（Q9）：P19 扩到 20 位、P40 扩到 30 位（设计 11A.1 上限，先贤层 5 + 分支层 5 新增）。
 */
object StaticContent {

    // ------------------------------------------------------------------
    // 名士（学科拟人）—— 属性基础值由 BattleEngine 按稀有度套用，此处给技能/人设/配色种子
    // ------------------------------------------------------------------
    val scholars: List<Scholar> = listOf(
        Scholar(
            id = "sch_net", name = "织网生", title = "计算机网络", domain = Domain.D3,
            rarity = Rarity.SR, skillName = "拥塞控制", skillType = SkillType.SINGLE_TARGET,
            baseHp = 100, baseAtk = 75, baseDef = 12, crit = 0.05f, speed = 30,
            artKey = "portrait_d3_net_urbannet_sr_01", paletteSeed = 3,
            // P19：绑定擅长 KP 的二级分支（D3.3 网络），供「掌握度进化」与「知识点传记」读取真实掌握度/内容
            kpIds = listOf("D3.3.1.001", "D3.3.2.001", "D3.3.6.001", "D3.3.7.001"),
            biography = "以比特为丝、以协议为纬，织就互联之网。"
        ),
        Scholar(
            id = "sch_os", name = "调度客", title = "操作系统", domain = Domain.D3,
            rarity = Rarity.SR, skillName = "进程调度", skillType = SkillType.HEAL,
            baseHp = 100, baseAtk = 70, baseDef = 14, crit = 0.03f, speed = 35,
            artKey = "portrait_d3_os_scheduler_sr_01", paletteSeed = 7,
            kpIds = listOf("D3.2.1.001", "D3.2.2.001", "D3.2.3.001", "D3.2.4.001"),
            biography = "在时间与空间的夹缝中，为每一个进程安排栖身之所。"
        ),
        Scholar(
            id = "sch_arch", name = "冯·诺依曼", title = "计算机组成原理", domain = Domain.D3,
            rarity = Rarity.UR, skillName = "存储程序", skillType = SkillType.AREA,
            baseHp = 150, baseAtk = 115, baseDef = 20, crit = 0.08f, speed = 40,
            artKey = "portrait_d3_arch_vonneumann_ur_01", paletteSeed = 11,
            kpIds = listOf("D3.1.1.001", "D3.1.2.001", "D3.1.3.001"),
            biography = "提出存储程序思想，奠定现代计算机体系结构的先贤。（史料：公开百科）"
        ),
        Scholar(
            id = "sch_llm", name = "观机者", title = "大语言模型", domain = Domain.D6,
            rarity = Rarity.SSR, skillName = "注意力机制", skillType = SkillType.SINGLE_TARGET,
            baseHp = 120, baseAtk = 95, baseDef = 16, crit = 0.06f, speed = 45,
            artKey = "portrait_d6_llm_attention_ssr_01", paletteSeed = 17,
            kpIds = listOf("D6.3.1.001", "D6.3.2.001", "D6.3.3.001", "D6.3.4.001"),
            biography = "于海量词元之间捕捉关联，窥见语言背后的概率星辰。"
        ),
        Scholar(
            id = "sch_ml", name = "格物生", title = "机器学习", domain = Domain.D6,
            rarity = Rarity.R, skillName = "梯度下降", skillType = SkillType.SUPPORT,
            baseHp = 80, baseAtk = 55, baseDef = 8, crit = 0.02f, speed = 25,
            artKey = "portrait_d6_ml_gradient_r_01", paletteSeed = 23,
            kpIds = listOf("D6.1.1.001", "D6.1.2.001", "D6.1.3.001", "D6.1.5.001"),
            biography = "以数据为壤、以损失为尺，一步步走向最优。"
        ),
        Scholar(
            id = "sch_agent", name = "御灵者", title = "智能体", domain = Domain.D6,
            rarity = Rarity.SSR, skillName = "工具调用", skillType = SkillType.SHIELD,
            baseHp = 120, baseAtk = 90, baseDef = 16, crit = 0.05f, speed = 50,
            artKey = "portrait_d6_agent_tooluse_ssr_01", paletteSeed = 29,
            kpIds = listOf("D6.6.1.001", "D6.6.2.001", "D6.6.3.001", "D6.6.4.001"),
            biography = "感知、规划、行动，以工具为器，自主完成目标。"
        ),
        // ---------- P19-B2：D2 数据结构与算法（学科拟人）----------
        Scholar(
            id = "sch_algo", name = "算筹生", title = "数据结构与算法", domain = Domain.D2,
            rarity = Rarity.SSR, skillName = "分治合流", skillType = SkillType.AREA,
            baseHp = 125, baseAtk = 98, baseDef = 15, crit = 0.07f, speed = 48,
            // P38：AI 立绘到位（21A.4：只填 artKey + 资源入 drawable-nodpi，零 UI 改动）
            artKey = "portrait_d2_algo_divide_ssr_01", paletteSeed = 33,
            // 绑定 D2 复杂度与线性结构主干（均为已发布内容包中的真实 KP）
            kpIds = listOf("D2.1.1.001", "D2.1.2.001", "D2.2.1.001", "D2.2.5.001"),
            biography = "以数为筹、以序为骨，于千变万化的结构中寻一条更短的路。"
        ),
        Scholar(
            id = "sch_tree", name = "扶木客", title = "树与图论", domain = Domain.D2,
            rarity = Rarity.SR, skillName = "层序遍历", skillType = SkillType.SINGLE_TARGET,
            baseHp = 105, baseAtk = 76, baseDef = 13, crit = 0.04f, speed = 38,
            artKey = "portrait_d2_tree_traverse_sr_01", paletteSeed = 37, // P38：AI 立绘到位
            kpIds = listOf("D2.3.1.001", "D2.3.2.001", "D2.4.1.001", "D2.4.2.001"),
            biography = "根扎于地，枝伸向天；一层一层，把散落的节点连成脉络。"
        ),
        // ---------- P29：八领域拟人补全（设计 11A.1「20–30 位」下限达成）----------
        // 先贤层（UR/SSR，考据要求：只写公开可信的定性表述，不编造事迹）
        Scholar(
            id = "sch_turing", name = "图灵", title = "计算理论", domain = Domain.D1,
            rarity = Rarity.UR, skillName = "判定机", skillType = SkillType.SINGLE_TARGET,
            baseHp = 150, baseAtk = 112, baseDef = 19, crit = 0.08f, speed = 42,
            artKey = "portrait_d1_theory_turing_ur_01", paletteSeed = 41, // P38
            kpIds = listOf("D1.3.3.001", "D1.3.3.002", "D1.3.5.004", "D1.3.5.006"),
            biography = "提出图灵机与可计算性概念，奠定计算理论的先贤。（史料：公开百科）"
        ),
        Scholar(
            id = "sch_dijkstra", name = "Dijkstra", title = "最短路径", domain = Domain.D2,
            rarity = Rarity.UR, skillName = "松弛求径", skillType = SkillType.AREA,
            baseHp = 148, baseAtk = 118, baseDef = 18, crit = 0.09f, speed = 44,
            artKey = "portrait_d2_graph_dijkstra_ur_01", paletteSeed = 47, // P38
            kpIds = listOf("D2.4.5.001", "D2.11.18.001", "D2.4.2.001", "D2.10.11.001"),
            biography = "提出 Dijkstra 最短路算法并倡导结构化编程的先贤。（史料：公开百科）"
        ),
        // D1 编程语言与语法
        Scholar(
            id = "sch_python", name = "蛇书生", title = "Python 语言", domain = Domain.D1,
            rarity = Rarity.SR, skillName = "装饰器", skillType = SkillType.SUPPORT,
            baseHp = 102, baseAtk = 72, baseDef = 13, crit = 0.04f, speed = 36,
            artKey = "portrait_d1_lang_python_sr_01", paletteSeed = 43, // P38
            kpIds = listOf("D1.1.1.001", "D1.1.2.001", "D1.1.3.001", "D1.1.4.003"),
            biography = "以缩进为律、以鸭子为形，一卷蛇书写尽动态之力。"
        ),
        // D4 前端开发
        Scholar(
            id = "sch_weaver", name = "织锦匠", title = "界面与样式", domain = Domain.D4,
            rarity = Rarity.SR, skillName = "层叠织锦", skillType = SkillType.SHIELD,
            baseHp = 104, baseAtk = 71, baseDef = 14, crit = 0.04f, speed = 33,
            artKey = "portrait_d4_ui_style_sr_01", paletteSeed = 51, // P38
            kpIds = listOf("D4.1.1.002", "D4.1.2.001", "D4.1.2.002", "D4.1.1.004"),
            biography = "以盒为框、以层为锦，把内容织成千屏千面。"
        ),
        Scholar(
            id = "sch_browser", name = "观澜者", title = "浏览器原理", domain = Domain.D4,
            rarity = Rarity.SSR, skillName = "渲染流水", skillType = SkillType.AREA,
            baseHp = 122, baseAtk = 92, baseDef = 16, crit = 0.06f, speed = 46,
            artKey = "portrait_d4_browser_render_ssr_01", paletteSeed = 53, // P38
            kpIds = listOf("D4.2.1.001", "D4.2.2.001", "D4.2.3.003", "D4.2.5.001"),
            biography = "观字节之澜、解渲染之序，让万象在一屏之间各安其位。"
        ),
        // D5 后端与架构
        Scholar(
            id = "sch_api", name = "契约官", title = "Web 与 API", domain = Domain.D5,
            rarity = Rarity.SSR, skillName = "幂等契约", skillType = SkillType.SINGLE_TARGET,
            baseHp = 121, baseAtk = 94, baseDef = 16, crit = 0.06f, speed = 47,
            artKey = "portrait_d5_api_contract_ssr_01", paletteSeed = 57, // P38
            kpIds = listOf("D5.1.1.001", "D5.1.1.002", "D5.1.3.001", "D5.1.2.001"),
            biography = "立约于接口、守信于语义，一言既出，四海可依。"
        ),
        Scholar(
            id = "sch_mq", name = "衔环使", title = "消息与缓存", domain = Domain.D5,
            rarity = Rarity.SR, skillName = "削峰填谷", skillType = SkillType.SUPPORT,
            baseHp = 103, baseAtk = 73, baseDef = 13, crit = 0.04f, speed = 34,
            artKey = "portrait_d5_mq_cache_sr_01", paletteSeed = 59, // P38
            kpIds = listOf("D5.2.3.001", "D5.2.2.001", "D5.2.1.001", "D5.2.3.002"),
            biography = "衔消息之环、缓万流之峰，让洪峰过境而城池不溃。"
        ),
        Scholar(
            id = "sch_dist", name = "分野君", title = "分布式系统", domain = Domain.D5,
            rarity = Rarity.SR, skillName = "一致之约", skillType = SkillType.SHIELD,
            baseHp = 106, baseAtk = 74, baseDef = 14, crit = 0.04f, speed = 32,
            artKey = "portrait_d5_distributed_sr_01", paletteSeed = 61, // P38
            kpIds = listOf("D5.3.2.001", "D5.3.1.001", "D5.3.3.001", "D5.3.4.001"),
            biography = "分野而治、以约成序，在千机万节点间立下一致之盟。"
        ),
        // D7 工程化与工具链
        Scholar(
            id = "sch_git", name = "溯洄生", title = "版本与协作", domain = Domain.D7,
            rarity = Rarity.R, skillName = "分支回溯", skillType = SkillType.SUPPORT,
            baseHp = 82, baseAtk = 56, baseDef = 9, crit = 0.02f, speed = 26,
            artKey = "portrait_d7_git_flow_r_01", paletteSeed = 63, // P38
            kpIds = listOf("D7.1.1.002", "D7.1.2.001", "D7.1.1.003", "D7.1.4.003"),
            biography = "溯提交之流、回时间之河，一念可复昨日之代码。"
        ),
        Scholar(
            id = "sch_ops", name = "驭舟客", title = "系统与容器", domain = Domain.D7,
            rarity = Rarity.SR, skillName = "编排调度", skillType = SkillType.HEAL,
            baseHp = 101, baseAtk = 70, baseDef = 13, crit = 0.03f, speed = 35,
            artKey = "portrait_d7_ops_docker_sr_01", paletteSeed = 65, // P38
            kpIds = listOf("D7.2.3.001", "D7.2.1.002", "D7.2.4.001", "D7.2.2.002"),
            biography = "驭容器之舟、调进程之帆，载应用渡环境之海。"
        ),
        // D8 安全与合规
        Scholar(
            id = "sch_sec", name = "守御者", title = "Web 安全", domain = Domain.D8,
            rarity = Rarity.SSR, skillName = "纵深防线", skillType = SkillType.SHIELD,
            baseHp = 124, baseAtk = 91, baseDef = 17, crit = 0.05f, speed = 43,
            artKey = "portrait_d8_websec_guard_ssr_01", paletteSeed = 67, // P38
            kpIds = listOf("D8.1.1.001", "D8.1.1.002", "D8.1.2.001", "D8.1.3.001"),
            biography = "层层设防、步步为营，以最小权限守住每一处入口。"
        ),
        Scholar(
            id = "sch_crypto", name = "铭契者", title = "密码与认证", domain = Domain.D8,
            rarity = Rarity.SR, skillName = "签名封印", skillType = SkillType.SINGLE_TARGET,
            baseHp = 105, baseAtk = 75, baseDef = 13, crit = 0.05f, speed = 37,
            artKey = "portrait_d8_crypto_seal_sr_01", paletteSeed = 69, // P38
            kpIds = listOf("D8.2.1.004", "D8.2.1.005", "D8.2.2.001", "D8.2.3.001"),
            biography = "铭密约于钥、封信义于签，一字落印，不可抵赖。"
        ),
        // ---------- P40：名士扩容 20→30（设计 11A.1 分层：③领域先贤 5 位 + ②学科分支 5 位）----------
        // 先贤层（考据公开资料，不编造事迹；绑定 KP 按代表学科设主场）：
        Scholar(
            id = "sch_shannon", name = "香农", title = "信息论", domain = Domain.D8,
            rarity = Rarity.UR, skillName = "信息熵海", skillType = SkillType.AREA,
            baseHp = 150, baseAtk = 116, baseDef = 20, crit = 0.08f, speed = 40,
            artKey = "portrait_d8_info_shannon_ur_01", paletteSeed = 71, // P40
            kpIds = listOf("D8.2.1.001", "D8.2.1.002", "D8.2.1.003", "D8.2.2.002"),
            biography = "1948 年《通信的数学理论》创立信息论、提出「比特」；1949 年《保密系统的通信理论》奠定现代密码学。（史料：公开百科）"
        ),
        Scholar(
            id = "sch_knuth", name = "高德纳", title = "算法分析", domain = Domain.D2,
            rarity = Rarity.UR, skillName = "程序设计艺术", skillType = SkillType.SINGLE_TARGET,
            baseHp = 148, baseAtk = 118, baseDef = 19, crit = 0.08f, speed = 38,
            artKey = "portrait_d2_algoanalysis_knuth_ur_01", paletteSeed = 73, // P40
            kpIds = listOf("D2.10.1.001", "D2.10.10.001", "D2.10.11.001", "D2.10.13.001"),
            biography = "著《计算机程序设计艺术》（TAOCP），以渐近记号立「算法分析」之规，1974 年图灵奖。（史料：公开百科）"
        ),
        Scholar(
            id = "sch_ritchie", name = "Ritchie", title = "C 与 Unix", domain = Domain.D7,
            rarity = Rarity.SSR, skillName = "管道哲学", skillType = SkillType.SHIELD,
            baseHp = 122, baseAtk = 90, baseDef = 17, crit = 0.05f, speed = 42,
            artKey = "portrait_d7_unix_ritchie_ssr_01", paletteSeed = 79, // P40
            kpIds = listOf("D7.2.1.001", "D7.2.1.003", "D7.2.1.004", "D7.2.1.005"),
            biography = "与 Thompson 共创 Unix、发明 C 语言，小而专的工具以管道相接，1983 年图灵奖。（史料：公开百科）"
        ),
        Scholar(
            id = "sch_lee", name = "Berners-Lee", title = "Web 与 HTML", domain = Domain.D4,
            rarity = Rarity.SSR, skillName = "万维之链", skillType = SkillType.SUPPORT,
            baseHp = 120, baseAtk = 88, baseDef = 16, crit = 0.05f, speed = 46,
            artKey = "portrait_d4_web_lee_ssr_01", paletteSeed = 83, // P40
            kpIds = listOf("D4.1.1.001", "D4.1.1.003", "D4.1.1.005", "D4.1.2.003"),
            biography = "1989 年提出万维网（WWW），发明 HTML/HTTP/URL，让文档以超链接相连。（史料：公开百科）"
        ),
        Scholar(
            id = "sch_mccarthy", name = "McCarthy", title = "人工智能", domain = Domain.D6,
            rarity = Rarity.SSR, skillName = "达特茅斯之问", skillType = SkillType.SINGLE_TARGET,
            baseHp = 120, baseAtk = 94, baseDef = 15, crit = 0.06f, speed = 44,
            artKey = "portrait_d6_ai_mccarthy_ssr_01", paletteSeed = 89, // P40
            kpIds = listOf("D6.25.1.001", "D6.25.2.001", "D6.25.3.001", "D6.25.5.001"),
            biography = "1956 年达特茅斯会议提出「人工智能」一词，发明 LISP 语言，1971 年图灵奖。（史料：公开百科）"
        ),
        // 分支层（学科分支拟人，主场下沉到高频三级方向，R～SR）：
        Scholar(
            id = "sch_comp", name = "叠阁师", title = "前端框架与组件", domain = Domain.D4,
            rarity = Rarity.SR, skillName = "虚拟叠阁", skillType = SkillType.SHIELD,
            baseHp = 102, baseAtk = 72, baseDef = 13, crit = 0.04f, speed = 34,
            artKey = "portrait_d4_comp_master_sr_01", paletteSeed = 97, // P40
            kpIds = listOf("D4.3.1.001", "D4.3.1.002", "D4.3.1.003", "D4.3.1.004"),
            biography = "以组件为阁、状态为梁，层层叠出可复用的界面楼台。"
        ),
        Scholar(
            id = "sch_ci", name = "流水匠", title = "持续集成与交付", domain = Domain.D7,
            rarity = Rarity.SR, skillName = "流水不息", skillType = SkillType.SUPPORT,
            baseHp = 100, baseAtk = 70, baseDef = 14, crit = 0.03f, speed = 36,
            artKey = "portrait_d7_cicd_flow_sr_01", paletteSeed = 101, // P40
            kpIds = listOf("D7.3.1.001", "D7.3.1.002", "D7.3.1.003", "D7.3.1.004"),
            biography = "构建、测试、制品、部署，一水贯通，小步常流不积则塞。"
        ),
        Scholar(
            id = "sch_beads", name = "串珠童", title = "链表与栈队", domain = Domain.D2,
            rarity = Rarity.R, skillName = "指针串珠", skillType = SkillType.SINGLE_TARGET,
            baseHp = 82, baseAtk = 56, baseDef = 9, crit = 0.02f, speed = 28,
            artKey = "portrait_d2_list_beads_r_01", paletteSeed = 103, // P40
            kpIds = listOf("D2.11.1.001", "D2.11.10.001", "D2.11.11.001", "D2.11.12.001"),
            biography = "一线串珠、进退有序，反转之间指针从不错乱。"
        ),
        Scholar(
            id = "sch_forge", name = "炼器师", title = "大模型工程", domain = Domain.D6,
            rarity = Rarity.SR, skillName = "并行炼铸", skillType = SkillType.AREA,
            baseHp = 104, baseAtk = 74, baseDef = 12, crit = 0.05f, speed = 33,
            artKey = "portrait_d6_llmeng_forge_sr_01", paletteSeed = 107, // P40
            kpIds = listOf("D6.24.1.001", "D6.24.10.001", "D6.24.11.001", "D6.24.12.001"),
            biography = "以显存为炉、以并行火候炼大模型，FlashAttention 是他的急火诀。"
        ),
        Scholar(
            id = "sch_privacy", name = "守正官", title = "数据合规", domain = Domain.D8,
            rarity = Rarity.R, skillName = "脱敏之律", skillType = SkillType.SHIELD,
            baseHp = 85, baseAtk = 52, baseDef = 11, crit = 0.02f, speed = 26,
            artKey = "portrait_d8_privacy_guard_r_01", paletteSeed = 109, // P40
            kpIds = listOf("D8.3.1.001", "D8.3.1.002", "D8.3.1.003", "D8.3.1.004"),
            biography = "持个保之律、行分类分级，敏感数据过手必先脱敏。"
        )
    )

    val scholarMap: Map<String, Scholar> = scholars.associateBy { it.id }

    // ------------------------------------------------------------------
    // 卡池：P0 单卡池演示，直接可抽（isOpen=true，无任何锁）
    // ------------------------------------------------------------------
    val standardPool: GachaPool = GachaPool(
        id = "pool_standard", name = "墨韵常驻·结交池", isOpen = true,
        members = scholars.map { PoolMember(it.id, it.rarity, weightFor(it.rarity)) }
    )

    private fun weightFor(rarity: Rarity): Int = when (rarity) {
        Rarity.UR -> 4; Rarity.SSR -> 16; Rarity.SR -> 32; Rarity.R -> 48
    }

    /**
     * P1-11：全部卡池首启即可抽，无任何锁。
     * 常驻池 + D1–D8 领域池 + 新手池。领域池若暂无专属名士，回退为全体名士（不编造角色，保证可抽）。
     */
    val allPools: List<GachaPool> = buildList {
        add(standardPool)
        Domain.entries.forEach { d ->
            val own = scholars.filter { it.domain == d }
            val source = if (own.isEmpty()) scholars else own
            add(
                GachaPool(
                    id = "pool_${d.code}",
                    name = "${d.label}·结交池",
                    domain = d,
                    isOpen = true,
                    members = source.map { PoolMember(it.id, it.rarity, weightFor(it.rarity)) }
                )
            )
        }
        add(
            GachaPool(
                id = "pool_newbie",
                name = "墨韵初逢·新手池",
                isNewbie = true,
                isOpen = true,
                members = scholars.map { PoolMember(it.id, it.rarity, weightFor(it.rarity)) }
            )
        )
        // P36（设计 11A.3 第 4 类）：按知识点二级领域细分的专精池，新增即开放。
        // 二级编号与成员全部来自名士真实 kpIds，不硬编码、不回退全体名士。
        addAll(SpecialistPoolRules.build(scholars, ::weightFor))
    }

    /** 花诏令单抽消耗（十连 = 10 倍）。设计第 20.2A：单抽花诏令/十连金叶子；
     *  本作自用且金叶子无产出途径，P1 统一用花诏令扣费（单抽/十连），避免死路。 */
    const val TOKEN_PER_DRAW = 10

    // ------------------------------------------------------------------
    // 20 张静态卡（D3 计算机基础 12 张 + D6 AI 8 张）
    // 每张卡 mastery 为演示用掌握度；correctOptionIndexes 为 0-based。
    // ------------------------------------------------------------------
    val cards: List<Card> = listOf(
        // ---------- D3 计算机基础 ----------
        card("d3_01", Domain.D3, "D3.1.1", "世界上第一台通用电子计算机 ENIAC 诞生于哪一年？",
            listOf("1943 年", "1946 年", "1950 年", "1958 年"), 1, 0.85f, "计算机发展史通识"),
        card("d3_02", Domain.D3, "D3.1.2", "冯·诺依曼体系结构的核心思想是？",
            listOf("存储程序", "并行计算", "量子叠加", "分布式存储"), 0, 0.90f, "计算机组成原理通识"),
        card("d3_03", Domain.D3, "D3.2.1", "进程与线程的根本区别在于？",
            listOf("线程是调度单位，进程是资源分配单位", "进程一定比线程快", "线程不能并发", "二者完全相同"), 0, 0.70f, "操作系统通识"),
        card("d3_04", Domain.D3, "D3.2.2", "以下哪一种调度算法可能产生「饥饿」现象？",
            listOf("先来先服务 FCFS", "轮转 RR", "短作业优先 SJF", "时间片轮转"), 2, 0.55f, "操作系统·进程调度"),
        card("d3_05", Domain.D3, "D3.2.3", "死锁产生的四个必要条件不包括？",
            listOf("互斥", "请求与保持", "不可剥夺", "优先级反转"), 3, 0.60f, "操作系统通识"),
        card("d3_06", Domain.D3, "D3.3.1", "TCP 协议位于 OSI 参考模型的哪一层？",
            listOf("网络层", "传输层", "会话层", "数据链路层"), 1, 0.80f, "计算机网络通识"),
        card("d3_07", Domain.D3, "D3.3.2", "IPv4 地址由多少位二进制组成？",
            listOf("16 位", "32 位", "64 位", "128 位"), 1, 0.75f, "计算机网络通识"),
        card("d3_08", Domain.D3, "D3.3.3", "DNS 的主要作用是？",
            listOf("域名解析为 IP 地址", "加密传输", "文件传输", "路径选择"), 0, 0.88f, "计算机网络通识"),
        card("d3_09", Domain.D3, "D3.4.1", "关系数据库中「事务」的 ACID 特性，C 指的是？",
            listOf("一致性", "并发性", "容量", "缓存"), 0, 0.65f, "数据库通识"),
        card("d3_10", Domain.D3, "D3.4.2", "SQL 中用于去除重复行的关键字是？",
            listOf("DISTINCT", "GROUP", "UNIQUE", "FILTER"), 0, 0.82f, "数据库通识"),
        card("d3_11", Domain.D3, "D3.5.1", "下列排序算法中，平均时间复杂度为 O(n log n) 的是？",
            listOf("冒泡排序", "归并排序", "插入排序", "选择排序"), 1, 0.72f, "数据结构与算法通识"),
        card("d3_12", Domain.D3, "D3.5.2", "二叉搜索树的中序遍历结果是？",
            listOf("有序序列", "随机序列", "逆序序列", "层序序列"), 0, 0.68f, "数据结构与算法通识"),
        // ---------- D6 人工智能 ----------
        card("d6_01", Domain.D6, "D6.1.1", "机器学习按照学习方式划分，不包括以下哪一类？",
            listOf("监督学习", "无监督学习", "强化学习", "编译学习"), 3, 0.78f, "机器学习通识"),
        card("d6_02", Domain.D6, "D6.1.2", "梯度下降算法中，学习率过大会导致？",
            listOf("收敛更快且稳定", "可能越过最优值而不收敛", "完全不影响训练", "损失恒为零"), 1, 0.62f, "机器学习通识"),
        card("d6_03", Domain.D6, "D6.2.1", "神经网络中激活函数 ReLU 的表达式是？",
            listOf("f(x)=max(0,x)", "f(x)=1/(1+e^-x)", "f(x)=tanh(x)", "f(x)=x"), 0, 0.70f, "深度学习通识"),
        card("d6_04", Domain.D6, "D6.3.1", "Transformer 架构的核心机制是？",
            listOf("注意力机制 Attention", "卷积运算", "循环门控", "池化操作"), 0, 0.85f, "大语言模型通识"),
        card("d6_05", Domain.D6, "D6.3.2", "大语言模型中的「Token」通常指？",
            listOf("文本的最小处理单元", "一个完整句子", "模型参数", "训练轮次"), 0, 0.80f, "大语言模型通识"),
        card("d6_06", Domain.D6, "D6.4.1", "Prompt Engineering 主要指？",
            listOf("设计和优化输入提示以引导模型输出", "训练模型权重", "压缩模型体积", "部署服务器"), 0, 0.90f, "提示工程通识"),
        card("d6_07", Domain.D6, "D6.5.1", "RAG（检索增强生成）的主要目的是？",
            listOf("引入外部知识提升回答准确性", "加快模型推理速度", "减少参数量", "替代微调"), 0, 0.76f, "RAG 通识"),
        card("d6_08", Domain.D6, "D6.6.1", "AI Agent 区别于普通聊天机器人的关键能力是？",
            listOf("能够规划并调用工具执行多步任务", "文字排版更美观", "响应速度更快", "支持更多语言"), 0, 0.84f, "智能体通识")
    )

    private fun card(
        id: String, domain: Domain, kpId: String, question: String,
        options: List<String>, correctIndex: Int, mastery: Float, sourceRef: String
    ): Card = Card(
        cardId = id, kpId = kpId, domain = domain, type = CardType.SINGLE_CHOICE,
        question = question, options = options, correctOptionIndexes = listOf(correctIndex),
        explanation = "解析：$question（详见知识点 $kpId）", difficulty = 1,
        mastery = mastery, sourceRef = sourceRef
    )

    /** 领域可用卡数校验（开发期自检，P0 简单断言）。 */
    fun validate(): String {
        require(cards.size == 20) { "P0 应为 20 张卡，实际 ${cards.size}" }
        require(cards.groupBy { it.domain }.size == 2) { "P0 应覆盖 D3+D6 两个领域" }
        require(standardPool.isOpen) { "卡池必须开放" }
        return "OK: ${cards.size} 卡 / ${scholars.size} 名士 / 池 ${standardPool.id}"
    }
}

/** 程序化占位美术：按 paletteSeed 确定性生成一组主题色（21A.4，换图不改代码）。 */
object PlaceholderArt {
    private val palettes = listOf(
        Triple(0xFF2E6E6E, 0xFF7FD1C1, 0xFFF0E6D2), // 青
        Triple(0xFF6E3B2E, 0xFFD19A7F, 0xFFFFF4E6), // 赭
        Triple(0xFF2E4A6E, 0xFF7FA8D1, 0xFFE6F0FF), // 蓝
        Triple(0xFF5E2E6E, 0xFFB27FD1, 0xFFF4E6FF), // 紫
        Triple(0xFF6E6A2E, 0xFFD1CD7F, 0xFFFFFCE6), // 琥珀
        Triple(0xFF2E6E45, 0xFF7FD199, 0xFFE6FFF0), // 绿
        Triple(0xFF4A4A52, 0xFFA8A8B2, 0xFFF0F0F4), // 灰
        Triple(0xFF6E2E3B, 0xFFD17F94, 0xFFFFE6EE)  // 深红
    )

    data class Palette(val dark: Long, val mid: Long, val light: Long)

    fun paletteFor(seed: Int): Palette {
        val p = palettes[abs(seed) % palettes.size]
        return Palette(p.first, p.second, p.third)
    }
}
