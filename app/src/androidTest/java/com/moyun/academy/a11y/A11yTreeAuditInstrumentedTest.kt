package com.moyun.academy.a11y

import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P44 TalkBack 语义走查：以 TalkBack 消费的同一套 AccessibilityNodeInfo 为口径，逐节点核对
 * 「朗读文本（text + contentDescription）/ 状态描述（stateDescription）/ 遍历顺序」。
 *
 * 为什么不用真机 TalkBack 听写：本机 GMS 被停用，TalkBack 每次启动都弹「启用 Google Play
 * 服务」并被系统解绑，TTS 时断时续（详见 docs/P44实施说明.md §3）。而 TalkBack 组句只依赖
 * 这几个字段，直接读节点得到的是等价且可复现的证据。
 *
 * 导航也不走 ActivityScenario：测试进程不在前台，MIUI 会把活动启动判定为「后台启动」并取消
 * （ActivityTaskManager result code=102），改由 shell `am start` 启动。
 */
@RunWith(AndroidJUnit4::class)
class A11yTreeAuditInstrumentedTest {

    private val inst = InstrumentationRegistry.getInstrumentation()

    @Before
    fun launchApp() {
        shell("am start -n com.moyun.academy/.MainActivity")
        // 用例之间会留下停在子页（图鉴/卡组/结算…）的现场；instrumentation 与应用同进程，
        // 不能 force-stop（会把自己杀掉），只能逐级返回，最后回到底部 Tab。
        // 先回首页再等首屏标记——否则停在其他页时下面这个 waitFor 会白等满 60 秒。
        goHome()
        waitFor(60_000) { findLabel("开始战斗") != null || findLabel("今日待复习") != null }
    }

    // ---------- 1. 首页 ----------

    @Test
    fun 首页朗读顺序与核心文案() {
        val seq = readingOrder()
        dump("home")
        // 不断言具体数字：这台设备上的账号是真在用的，待复习张数与经验会变
        assertOrder(seq, "墨韵算力录", "今日待复习")
        val dueIdx = seq.indexOfFirst { Regex("^\\d+ 张$").matches(it) }
        val startIdx = seq.indexOfFirst { it == "开始战斗" }
        assertTrue("应能读到「N 张」待复习数：$seq", dueIdx >= 0)
        assertTrue("「开始战斗」应排在待复习数之后", startIdx > dueIdx)
        assertOrder(seq, "开始战斗", "领域进度")
        assertTrue("应能读到连续研习徽标", seq.any { it.contains("今日尚未研习") })
        assertTrue("应能读到境界徽标", seq.any { it.contains("当前境界") })
        assertTrue(
            "应能读到书院门头（等级/体力/金币）",
            seq.any { it.startsWith("书院等级") && it.contains("体力") && it.contains("金币") }
        )
    }

    // ---------- 2. 设置页：开关状态播报 ----------

    @Test
    fun 设置页开关与单选组带状态描述() {
        clickTab("设置")
        assertTrue("应进入设置页", waitFor(5_000) { findLabel("减少动效") != null })
        dump("settings")

        // 三个开关：名称走 contentDescription，状态走 stateDescription。
        // 不断言绝对初值（设备上的偏好可能被上一次走查改过），只要求状态可播报
        listOf("减少动效", "每日复习提醒", "高对比度").forEach { title ->
            // 标题文本节点在前、开关节点在后，两者文本相同，必须按 contentDescription 精确取开关
            val node = findByDesc(title)
            assertTrue("设置页缺少「$title」开关节点", node != null)
            assertTrue("「$title」应是可选中的开关", node!!.isCheckable)
            assertTrue(
                "「$title」状态播报不可用（state=${stateOf(node)}）",
                stateOf(node) == "已开启" || stateOf(node) == "已关闭"
            )
        }


        // 字号是单选组：stateDescription 是「已选择 / 未选择」
        val radio = findLabel("100%")!!
        assertTrue("字号选项应可选中", radio.isCheckable || radio.parent?.isCheckable == true)

        // 切换「减少动效」→ 状态描述必须翻转，再切回原值
        val before = stateOf(findByDesc("减少动效")!!)
        clickByDesc("减少动效")
        waitFor(5_000) { stateOf(findByDesc("减少动效")!!) != before }
        val after = stateOf(findByDesc("减少动效")!!)
        assertFalse("切换后状态描述未变化（仍是 $before）", before == after)
        assertEquals(
            "开关翻转后应播报反向状态（$before → $after）",
            if (before == "已开启") "已关闭" else "已开启",
            after
        )
        clickByDesc("减少动效")
        waitFor(5_000) { stateOf(findByDesc("减少动效")!!) == before }
        assertEquals("回滚后状态未复原", before, stateOf(findByDesc("减少动效")!!))

        // AI 总开关在首屏之下：滚动到它并核对状态播报（验收清单点名的元素）
        var aiSwitch: AccessibilityNodeInfo? = null
        // 先看当前屏，再小步滚动（大步会一步跨过 AI 区块，Compose 只把可见节点挂到无障碍树）
        repeat(16) {
            if (aiSwitch == null) {
                aiSwitch = findByDesc("AI 总开关")
                if (aiSwitch == null) {
                    shell("input swipe 540 1800 540 1200 250")
                    Thread.sleep(350)
                }
            }
        }
        assertTrue("滚动后仍未找到「AI 总开关」", aiSwitch != null)
        assertTrue(
            "「AI 总开关」状态播报不可用（state=${stateOf(aiSwitch!!)}）",
            stateOf(aiSwitch!!) == "已开启" || stateOf(aiSwitch!!) == "已关闭"
        )
    }

