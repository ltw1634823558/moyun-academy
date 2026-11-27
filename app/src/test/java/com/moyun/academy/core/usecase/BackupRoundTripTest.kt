package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.room.entity.ScholarProgressEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * 备份「导出 → 校验 → 导入」闭环单测（P5）。
 *
 * 为什么必须单测：P5 真机端到端验证时抓到过——导出的 JSON 里**没有 version 字段**
 * （kotlinx.serialization 默认不编码默认值），结果自家校验器以「缺少版本号」把它拒了：
 * 导出的备份自己都恢复不了。这类 bug 只有把「编码出来的文本」直接喂给校验器才能稳定复现。
 */
class BackupRoundTripTest {

    private fun payload(
        kps: List<BackupUseCase.KpProgress> = listOf(
            BackupUseCase.KpProgress("D3.1.1.001", 0.75f, 3),
            BackupUseCase.KpProgress("D6.1.1.001", 0f, 1)
        ),
        srs: List<BackupUseCase.SrsSnapshot> = listOf(
            BackupUseCase.SrsSnapshot("D3.1.1.001-C1", 2.5f, 3, 2, 1_700_000_000_000L, 0),
            BackupUseCase.SrsSnapshot("D6.1.1.001-C1", 2.0f, 1, 1, 1_700_000_100_000L, 1)
        )
    ) = BackupUseCase.Payload(
        exportedAt = 1_700_000_000_000L,
        kps = kps,
        progress = listOf(ScholarProgressEntity(scholarId = "sch_net", owned = true)),
        currency = CurrencyEntity(userId = "me", token = 888, leaf = 12),
        pity = emptyList(),
        battles = emptyList(),
        srs = srs
    )

    @Test
    fun `导出的备份必须能被自己的校验器接受`() {
        val text = BackupUseCase.json.encodeToString(payload())
        val summary = BackupValidator.validate(text).getOrElse { error("自家导出的备份被校验器拒绝：${it.message}") }
        assertThat(summary.version).isEqualTo(BackupValidator.SUPPORTED_VERSION)
        assertThat(summary.kpCount).isEqualTo(2)
        assertThat(summary.scholarCount).isEqualTo(1)
    }

    @Test
    fun `导出内容必须带 version 字段`() {
        val text = BackupUseCase.json.encodeToString(payload())
        assertThat(text).contains("\"version\"")
        assertThat(text).contains("\"exportedAt\"")
    }

    @Test
    fun `不编码默认值时导出的文件会被拒绝（回归防线）`() {
        // 复现 P5 的原始 bug：默认序列化配置不写默认值 → 校验器以「缺少版本号」拒绝
        val legacy = Json { prettyPrint = true }.encodeToString(payload())
        assertThat(legacy).doesNotContain("\"version\"")
        val result = BackupValidator.validate(legacy)
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("版本")
    }

    @Test
    fun `导出内容不含 API Key`() {
        val text = BackupUseCase.json.encodeToString(payload())
        assertThat(text).doesNotContain("apiKey")
        assertThat(text).doesNotContain("api_key")
    }

    @Test
    fun `复习排期必须随备份一起落盘并可校验`() {
        val text = BackupUseCase.json.encodeToString(payload())
        val summary = BackupValidator.validate(text).getOrThrow()
        assertThat(summary.srsCount).isEqualTo(2)
        // 排期里的到期时间不能丢：否则恢复后所有卡立刻到期，复习节奏被重置
        assertThat(text).contains("dueDate")
        assertThat(text).contains("1700000000000")
    }

    @Test
    fun `闯关记录随备份落盘并可校验`() {
        val withQuests = payload().copy(
            quests = listOf(
                com.moyun.academy.core.domain.DomainQuest.ClearRecord("D3-1", 3),
                com.moyun.academy.core.domain.DomainQuest.ClearRecord("D6-1", 2)
            )
        )
        val text = BackupUseCase.json.encodeToString(withQuests)
        val summary = BackupValidator.validate(text).getOrThrow()
        assertThat(summary.questCount).isEqualTo(2)
        assertThat(text).contains("\"levelId\"")
        assertThat(text).contains("D3-1")
    }

    @Test
    fun `书院状态随备份落盘并可还原`() {
        val withAcademy = payload().copy(
            playerState = com.moyun.academy.core.data.room.entity.PlayerStateEntity(
                userId = "default", level = 4, exp = 700, gold = 1234,
                stamina = 12, lastStaminaAt = 1_700_000_500_000L
            )
        )
        val text = BackupUseCase.json.encodeToString(withAcademy)
        BackupValidator.validate(text).getOrThrow()
        assertThat(text).contains("playerState")
        assertThat(text).contains("\"gold\": 1234")   // prettyPrint 带空格
        val decoded = BackupUseCase.json.decodeFromString<BackupUseCase.Payload>(text)
        // 等级/经验/金币/体力都必须原样还原：否则换机后书院养成归零
        assertThat(decoded.playerState?.level).isEqualTo(4)
        assertThat(decoded.playerState?.exp).isEqualTo(700)
        assertThat(decoded.playerState?.stamina).isEqualTo(12)
    }

    @Test
    fun `旧备份没有书院状态时按兼容处理`() {
        // P21 之前的备份：没有 playerState 字段（其余必填字段仍在，可直接解码）
        val legacyJson = """{"version":1,"exportedAt":1700000000000,
            "kps":[{"kpId":"D3.1.1.001","mastery":0.5,"level":2}],"progress":[],
            "currency":null,"pity":[],"battles":[]}"""
        val summary = BackupValidator.validate(legacyJson).getOrThrow()
        assertThat(summary.kpCount).isEqualTo(1)
        // 旧备份不含 playerState → 解码为 null → 导入时保留本地书院状态（不清零用户等级）
        val decoded = BackupUseCase.json.decodeFromString<BackupUseCase.Payload>(legacyJson)
        assertThat(decoded.playerState).isNull()
    }

