package com.moyun.academy.core.data.importer

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.StaticContent
import com.moyun.academy.core.model.Domain
import org.junit.Test

/**
 * P19 名士—知识点绑定的一致性闸门。
 *
 * 背景：`GrowScholarUseCase.evolveStar`（设计里唯一涨战力的路径）依赖 `scholar_kp` 交叉表
 * 取擅长 KP；而 `GetBiographyUseCase` 的知识点传记也依赖同一份绑定。一旦 StaticContent 里
 * 绑定了内容包中不存在的 kpId，这两条链路都会静默失效（查到空 → 返回「尚未绑定知识点」）。
 *
 * 本测试把「绑定必须真实存在于已发布内容包」变成硬断言：
 *  - 每位名士至少绑定 1 个 KP（否则进化/传记双双空转）；
 *  - 绑定的 kpId 必须能在 assets 内容包中找到（防止手写 KP ID 漂移）；
 *  - 绑定的 KP 必须属于该名士的领域（跨领域绑定是配置错误）。
 */
class ScholarKpBindingTest {

    private val validator = ContentValidator()

    /** 与 ShippedContentTest 一致的加载策略：优先 classpath，回退到 src/main/assets。 */
    private fun load(path: String): String {
        javaClass.classLoader?.getResourceAsStream(path)?.bufferedReader()?.use { return it.readText() }
        val name = path.substringAfterLast('/')
        val file = java.io.File("src/main/assets/content/$name")
        check(file.isFile) { "找不到内容包 $name（当前目录 ${file.absolutePath}）" }
        return file.readText()
    }

    /**
     * 自动发现 assets/content 下的全部内容包（与 ContentLibraryGateTest 同法）。
     * 此前这里是 BootstrapUseCase.SHIPPED_PACKAGES 的手写镜像，注释还专门提醒
     * 「新增包时两处需同步」——P27/P28 连续两次欠下这笔同步债。改成自动发现后，
     * 新增内容包零维护，绑定校验永远覆盖全库。
     */
    private fun discoverPackages(): List<String> {
        val dir = listOf(
            java.io.File("src/main/assets/content"),
            java.io.File("app/src/main/assets/content")
        ).firstOrNull { it.isDirectory }
            ?: error("找不到 assets/content 目录")
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }!!
            .sortedBy { it.name }
            .map { "content/${it.name}" }
    }

    private fun shippedKps(): Map<String, Domain> = discoverPackages()
        .flatMap { path ->
            val ok = validator.validate(load(path)) as ContentValidator.ValidationResult.Ok
            ok.pkg.kps
        }
        .associate { it.kpId to it.domain }

    @Test
    fun `每位名士至少绑定一个擅长知识点`() {
        assertThat(StaticContent.scholars).isNotEmpty()
        StaticContent.scholars.forEach { s ->
            assertThat(s.kpIds).isNotEmpty()
        }
    }

    @Test
    fun `绑定的知识点全部真实存在于已发布内容包`() {
        val shipped = shippedKps()
        val dangling = StaticContent.scholars.flatMap { s ->
            s.kpIds.filter { it !in shipped }.map { "${s.id} -> $it" }
        }
        assertThat(dangling).isEmpty()
    }

    @Test
    fun `绑定的知识点必须属于该名士的领域`() {
        val shipped = shippedKps()
        val crossDomain = StaticContent.scholars.flatMap { s ->
            s.kpIds.mapNotNull { kpId ->
                val d = shipped[kpId] ?: return@mapNotNull null
                if (d != s.domain) "${s.id}(${s.domain}) -> $kpId($d)" else null
            }
        }
        assertThat(crossDomain).isEmpty()
    }

    @Test
    fun `kpIds 内无重复`() {
        StaticContent.scholars.forEach { s ->
            assertThat(s.kpIds).containsNoDuplicates()
        }
    }

    @Test
    fun `设计八大主干领域各有名士`() {
        // P28 把内容扩到八领域后，D1/D4/D5/D7/D8 曾零名士——领域池拿全体凑数、池名说谎，
        // 新领域答题也不产好感。P29 补全后，每领域至少一位拟人是硬要求。
        val byDomain = StaticContent.scholars.groupBy { it.domain }
        com.moyun.academy.core.model.Domain.entries.forEach { d ->
            check(byDomain[d]?.isNotEmpty() == true) { "领域 $d 没有名士" }
        }
        // 设计 11A.1 规划 20–30 位（规划值），下限 20 是本阶段的达成线
        assertThat(StaticContent.scholars.size).isAtLeast(20)
    }

    @Test
    fun `领域卡池成员必须属于该领域`() {
        // 此前「领域池若无专属名士回退全体」让池名与内容脱节（「编程语言·结交池」里没有编程语言名士）。
        // 八领域各有名士后回退不再触发；此断言把「池名即承诺」固化下来。
        StaticContent.allPools.filter { it.domain != null }.forEach { pool ->
            pool.members.forEach { m ->
                val scholar = StaticContent.scholarMap[m.scholarId]
                check(scholar != null) { "池 ${pool.id} 引用不存在的名士 ${m.scholarId}" }
                check(scholar.domain == pool.domain) {
                    "池 ${pool.id}（${pool.domain}）混入了 ${scholar.domain} 名士 ${m.scholarId}"
                }
            }
        }
    }

    @Test
    fun `专精池成员必须真在该二级领域绑定KP`() {
        val spec = StaticContent.allPools.filter { it.specialty != null }
        check(spec.size >= 20) { "专精池不应为空（设计 11A.3 第 4 类），实际 ${spec.size}" }
        spec.forEach { pool ->
            val branch = pool.specialty!!
            pool.members.forEach { m ->
                val scholar = StaticContent.scholarMap[m.scholarId]
                check(scholar != null) { "专精池 ${pool.id} 引用不存在的名士 ${m.scholarId}" }
                check(scholar.kpIds.any { it.startsWith("$branch.") }) {
                    "专精池 ${pool.id} 混入了未在 $branch 绑定 KP 的名士 ${m.scholarId}"
                }
            }
        }
    }
}