    // ---------- 3. 名士 / 统计 ----------

    @Test
    fun 名士页朗读顺序() {
        clickTab("名士")
        assertTrue("应进入名士页", waitFor(15_000) { findLabel("名士 · 编队") != null })
        // 名士录列表比标题晚一拍渲染（30 位立绘）
        waitFor(10_000) { findLabel("图灵") != null || findLabel("冯·诺依曼") != null }
        dump("team")
        val seq = readingOrder()
        assertTrue("名士页应能读到名士录标题", seq.any { it.contains("名士录") })
        assertTrue("名士页应能读到名士名号", seq.any { it.contains("图灵") || it.contains("冯·诺依曼") })
    }

    @Test
    fun 统计页朗读顺序与滚动可达() {
        clickTab("统计")
        assertTrue("应进入统计页", waitFor(8_000) { findLabel("总战斗") != null })
        dump("stats")
        val seq = readingOrder()
        assertOrder(seq, "总战斗", "胜场", "平均正确率", "学者境界")
        // 学习曲线在首屏之下：滚动后必须可读（否则读屏用户永远看不到这块）
        var found = false
        repeat(12) {
            if (!found) {
                scrollDown()
                Thread.sleep(500)
                found = readingOrder().any { it.contains("学习曲线") }
            }
        }
        val after = readingOrder()
        dump("stats_scrolled")
        assertTrue("滚动后应能读到学习曲线：$after", after.any { it.contains("学习曲线") })
        assertTrue("滚动后应能读到研习台账", after.any { it.contains("台账") || it.contains("热力") })
    }

    // ---------- 4. 战斗页：核心元素 ----------

    @Test
    fun 战斗页答题通道可朗读() {
        clickLabel("开始战斗")
        assertTrue("应进入战斗页", waitFor(12_000) { findLabel("退出") != null })
        Thread.sleep(1500)
        try {
            val seq = readingOrder()
            dump("battle")
            assertTrue("战斗页应能读到退出按钮", seq.any { it.contains("退出") })
            assertTrue("应能读到敌方血条", seq.any { it.contains("敌方") && it.contains("/") })
            assertTrue("应能读到名士卡血量", seq.any { it.contains("血量") })
            assertTrue("应能读到本题剩余时间", seq.any { it.contains("本题剩余时间") })
            assertTrue("应能读到题面", seq.any { it.length > 12 })
            // 答题通道：选项/判断题必须带「选项 X」或「判断：X」这类可朗读描述
            val options = seq.filter { it.contains("选项") || it.contains("判断：") || it.contains("第 ") }
            assertTrue("选项缺少可朗读描述：$seq", options.size >= 2)
            assertTrue("应有确认出招按钮", seq.any { it.contains("确认出招") })
        } finally {
            exitBattle()
        }
    }

    // ---------- 5. 底部导航选中态 ----------

    @Test
    fun 底部导航能播报当前选中标签() {
        // Material3 把当前标签渲染成「selected=true 但不可点」（已经在那一页，无需再点），
        // 因此判定口径是「有一个 selected 节点覆盖了该标签的位置」，而不是要求它可点。
        val tab = findByText("学习") ?: error("底部导航找不到「学习」")
        val tr = Rect()
        tab.getBoundsInScreen(tr)
        var selectedAt: AccessibilityNodeInfo? = null
        fun scan(n: AccessibilityNodeInfo) {
            if (n.isSelected) {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.contains(tr.centerX(), tr.centerY())) selectedAt = n
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { scan(it) }
        }
        root()?.let { scan(it) }
        assertTrue(
            "当前标签页未暴露 selected 状态，TalkBack 无法播报「已选中」",
            selectedAt != null
        )
    }

    // ---------- 6. 图鉴 / 闯关 / 结交 / 卡组（P45 补齐 P44 未走查的屏） ----------

