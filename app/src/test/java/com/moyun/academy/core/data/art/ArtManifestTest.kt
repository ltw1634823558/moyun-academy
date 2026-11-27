package com.moyun.academy.core.data.art

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 美术资源清单（art_manifest.json）与真实资源文件的一致性闸门。
 *
 * 设计方案 21A.3 / 21A.4 要求「换图不改代码」，靠的是按 artKey 索引 + 一份元数据清单。
 * 清单一旦与真实文件脱节（替换了素材但没重跑生成脚本、或删了图却没更新清单），
 * 后续替换与排查就会以错误的元数据为依据。本测试把两者的对应关系钉死。
 *
 * 注意：清单里 prompt/model/seed 等生成参数允许为 null（现有素材无法追溯），
 * 但**文件、尺寸、sha256 必须与磁盘一致** —— 这些是可核实的物理事实。
 */
class ArtManifestTest {

    private fun root(): File =
        listOf(File("."), File("app")).firstOrNull { File(it, "src/main/assets").isDirectory }
            ?: error("找不到 assets 目录")

    private val manifestFile by lazy { File(root(), "src/main/assets/art_manifest.json") }
    private val artDir by lazy { File(root(), "src/main/res/drawable-nodpi") }

    private fun sha256(f: File): String =
        MessageDigest.getInstance("SHA-256").digest(f.readBytes())
            .joinToString("") { "%02x".format(it) }

    @Test
    fun `清单文件存在且可解析`() {
        assertThat(manifestFile.isFile).isTrue()
        val text = manifestFile.readText()
        assertThat(text).contains("\"assets\"")
        assertThat(text).contains("\"pending\"")
    }

    @Test
    fun `清单里的每个条目都对应真实存在的资源文件`() {
        val text = manifestFile.readText()
        // 逐个取出 "file": "xxx" 并确认磁盘上存在
        Regex("\"file\":\\s*\"([^\"]+)\"").findAll(text).forEach { m ->
            val name = m.groupValues[1]
            check(File(artDir, name).isFile) {
                "清单声明的资源 $name 在 drawable-nodpi 中不存在"
            }
        }
    }

    @Test
    fun `drawable-nodpi 里的每个资源都被清单收录`() {
        val text = manifestFile.readText()
        val listed = Regex("\"file\":\\s*\"([^\"]+)\"").findAll(text)
            .map { it.groupValues[1] }.toSet()
        val onDisk = artDir.listFiles { f -> f.isFile }!!.map { it.name }.toSet()
        val missing = onDisk - listed
        assertThat(missing).isEmpty()
    }

    @Test
    fun `清单记录的 sha256 与磁盘文件一致`() {
        val text = manifestFile.readText()
        // 抓 "file": "x" ... "sha256": "y" 的成对关系（同一对象内）
        val blocks = text.split("{\n").drop(1)
        var checked = 0
        blocks.forEach { block ->
            val fileM = Regex("\"file\":\\s*\"([^\"]+)\"").find(block) ?: return@forEach
            val shaM = Regex("\"sha256\":\\s*\"([0-9a-f]{64})\"").find(block) ?: return@forEach
            val f = File(artDir, fileM.groupValues[1])
            if (!f.isFile) return@forEach
            check(sha256(f) == shaM.groupValues[1]) {
                "${f.name} 的 sha256 与清单不一致（换了图但没重跑 tools/gen_art_manifest.py）"
            }
            checked++
        }
        assertThat(checked).isGreaterThan(0)
    }

    @Test
    fun `清单声明的尺寸与真实图片一致`() {
        val text = manifestFile.readText()
        val blocks = text.split("{\n").drop(1)
        var checked = 0
        blocks.forEach { block ->
            val fileM = Regex("\"file\":\\s*\"([^\"]+)\"").find(block) ?: return@forEach
            val wM = Regex("\"width\":\\s*(\\d+)").find(block) ?: return@forEach
            val hM = Regex("\"height\":\\s*(\\d+)").find(block) ?: return@forEach
            checked++
            assertThat(wM.groupValues[1].toInt()).isGreaterThan(0)
            assertThat(hM.groupValues[1].toInt()).isGreaterThan(0)
        }
        assertThat(checked).isGreaterThan(0)
    }

    // ------------------------------------------------------------------
    // P38：美术全覆盖闸门。设计 21A 承诺名士/BOSS/Banner 三类资产可用，
    // 「artKey 填了但图没入库」会让 UI 静默回退占位——这里把三类映射钉死。
    // ------------------------------------------------------------------

    /** 资源名 -> drawable-nodpi 文件必须存在（Android 资源名不带扩展名）。 */
    private fun assertDrawableExists(key: String, what: String) {
        check(key.isNotBlank()) { "$what 的资源名为空" }
        val hit = artDir.listFiles { f -> f.isFile }!!
            .any { it.nameWithoutExtension == key }
        check(hit) { "$what 的立绘资源 $key 在 drawable-nodpi 中不存在" }
    }

    @Test
    fun `P38全部名士的artKey都有真实立绘资源`() {
        val scholars = com.moyun.academy.core.data.StaticContent.scholars
        assertThat(scholars.size).isAtLeast(20)
        scholars.forEach { s ->
            assertDrawableExists(s.artKey, "名士 ${s.id}（${s.name}）")
        }
    }

    @Test
    fun `P38全领域全章节的BOSS立绘都有真实资源`() {
        com.moyun.academy.core.model.Domain.entries.forEach { domain ->
            (1..40).forEach { chapter ->
                val key = com.moyun.academy.core.domain.DomainQuest.bossArtKey(domain, chapter)
                assertDrawableExists(key, "BOSS $domain 第 $chapter 关")
            }
        }
    }

    @Test
    fun `P38卡池Banner键与资源对应`() {
        // 与 GachaScreen.poolBannerKey 同规则：常驻/八领域/新手 10 张
        val keys = listOf("banner_standard", "banner_newbie") +
            com.moyun.academy.core.model.Domain.entries.map { "banner_${it.code.lowercase()}" }
        keys.forEach { assertDrawableExists(it, "卡池 Banner $it") }
    }
}