package com.moyun.academy.core.usecase

import android.content.Context
import com.moyun.academy.core.data.BootstrapState
import com.moyun.academy.core.data.importer.ContentImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 首次启动引导：把 assets 中的内容包导入 Room。所有步骤幂等，可安全重复调用。
 *
 * 裁剪后：只做内容导入这一件事。
 * 已移除：玩家状态/货币初始化、名士主表与卡池落库、每日任务生成、周月挑战补齐、
 * 书院经验回填（这些随游戏层一起删除）。
 */
class BootstrapUseCase(
    private val context: Context,
    private val importer: ContentImporter,
    private val bootstrapState: BootstrapState,
    private val refresh: com.moyun.academy.core.data.DataRefreshSignal
) {
    suspend operator fun invoke() = withContext(Dispatchers.IO) {
        // 内容包按「基础 → 进阶」顺序导入；导入天然幂等（package_id 唯一），新增包会在下次启动自动补入。
        // 每个包的导入结果都必须落地到日志：ContentImporter 用 ImportResult.Rejected 表达失败而**不抛异常**，
        // 静默忽略会表现为「启动无报错、首页却一个知识点都没有」——这种状态最难定位。
        var ok = 0
        var skipped = 0
        var rejected = 0
        val errors = mutableListOf<String>()
        try {
            SHIPPED_PACKAGES.forEach { path ->
                // 单个包异常不能中断整条导入链：磁盘写满 / 事务冲突都可能抛异常，
                // 旧实现会让后面的包全部不导入，且 markReady() 永远不执行（首页停在 0/0）。
                val r = runCatching { importContent(path) }.getOrElse { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    android.util.Log.e("Bootstrap", "导入异常 " + path, e)
                    ContentImporter.ImportResult.Rejected(
                        "导入异常：" + (e.message ?: e.javaClass.simpleName)
                    )
                }
                when (r) {
                    is ContentImporter.ImportResult.Success -> ok++
                    is ContentImporter.ImportResult.Skipped -> skipped++
                    is ContentImporter.ImportResult.Rejected -> {
                        rejected++
                        errors += "${path.substringAfterLast('/')} · ${r.reason}"
                        android.util.Log.w("Bootstrap", "拒绝 " + path + "：" + r.reason)
                    }
                }
            }
            bootstrapState.markReady(errors)
            refresh.notifyChanged()
        } finally {
            android.util.Log.i(
                "Bootstrap",
                "内容包导入结束：成功 " + ok + " / 跳过 " + skipped +
                    " / 拒绝 " + rejected + " / 共 " + SHIPPED_PACKAGES.size
            )
        }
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
            "content/d8-supp3-v1.json",
            // 内容扩量：五个薄弱领域各补 2 章（D1.4~D1.5 / D4.4~D4.5 / D5.4~D5.5 /
            // D7.4~D7.5 / D8.4~D8.5），每章 24 KP、每 KP 2 卡，题型以 C1/C2/C3 为主。
            // 必须排在全部补卡包之后：这些包定义新 KP，不依赖既有 KP 挂钩。
            // D1.6 标准库与数据操作：按 runoob Python3 教程补齐现有 D1.1 未覆盖的部分
            // （字符串格式化/常用方法、元组解包、集合运算、文件 with、JSON、日期、正则、
            //  解包星号、迭代协议、内置函数、虚拟环境、模块路径、可变默认参数、LEGB、
            //  生成器流、装饰器顺序、自定义上下文、类型注解运行期、编码边界、复杂度直觉）
            "content/d1-stdlib-v1.json",
            "content/d1-stdlib-supp-v1.json",
            // D4.4 前端工程化与质量（MDN 锚点）
            "content/d4-engineering-v1.json",
            "content/d4-engineering-supp-v1.json",
            // D5.4 可观测性与运维治理
            "content/d5-observability-v1.json",
            "content/d5-observability-supp-v1.json",
            // D7.4 软件交付与发布工程
            "content/d7-delivery-v1.json",
            "content/d7-delivery-supp-v1.json",
            // D8.4 安全工程实践（OWASP / NIST 锚点）
            "content/d8-seceng-v1.json",
            "content/d8-seceng-supp-v1.json",
            // D1.7-9: Java / Go / Rust（runoob 编程语言）
            "content/d1-langs-v2.json",
            // D4.5-6: HTML5 / CSS3（runoob 前端）
            "content/d4-html-css-v2.json",
            // D5.5-6: Node.js / Spring（runoob 后端）
            "content/d5-node-spring-v2.json",
            // D7.5-6: Docker / Linux 进阶（runoob DevOps）
            "content/d7-docker-linux-v2.json",
            // D8.5: Web 安全进阶（OWASP + runoob 安全）
            "content/d8-secadv-v2.json",
            "content/d1-langs-v2-supp.json",
            "content/d4-html-css-v2-supp.json",
            "content/d5-node-spring-v2-supp.json",
            "content/d7-docker-linux-v2-supp.json",
            "content/d8-secadv-v2-supp.json",
            // runoob 缺口：C/C++、MySQL/SQL、Vue.js、PHP
            "content/runoob-gaps-v1.json",
            "content/runoob-gaps-supp-v1.json",
            // 补卡包：给上面 242 个新 KP 各补第 3 张卡，凑满检定 3 题局。
            // 必须晚于其定义包——补卡包只挂既有 KP，定义包不在前面就导入失败。
        )

        /** 足够覆盖 `"package_id"` 出现在文件开头的常见写法；读不到就退回整份读取，不影响正确性。 */
        const val PACKAGE_HEAD_BYTES = 4096

        /** 只读资产开头一小段（冷启动查重用）。纯函数，便于单测。 */
        fun readPackageHead(stream: java.io.InputStream): String {
            val buf = ByteArray(PACKAGE_HEAD_BYTES)
            var n = 0
            while (n < buf.size) {
                val read = stream.read(buf, n, buf.size - n)
                if (read <= 0) break
                n += read
            }
            return if (n == 0) "" else String(buf, 0, n, Charsets.UTF_8)
        }
    }

    private suspend fun importContent(assetPath: String): com.moyun.academy.core.data.importer.ContentImporter.ImportResult {
        // 先只读文件头查「是否已导入」。冷启动时 102 个包基本都已导入，旧实现却把每个包
        // 整份读成字符串再丢掉——几十 MB 的 IO 和内存分配，只为得到一个「跳过」。
        val head = context.assets.open(assetPath).use(::readPackageHead)
        if (importer.alreadyImported(head)) {
            return ContentImporter.ImportResult.Skipped(ContentImporter.packageIdOf(head).orEmpty())
        }
        val json = context.assets.open(assetPath).bufferedReader().use { it.readText() }
        return importer.import(json) // 已导入则自动跳过
    }
}