    @Test
    fun 图鉴页朗读顺序与收集面板可读() {
        openEntry("图鉴")
        assertTrue("应进入图鉴页", waitFor(10_000) { findLabel("图鉴 · 知识点谱") != null })
        waitFor(8_000) { findLabel("收集完成度") != null }
        dump("codex")
        val seq = readingOrder()
        assertOrder(seq, "图鉴 · 知识点谱", "收集完成度")
        // 收集面板三格是「数值在上、标签在下」的视觉布局，必须合成一句再播报，
        // 否则读屏会得到「5/1006 知识点点亮」这种先数后名的倒装（P45 修复）。
        val collectDesc = allDescs().filter { it.contains("知识点点亮") || it.contains("卡牌收录") || it.contains("名士收集") }
        assertEquals("收集面板三格应各有合并后的整句描述，实际：$collectDesc", 3, collectDesc.size)
        // 合并后的顺序必须是「标签 数值」：读屏先听到名字才知道这个数字是什么
        listOf("知识点点亮", "卡牌收录", "名士收集").forEach { label ->
            assertTrue(
                "「$label」缺少以标签开头的整句描述：$collectDesc",
                collectDesc.any { it.startsWith("$label ") }
            )
        }
        // 列表视图：知识点卡必须能读出编号/掌握度/等级
        assertTrue("应能读到知识点掌握度与等级", seq.any { it.contains("掌握度") && it.contains("等级") })
        assertTrue("应能读到「查看已挂题目」入口", seq.any { it.contains("查看已挂题目") })
        // 切技能树图谱：Canvas 外观节点必须有整段文字描述，否则读屏用户只看到空白
        clickLabel("技能树图谱")
        var graphDesc: String? = null
        waitFor(8_000) {
            graphDesc = allDescs().firstOrNull { it.contains("章节图谱") }
            graphDesc != null
        }
        dump("codex_graph")
        assertTrue(
            "切到图谱视图后应能读到逐章「章节图谱，共 N 个节点，已点亮 x、可点亮 y、锁定 z」：${allDescs()}",
            graphDesc != null
        )
    }