    @Test
    fun `卡组随备份落盘并可还原`() {
        val withDecks = payload().copy(
            decks = listOf(
                DeckUseCase.DeckSnapshot(
                    id = "deck-1", name = "进程调度",
                    createdAt = 1_700_000_000_000L, updatedAt = 1_700_000_100_000L,
                    kpIds = listOf("D3.1.1.001", "D3.1.1.002")
                )
            )
        )
        val text = BackupUseCase.json.encodeToString(withDecks)
        // 校验器必须照旧放行（加密/校验逻辑不该因为多一个字段就变）
        BackupValidator.validate(text).getOrThrow()
        assertThat(text).contains("decks")
        val decoded = BackupUseCase.json.decodeFromString<BackupUseCase.Payload>(text)
        assertThat(decoded.decks).hasSize(1)
        assertThat(decoded.decks!!.first().name).isEqualTo("进程调度")
        // 成员顺序与内容必须原样带走：换机后卡组内容不能变
        assertThat(decoded.decks!!.first().kpIds)
            .containsExactly("D3.1.1.001", "D3.1.1.002").inOrder()
    }

    @Test
    fun `旧备份没有卡组字段时按兼容处理`() {
        // P22 之前的备份：没有 decks 字段 → 解码为 null → 导入时保留本地卡组（不清空）
        val legacyJson = """{"version":1,"exportedAt":1700000000000,
            "kps":[{"kpId":"D3.1.1.001","mastery":0.5,"level":2}],"progress":[],
            "currency":null,"pity":[],"battles":[]}"""
        val decoded = BackupUseCase.json.decodeFromString<BackupUseCase.Payload>(legacyJson)
        assertThat(decoded.decks).isNull()
    }

    @Test
    fun `闯关记录非法星级会被拒绝`() {
        val bad = """{"version":1,"exportedAt":1700000000000,
            "kps":[{"kpId":"D3.1.1.001","mastery":0.5,"level":2}],"progress":[],
            "quests":[{"levelId":"D3-1","stars":9}]}"""
        val result = BackupValidator.validate(bad)
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("星级")
    }

    @Test
    fun `旧备份没有排期字段时按兼容处理`() {
        val legacyJson = """{"version":1,"exportedAt":1700000000000,
            "kps":[{"kpId":"D3.1.1.001","mastery":0.5,"level":2}],"progress":[]}"""
        val summary = BackupValidator.validate(legacyJson).getOrThrow()
        assertThat(summary.kpCount).isEqualTo(1)
        assertThat(summary.srsCount).isEqualTo(0)
    }

    @Test
    fun `排期里非法的 ease 会被拒绝`() {
        val bad = """{"version":1,"exportedAt":1700000000000,
            "kps":[{"kpId":"D3.1.1.001","mastery":0.5,"level":2}],"progress":[],
            "srs":[{"cardId":"c1","ease":9.9,"intervalDays":1,"repetitions":1,"dueDate":0,"lapses":0}]}"""
        val result = BackupValidator.validate(bad)
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("ease")
    }

    @Test
    fun `本地缺失的知识点会被列为兼容性警告而不是阻断`() {
        val summary = BackupValidator.validate(
            BackupUseCase.json.encodeToString(payload())
        ).getOrThrow()
        val warnings = BackupValidator.compatibilityWarnings(
            summary = summary,
            localKpIds = setOf("D3.1.1.001"),      // 本地没有 D6.1.1.001
            backupKpIds = setOf("D3.1.1.001", "D6.1.1.001")
        )
        assertThat(warnings).isNotEmpty()
        assertThat(warnings.first()).contains("跳过")
    }

    // ---------------- P24：金叶子 ----------------

    @Test
    fun `旧备份里的零金叶子在恢复时补足开服礼`() {
        // P23 及更早的备份里 leaf 恒为 0（当时零产出）；原样恢复等于让用户失去十连能力
        val old = CurrencyEntity(userId = "me", token = 300, leaf = 0)
        val restored = BackupUseCase.restoreCurrency(old)

        assertThat(restored.leaf).isEqualTo(com.moyun.academy.core.domain.LeafEconomy.WELCOME_GRANT)
        assertThat(restored.token).isEqualTo(300)   // 其它字段原样
        assertThat(restored.userId).isEqualTo("me")
    }

    @Test
    fun `已有金叶子的备份原样恢复不上浮`() {
        val cur = CurrencyEntity(userId = "me", token = 300, leaf = 12)
        assertThat(BackupUseCase.restoreCurrency(cur).leaf).isEqualTo(12)
    }

    @Test
    fun `知识点里程碑标记随备份往返`() {
        val text = BackupUseCase.json.encodeToString(
            payload(kps = listOf(
                BackupUseCase.KpProgress("D3.1.1.001", 0.9f, 4, leafMilestoneAwarded = true),
                BackupUseCase.KpProgress("D6.1.1.001", 0.2f, 2)
            ))
        )
        val back = BackupUseCase.json.decodeFromString<BackupUseCase.Payload>(text)

        assertThat(back.kps.first().leafMilestoneAwarded).isTrue()
        assertThat(back.kps.last().leafMilestoneAwarded).isFalse()
    }
}