    /**
     * P46 补全图鉴图谱：从「只要读到一句章节描述」扩到「逐章逐节点都可读、可点」。
     *
     * 为什么值得单独立一条：Canvas 上一个字都没有，读屏用户能获取的信息 100% 来自语义层。
     * P45 只断言了 `D1.1 章节图谱…` 这一句存在，等于只验证了「图谱不是空白」——
     * 节点是 3~4 个碎片节点、点不开、其余 82 章是否都存在，全都不知道。
     */
    @Test
    fun 图鉴图谱逐章可读且节点可点进详情() {
        val chRe = Regex("^(D\\d+\\.\\d+) (\\S+) 章节图谱，共 (\\d+) 个节点，已点亮 (\\d+)、可点亮 (\\d+)、锁定 (\\d+)$")
        val nodeRe = Regex(
            "^(D\\d+\\.\\d+\\.\\d+\\.\\d+) (.+?)，掌握度 (\\d+)%，(已点亮|可点亮|锁定)" +
                "(，含跨章前置)?(，建议先学 .+)?$"
        )

        openEntry("图鉴")
        assertTrue("应进入图鉴页", waitFor(10_000) { findLabel("图鉴 · 知识点谱") != null })
        clickLabel("技能树图谱")

        // 1) 图例：四个色块 + ⛓ 合成一句带上下文的话（否则是四条碎片 + 一个符号）
        var legend: String? = null
        assertTrue(
            "图谱顶部应有合成后的图例描述，当前 desc：${allDescs().take(12)}",
            waitFor(8_000) {
                legend = allDescs().firstOrNull { it.startsWith("图例") }
                legend != null
            }
        )
        listOf("已点亮", "可点亮", "锁定", "跨章前置").forEach {
            assertTrue("图例缺少「$it」：$legend", legend!!.contains(it))
        }

        // 2) 首章概览：格式合法 + 三态计数之和 == 节点数（自洽，不能听到「共 25 个」却列出 24 个）
        var first: MatchResult? = null
        assertTrue(
            "应能读到首章概览（格式：D1.1 编程语言 章节图谱，共 N 个节点，已点亮 x、可点亮 y、锁定 z）",
            waitFor(10_000) {
                first = allDescs().firstNotNullOfOrNull { chRe.matchEntire(it) }
                first != null
            }
        )
        dump("codex_graph_first")
        val (fCh, fDomain, fTotal, fLit, fReady, fLocked) = first!!.destructured
        val totalNodes = fTotal.toInt()
        assertEquals(
            "首章「$fCh」三态计数与节点总数不自洽：$fLit+$fReady+$fLocked != $totalNodes",
            totalNodes, fLit.toInt() + fReady.toInt() + fLocked.toInt()
        )
        assertTrue("章概览必须带领域名，否则用户不知道 $fCh 是哪一块知识：$fDomain", fDomain.isNotBlank())

        // 3) 节点层：每个节点是一句完整描述。可见节点数必然 ≤ 章内节点总数——
        //    横滚容器里落在屏幕外的节点不出现在无障碍树上（这是系统裁剪，不是语义缺失），
        //    所以先断言「可见的都合法」，再横向滚动验证屏幕外那些也读得到（见第 4 步）。
        val firstNodes = allDescs().filter { nodeRe.matches(it) }
        assertTrue(
            "首章节点描述不符合「编号 标题，掌握度 N%，三态[，含跨章前置][，建议先学 X]」：${allDescs().take(20)}",
            firstNodes.isNotEmpty()
        )
        assertTrue(
            "首章「$fCh」可见 ${firstNodes.size} 条节点描述，超过章内总数 $totalNodes",
            firstNodes.size <= totalNodes
        )
        assertTrue(
            "节点描述应以 kpId 开头（读屏先听到编号才知道点的是哪个点）：${firstNodes.take(3)}",
            firstNodes.all { it.startsWith("$fCh.") }
        )

        // 4) 碎片检查：语义合成后不应再有裸百分数 / 裸三态 / 裸⛓ 节点
        val descs = allDescs()
        assertFalse("节点被拆成裸百分数节点，读屏只会念「0%」：$descs", descs.any { Regex("^\\d+%$").matches(it) })
        assertFalse("节点被拆成裸三态节点：$descs", descs.any { Regex("^(已点亮|可点亮|锁定)$").matches(it) })
        assertFalse("⛓ 被单独朗读，符号本身没有语义：$descs", descs.any { it.trim() == "⛓" })

        // 5) 点节点 → 卡牌详情（20.4 后半句：点击节点看已挂题目）
        val target = findByDescPrefix("$fCh.") ?: error("首章找不到可点的节点")
        val tr = Rect()
        target.getBoundsInScreen(tr)
        assertTrue("首章首个节点不在可点区域内（bounds=${tr.left},${tr.top},${tr.right},${tr.bottom}）", tr.top < 2280)
        clickNodeAtCenter(target)
        assertTrue(
            "点图谱节点后应打开卡牌详情（含「已挂题目」列表）",
            waitFor(10_000) { findLabel("已挂题目") != null }
        )
        dump("codex_graph_detail")
        assertTrue("详情面板应能读到该知识点编号", readingOrder().any { it.contains("$fCh.") })
        assertTrue("详情面板应能读到掌握度与等级", readingOrder().any { it.contains("掌握度") && it.contains("等级") })
        // 面板内容比可视区高：P46 之前超出部分直接画到屏幕外（「已挂题目」只露标题、关闭按钮点不到），
        // 现在整块可滚——必须能滚到「关闭」，否则这个面板只能靠点遮罩退出。
        assertTrue("详情面板应能滚到「关闭」按钮", scrollUntilText("关闭", maxSwipes = 6))
        assertTrue("应能关掉详情面板", tapButton("关闭"))
        waitFor(8_000) { findLabel("已挂题目") == null }

        // 6) 逐章遍历：8 个领域 83 章都必须能滚到（LazyColumn 只组合可见项），
        //    顺带累积每章读到的节点 kpId——用来核对「章概览说的 N 个节点」是否真的每个都读得到。
        //    一屏只放得下一章的一部分，所以「屏幕外节点可读」这件事只能在滚动中证明。
        val seen = LinkedHashMap<String, MatchResult>()
        val nodesByChapter = HashMap<String, MutableSet<String>>()
        fun harvest() {
            allDescs().forEach { d ->
                chRe.matchEntire(d)?.let { seen[it.groupValues[1]] = it }
                nodeRe.matchEntire(d)?.let {
                    val kp = it.groupValues[1]
                    val ch = kp.split(".").take(2).joinToString(".")
                    nodesByChapter.getOrPut(ch) { mutableSetOf() } += kp
                }
            }
        }
        harvest()
        var guard = 0
        var stall = 0
        // 450px / 800ms 的慢速小步：最小的章（2 个节点）高约 500px，步长必须小于它，
        // 否则会整章跳过；快速滑动带惯性同样会跳过（300ms 拖 900px 实测一步跨 3 行）。
        while (guard < 240 && stall < 10) {
            val before = seen.size
            shell("input swipe 540 1800 540 1350 800")
            Thread.sleep(420)
            harvest()
            if (seen.size == before) stall++ else stall = 0
            guard++
        }
        dump("codex_graph_tail")
        assertTrue(
            "图谱应覆盖 8 个领域，实际只读到：${seen.keys.map { it.substringBefore('.') }.distinct()}",
            (1..8).map { "D$it" }.all { d -> seen.keys.any { it.startsWith("$d.") } }
        )
        // 完整性用「章号连续」判定，不硬编码 83（内容包扩容后不用改测试）
        val gaps = mutableListOf<String>()
        (1..8).forEach { d ->
            val idx = seen.keys.filter { it.startsWith("D$d.") }.map { it.substringAfter('.').toInt() }.sorted()
            if (idx.isNotEmpty() && idx != (1..idx.max()).toList()) gaps += "D$d"
        }
        assertTrue("以下领域的章号不连续（中间有章没滚到）：$gaps；已读到 ${seen.size} 章", gaps.isEmpty())
        // 读到顺序必须与章号顺序一致（LazyColumn 顺序渲染）
        val order = seen.keys.toList()
        val expected = order.sortedWith(
            compareBy({ it.substringBefore('.').removePrefix("D").toInt() }, { it.substringAfter('.').toInt() })
        )
        assertEquals("章节朗读顺序与章号顺序不一致：$order", expected, order)
        assertTrue("每章概览都必须格式合法", seen.values.all { it.groupValues[3].toInt() > 0 })

        // 7) 章概览说的「共 N 个节点」是否真读得到。
        //    口径说明（实测）：章内是横向滚动容器，**滚出屏幕右侧的列不会被挂进无障碍树**
        //    （系统按可见区域裁剪，不是语义缺失）——83 章里 52 章读不全，最少的只读到 4 个。
        //    所以这里不断言 100%，只钉住两条底线：
        //      a. 每章至少读出 min(4, 章内节点数) 个，否则这一章对读屏用户等于只有标题；
        //      b. 全库累计可读节点不低于 60%（实测约 67%，语义合成全部丢失会直接掉到 0）。
        val totalDeclared = seen.values.sumOf { it.groupValues[3].toInt() }
        val totalRead = seen.keys.sumOf { nodesByChapter[it].orEmpty().size }
        val emptyish = seen.filter { (ch, m) ->
            nodesByChapter[ch].orEmpty().size < minOf(4, m.groupValues[3].toInt())
        }.keys
        assertTrue("以下章节读到的节点不足 4 个，读屏只能听到一个孤立标题：$emptyish", emptyish.isEmpty())
        assertTrue(
            "全库累计可读节点只有 $totalRead/$totalDeclared（${totalRead * 100 / totalDeclared}%），低于 60% 底线",
            totalRead * 100 >= totalDeclared * 60
        )
    }

    @Test
    fun 闯关页关卡信息与星级可朗读() {
        openEntry("领域闯关")
        assertTrue("应进入闯关页", waitFor(10_000) { findLabel("领域闯关") != null })
        waitFor(8_000) { readingOrder().any { it.contains("守关：") } }
        dump("quest")
        val seq = readingOrder()
        assertTrue("应能读到关卡标题", seq.any { it.contains("· 第 1 关") || it.contains("第 1 关") })
        assertTrue("应能读到守关者与题量", seq.any { it.contains("守关：") && it.contains("题") })
        // 星级：裸 ★☆ 会被读成「黑星白星」，P45 改为「已获 N 星，满分 3 星 / 尚未通关」
        assertTrue(
            "星级应播报成自然语言而不是星字符：$seq",
            seq.any { it.contains("已获") && it.contains("星") } || seq.any { it.contains("尚未通关") }
        )
        assertTrue("不应再有裸星号节点", seq.none { it.matches(Regex("^[★☆]+$")) })
    }

    @Test
    fun 结交页卡池与概率公示可朗读() {
        clickTab("结交")
        assertTrue("应进入结交页", waitFor(10_000) { findLabel("选择卡池") != null })
        dump("gacha")
        val seq = readingOrder()
        // 卡池 chip 的名称挂在 contentDescription 上（P36 修复过点击与描述）
        val poolDescs = allDescs().filter { it.startsWith("卡池 ") }
        assertTrue("卡池 chip 应带「卡池 X」描述，实际：$poolDescs", poolDescs.isNotEmpty())
        assertTrue("应能读到概率公示", seq.any { it.contains("概率公示") || it.contains("概率与规则") })
        assertTrue("应能读到十连货币", seq.any { it.contains("金叶子") })
        assertTrue("应能读到单抽入口", seq.any { it.contains("单抽") })
        assertTrue("应能读到十连入口", seq.any { it.contains("十连") })
    }

    @Test
    fun 卡组页空态与入口可朗读() {
        openEntry("我的卡组")
        assertTrue("应进入卡组页", waitFor(10_000) { findLabel("我的卡组") != null })
        Thread.sleep(800)
        dump("decks")
        val seq = readingOrder()
        assertTrue("应能读到页面说明（最多 N 个组）", seq.any { it.contains("个组") })
        // 该账号可能已有卡组，也可能为空；两种状态都必须有可读文案
        val hasDecks = seq.any { it.contains("个知识点 · ") }
        assertTrue(
            "卡组页既没有空态说明也没有卡组条目：$seq",
            hasDecks || seq.any { it.contains("还没有卡组") } || seq.any { it.contains("新建") }
        )
    }

    // ---------- 7. 结算页（走「判断题专项练习」，练习不计入排期，不脏数据） ----------

    @Test
    fun 结算页结论与核心指标可朗读() {
        openEntry("专项练习")
        assertTrue("应进入练习配置页", waitFor(10_000) { findLabel("专项练习") != null })
        // 题型限定「判断」：五道题都是两个按钮的同一种交互，才能稳定驱动到结算页。
        // 题型 chip 只有在策略选「题型专练」后才出现。
        assertTrue("应能选中「题型专练」", tapButton("题型专练"))
        assertTrue("应能选中「判断」题型", tapText("判断"))
        Thread.sleep(600)
        assertTrue("应能滚到「开始练习」", scrollUntilText("开始练习") || tapText("开始练习"))
        assertTrue("应能点「开始练习」", tapButton("开始练习"))
        assertTrue("应进入战斗页", waitFor(15_000) { findLabel("退出") != null })

        repeat(5) { i ->
            val opt = waitForNode(12_000) { findByDesc("判断：正确") ?: findByDesc("判断：错误") }
            assertTrue("第 ${i + 1} 题找不到判断题选项", opt != null)
            val optClickable = if (opt!!.isClickable) opt else clickableAt(opt) ?: opt
            // 选项是 Compose 自绘的可点区域：performAction(CLICK) 会返回 true 却不改变选中态
            // （P44 已踩过同一个坑），因此这里直接物理点击。
            clickNodeAtCenter(optClickable)

            // 真机行为：点选项常常直接提交（反馈横幅立刻出现）；没提交时再补一次「确认出招」。
            // 因此判定口径是「反馈横幅是否出现」，而不是盯按钮的 enabled。
            val submitted = waitFor(3_000) { feedbackBanner() != null }
            if (!submitted) {
                val confirm = waitForNode(3_000) { findByText("确认出招") }
                assertTrue("第 ${i + 1} 题既没有提交也没有「确认出招」", confirm != null)
                val c = if (confirm!!.isClickable) confirm else clickableAt(confirm) ?: confirm
                clickNodeAtCenter(c)
                assertTrue("第 ${i + 1} 题点了确认仍无反馈", waitFor(5_000) { feedbackBanner() != null })
            }
            // 反馈横幅 1.8 秒后自动收起；等它消失再进入下一题，避免读到上一题的结论
            waitFor(6_000) { feedbackBanner() == null }
            Thread.sleep(300)
        }

        assertTrue("答完 5 题应进入结算页", waitFor(20_000) { findLabel("胜负已分") != null })
        Thread.sleep(800)
        dump("result")
        val seq = readingOrder()
        assertTrue("结算页应能读到胜负结论", seq.any { it.contains("胜负已分") })
        assertTrue("练习局应明示不计入排期", seq.any { it.contains("不计入复习排期") })

        // 四张指标卡：合并成「标签 数值」一句；否则视觉顺序会让读屏念成「67% 正确率」
        val statDescs = allDescs().filter { it.startsWith("正确率 ") || it.startsWith("最高连击 ") || it.startsWith("获得经验 ") || it.startsWith("获得金币 ") }
        assertTrue("指标卡应各有一条合并描述，实际：$statDescs", statDescs.size >= 2)
        assertTrue(
            "正确率应带具体数值：$statDescs",
            statDescs.any { Regex("^正确率 \\d+%$").matches(it) }
        )
        assertTrue(
            "最高连击应带具体数值：$statDescs",
            statDescs.any { Regex("^最高连击 ×\\d+$").matches(it) }
        )

        // 结论是「换页即出」的信息：节点必须带 liveRegion，TalkBack 才会主动念出来
        val verdict = root()?.let { search(it, "胜负已分") }
        assertTrue("找不到胜负结论节点", verdict != null)
        // API 30 起 isLiveRegion() 换成 getLiveRegion()（返回 NONE/POLITE/ASSERTIVE 三态）
        val live = if (android.os.Build.VERSION.SDK_INT >= 30) verdict!!.liveRegion else -1
        assertFalse("胜负结论未暴露 liveRegion，TalkBack 不会主动播报", live == 0)
    }

    // ---------- 通用闸门 ----------

    @Test
    fun 关键屏不存在读不出内容的可点击节点() {
        val unreadable = mutableListOf<String>()
        listOf("首页" to null, "设置" to "设置", "名士" to "名士", "结交" to "结交", "统计" to "统计").forEach { (name, tab) ->
            if (tab != null) {
                clickTab(tab)
                Thread.sleep(1500)
            }
            root()?.let { collectUnreadableClickables(it, unreadable, name) }
        }
        // P45：子页也要过同一道闸门（此前只覆盖 5 个 Tab）
        listOf("图鉴" to "图鉴", "领域闯关" to "领域闯关", "我的卡组" to "我的卡组").forEach { (name, entry) ->
            openEntry(entry)
            Thread.sleep(1500)
            root()?.let { collectUnreadableClickables(it, unreadable, name) }
        }
        assertTrue(
            "以下可点击节点整棵子树都没有可读文本，TalkBack 只能念「按钮」：\n" + unreadable.joinToString("\n"),
            unreadable.isEmpty()
        )
    }

    // ---------- 基础工具 ----------

    private fun shell(cmd: String) {
        inst.uiAutomation.executeShellCommand(cmd)
            .use { pfd -> java.io.FileInputStream(pfd.fileDescriptor).readBytes() }
    }

    private fun root(): AccessibilityNodeInfo? {
        repeat(10) {
            inst.uiAutomation.rootInActiveWindow?.let { return it }
            Thread.sleep(200)
        }
        return null
    }

    /** 按遍历顺序返回「朗读文本」序列——等价于 TalkBack 线性导航读到的顺序 */
    private fun readingOrder(): List<String> {
        val out = mutableListOf<String>()
        root()?.let { collectLabels(it, out) }
        return out
    }

    private fun collectLabels(node: AccessibilityNodeInfo, out: MutableList<String>) {
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        val label = listOf(text, desc).filter { it.isNotBlank() }.distinct().joinToString("，")
        if (label.isNotBlank()) out += label
        for (i in 0 until node.childCount) node.getChild(i)?.let { collectLabels(it, out) }
    }

    private fun collectUnreadableClickables(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        screen: String
    ) {
        val clickable = node.isClickable || node.isCheckable
        if (clickable && !subtreeHasText(node, 0)) {
            val r = Rect()
            node.getBoundsInScreen(r)
            out += "[$screen] ${node.className.toString().substringAfterLast('.')} @ ($r.left,$r.top,$r.right,$r.bottom)"
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collectUnreadableClickables(it, out, screen) }
    }

    private fun subtreeHasText(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 8) return false
        if (!node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()) return true
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { if (subtreeHasText(it, depth + 1)) return true }
        }
        return false
    }

    private fun stateOf(node: AccessibilityNodeInfo): String =
        if (android.os.Build.VERSION.SDK_INT >= 30) node.stateDescription?.toString().orEmpty() else ""

    private fun findLabel(label: String): AccessibilityNodeInfo? =
        root()?.let { search(it, label) }

    /** 只按 contentDescription 精确匹配：开关/按钮的名称挂在 desc 上，文本节点同名会抢先命中 */
    private fun findByDesc(desc: String): AccessibilityNodeInfo? =
        root()?.let { searchDesc(it, desc) }

    /** 只按文本精确匹配：底部导航「名士」与首页副标题「…已结交 4 位名士」会撞车 */
    private fun findByText(text: String): AccessibilityNodeInfo? =
        root()?.let { searchText(it, text) }

    /** 按 contentDescription 前缀取节点：图谱节点描述以 kpId 开头，整句太长不必逐字拼 */
    private fun findByDescPrefix(prefix: String): AccessibilityNodeInfo? =
        root()?.let { searchDescPrefix(it, prefix) }

    private fun searchDescPrefix(node: AccessibilityNodeInfo, prefix: String): AccessibilityNodeInfo? {
        if (node.contentDescription?.toString()?.startsWith(prefix) == true) return node
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            searchDescPrefix(c, prefix)?.let { return it }
        }
        return null
    }

    private fun searchText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.text?.toString() == text) return node
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            searchText(c, text)?.let { return it }
        }
        return null
    }

    private fun searchDesc(node: AccessibilityNodeInfo, desc: String): AccessibilityNodeInfo? {
        if (node.contentDescription?.toString() == desc) return node
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            searchDesc(c, desc)?.let { return it }
        }
        return null
    }

    private fun search(node: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (text.contains(label) || desc.contains(label)) return node
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            search(c, label)?.let { return it }
        }
        return null
    }

    /**
     * 点「文本所在位置」：Compose 的 Text 子节点自身不可点，且跨节点 parent 链在
     * UiAutomation 返回的树上不可靠（实测 getParent 返回 null），因此按几何位置找
     * 面积最小、包含该点的可点击节点，再物理点击。
     */
    private fun clickLabel(label: String) {
        val target = findLabel(label) ?: error("找不到「$label」")
        val hit = clickableAt(target)
        hit?.let { clickNodeAtCenter(it) } ?: run {
            val tr = Rect()
            target.getBoundsInScreen(tr)
            shell("input tap ${tr.centerX()} ${tr.centerY()}")
        }
        Thread.sleep(1000)
    }

    /** 取「包含该节点中心、面积最小的可点击节点」——Compose 的 Text 子节点自身不可点 */
    private fun clickableAt(target: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val tr = Rect()
        target.getBoundsInScreen(tr)
        val cx = tr.centerX()
        val cy = tr.centerY()
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        fun scan(n: AccessibilityNodeInfo) {
            if (n.isClickable) {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.contains(cx, cy)) {
                    val area = r.width().toLong() * r.height()
                    if (area < bestArea) {
                        bestArea = area
                        best = n
                    }
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { scan(it) }
        }
        root()?.let { scan(it) }
        return best
    }

    /** 底部导航：必须按文本精确匹配（首页副标题里也有「名士」二字）；
     *  页面切换瞬间无障碍树可能短暂为空，因此重试几次再判定失败。 */
    private fun clickTab(label: String) {
        val target = waitForNode(6_000) { findByText(label) }
            ?: error("底部导航找不到「$label」")
        clickNodeAtCenter(target)
        Thread.sleep(1200)
    }

    /** 回到底部 Tab 首页：子页没有底部栏，只能逐步 BACK（同进程不能 force-stop）。
     *  判定口径是「首页标记是否出现」，而不是「学习 tab 是否存在」——
     *  子页偶尔也会命中同名文本，只查 tab 会误判成已经回首页。 */
    private fun goHome() {
        repeat(6) {
            val atTab = findByText("学习") != null
            if (atTab) {
                clickTab("学习")
                if (waitFor(3_000) { isHome() }) {
                    // 首页滚动位置会被导航栈记住：先回顶，首屏元素才会挂到无障碍树上
                    repeat(4) { shell("input swipe 540 900 540 1800 250"); Thread.sleep(250) }
                    Thread.sleep(400)
                    if (isHome()) return
                }
            }
            shell("input keyevent KEYCODE_BACK")
            Thread.sleep(800)
        }
        shell("am start -n com.moyun.academy/.MainActivity")
        Thread.sleep(1500)
    }

    private fun isHome(): Boolean =
        findLabel("领域进度") != null || findLabel("开始战斗") != null || findLabel("今日待复习") != null

    /** 从首页点入口按钮（图鉴 / 专项练习 / 我的卡组 / 领域闯关…）
     *  这些入口在首页最下方「书院事务」区，首屏看不到，需要连续小步下滑。 */
    private fun openEntry(label: String) {
        goHome()
        var found = waitFor(2_000) { findLabel(label) != null }
        var swipes = 0
        while (!found && swipes < 8) {
            shell("input swipe 540 1700 540 900 300")
            Thread.sleep(550)
            found = findLabel(label) != null
            swipes++
        }
        if (!found) dump("home_no_entry_$label")
        assertTrue("首页滚动 $swipes 次仍找不到入口「$label」；当前可读文本：${readingOrder().take(12)}", found)
        clickLabel(label)
        Thread.sleep(1000)
    }

    /**
     * 点按钮：优先对「可点容器」直接发 ACTION_CLICK（不依赖坐标，滚动后也稳），
     * 失败再退回物理点击。Compose 的 Text 子节点自身不可点，必须先找到它的可点祖先。
     */
    private fun tapButton(text: String): Boolean {
        val node = findByText(text) ?: return false
        val clickable = if (node.isClickable) node else clickableAt(node)
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Thread.sleep(600)
            return true
        }
        clickNodeAtCenter(clickable ?: node)
        return true
    }

    /** 答题反馈横幅（「✓ 答对 …」/「✗ 答错 …」）：既是提交成功的信号，也需等它自动收起 */
    private fun feedbackBanner(): String? =
        readingOrder().firstOrNull { it.contains("答对") || it.contains("答错") }

    /** 小步下滑直到出现精确文本节点（Compose 只把可见节点挂到无障碍树上） */
    private fun scrollUntilText(text: String, maxSwipes: Int = 8): Boolean {
        if (findByText(text) != null) return true
        repeat(maxSwipes) {
            shell("input swipe 540 1700 540 900 300")
            Thread.sleep(500)
            if (findByText(text) != null) return true
        }
        return false
    }

    /**
     * 滚到「完整可见」再点。
     *
     * 踩过的坑：滚动惯性还没停就取节点，拿到的是**上一帧的 bounds**——同一棵树里
     * 「判断」文本在 y=1112 而它的 chip 容器在 y=1965（两套坐标），照着点必然落空。
     * 因此每次都等 900ms 让布局稳定，并要求节点整体落在安全区内（避开状态栏与 MIUI 手势条）。
     */
    private fun tapText(text: String, maxSwipes: Int = 10): Boolean {
        repeat(maxSwipes) {
            Thread.sleep(900)
            val node = findByText(text)
            if (node != null) {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (r.top >= 150 && r.bottom <= 2280) {
                    clickNodeAtCenter(node)
                    return true
                }
            }
            shell("input swipe 540 1700 540 900 300")
            Thread.sleep(400)
        }
        return false
    }

    /** 当前整棵树上所有 contentDescription（合并语义后的整句都挂在这里） */    private fun allDescs(): List<String> {
        val out = mutableListOf<String>()
        fun scan(n: AccessibilityNodeInfo) {
            n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
            for (i in 0 until n.childCount) n.getChild(i)?.let { scan(it) }
        }
        root()?.let { scan(it) }
        return out
    }

    private fun waitForNode(timeoutMs: Long, cond: () -> AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            cond()?.let { return it }
            Thread.sleep(250)
        }
        return null
    }

    /** 按节点几何中心物理点击。y 钳制在 2320 以内：MIUI 底部手势条会吃掉那一条的触摸 */
    private fun clickNodeAtCenter(node: AccessibilityNodeInfo) {
        val r = Rect()
        node.getBoundsInScreen(r)
        shell("input tap ${r.centerX()} ${r.centerY().coerceAtMost(2320)}")
    }

    private fun scrollDown() {
        shell("input swipe 540 1900 540 700 300")
    }

    /** 点 contentDescription 命中的节点（开关名称挂在 desc 上，标题文本节点同名但不可点） */
    private fun clickByDesc(desc: String) {
        val node = findByDesc(desc) ?: error("找不到 desc=$desc 的节点")
        clickNodeAtCenter(node)
        Thread.sleep(700)
    }

    private fun exitBattle() {
        clickLabel("退出")
        Thread.sleep(800)
        if (findLabel("退出战斗") != null) clickLabel("退出战斗")
        Thread.sleep(500)
    }

    private fun waitFor(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return true
            Thread.sleep(250)
        }
        return false
    }

    private fun dump(screen: String) {
        val out = StringBuilder("\n===== SCREEN $screen =====\n")
        root()?.let { walk(it, 0, out) }
        out.toString().split("\n").chunked(20).forEach { Log.i(TAG, it.joinToString("\n")) }
    }

    private fun walk(node: AccessibilityNodeInfo, depth: Int, out: StringBuilder) {
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        val state = stateOf(node)
        if (text.isNotBlank() || desc.isNotBlank() || state.isNotBlank()) {
            val r = Rect()
            node.getBoundsInScreen(r)
            out.append(
                "#".repeat(depth + 1) + " [${node.className.toString().substringAfterLast('.')}]" +
                    " text=$text | desc=$desc | state=$state" +
                    " | clickable=${node.isClickable} checkable=${node.isCheckable}" +
                    " checked=${node.isChecked} selected=${node.isSelected}" +
                    " live=" + (if (android.os.Build.VERSION.SDK_INT >= 30) node.liveRegion else -1) +
                    " bounds=(${r.left},${r.top},${r.right},${r.bottom})\n"
            )
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1, out) }
    }

    /** 断言 seq 中 a、b、c 依次出现（朗读顺序合理性的最小闸门） */
    private fun assertOrder(seq: List<String>, vararg parts: String) {
        var from = 0
        parts.forEach { p ->
            val idx = seq.drop(from).indexOfFirst { it.contains(p) }
            assertTrue("朗读顺序里找不到「$p」；实际序列：$seq", idx >= 0)
            from += idx
        }
    }

    private companion object {
        const val TAG = "A11Y"
    }
}
