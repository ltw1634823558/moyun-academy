package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.BattleEvent
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.Position
import com.moyun.academy.core.model.Rarity
import com.moyun.academy.core.model.Scholar
import com.moyun.academy.core.model.SkillType
import com.moyun.academy.core.model.TeamSlot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * P9：BOSS 立绘映射与状态传递。
 *  - 映射覆盖 D3 全 11 关 / D6 全 21 关，非目标领域回退空串；
 *  - artKey 沿 BossSpec → BattleState 传递，且新字段带默认值保证旧存档兼容。
 */
class BossArtMappingTest {

    private val engine = BattleEngine()
    private val scholar = Scholar(
        id = "s1", name = "测试名士", title = "测试",
        domain = Domain.D3, rarity = Rarity.SR,
        skillName = "技", skillType = SkillType.SINGLE_TARGET,
        baseHp = 80, baseAtk = 55, baseDef = 8, crit = 0.05f, speed = 20
    )
    private val slots = listOf(TeamSlot("s1", Position.FRONT))
    private val cards = listOf(
        Card(
            cardId = "c1", kpId = "D3.1.1.001", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
            question = "q", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
            explanation = "", difficulty = 3, mastery = 0.5f
        )
    )

    @Test
    fun `D3全部11关按守关者本名一一取图`() {
        // P42：区间档退役，11 关 11 名一一对应（忘忧兽/迟滞客/紊乱煞/终焉判沿用旧档图）
        val keys = (1..11).map { DomainQuest.bossArtKey(Domain.D3, it) }
        val names = (1..11).map { DomainQuest.bossName(Domain.D3, it) }
        assertThat(keys).doesNotContain("")
        assertThat(keys.toSet()).hasSize(11) // 每名一图不重复
        assertThat(names.toSet()).hasSize(11)
        // 档位代表名沿用旧资源
        assertThat(DomainQuest.bossArtKey(Domain.D3, 1)).isEqualTo("boss_d3_beast")     // 忘忧兽
        assertThat(DomainQuest.bossArtKey(Domain.D3, 4)).isEqualTo("boss_d3_scribe")    // 迟滞客
        assertThat(DomainQuest.bossArtKey(Domain.D3, 7)).isEqualTo("boss_d3_monk")      // 紊乱煞
        assertThat(DomainQuest.bossArtKey(Domain.D3, 11)).isEqualTo("boss_d3_judge")    // 终焉判
    }

    @Test
    fun `D6全部21关按守关者本名循环取图`() {
        // P42：21 关循环 12 名，同名关卡共享同一立绘（名图恒一致的循环形态）
        val keys = (1..21).map { DomainQuest.bossArtKey(Domain.D6, it) }
        assertThat(keys).doesNotContain("")
        assertThat(keys.toSet()).hasSize(12) // 12 名 12 图
        // 第 1 关与第 13 关同为「偏差鬼」：同图
        assertThat(DomainQuest.bossName(Domain.D6, 1)).isEqualTo(DomainQuest.bossName(Domain.D6, 13))
        assertThat(keys[12]).isEqualTo(keys[0])
        // 档位代表名沿用旧资源（按名派生：第 3 关梯度妖、第 5 关注意力魔、第 12 关奇点尊）
        assertThat(DomainQuest.bossArtKey(Domain.D6, 1)).isEqualTo("boss_d6_bias")           // 偏差鬼
        assertThat(DomainQuest.bossArtKey(Domain.D6, 3)).isEqualTo("boss_d6_gradient")       // 梯度妖
        assertThat(DomainQuest.bossArtKey(Domain.D6, 5)).isEqualTo("boss_d6_attention")      // 注意力魔
        assertThat(DomainQuest.bossArtKey(Domain.D6, 12)).isEqualTo("boss_d6_singularity")   // 奇点尊
        assertThat(DomainQuest.bossArtKey(Domain.D6, 13)).isEqualTo("boss_d6_bias")          // 第 13 关循环回偏差鬼
    }

    @Test
    fun `非法章节回退空串`() {
        assertThat(DomainQuest.bossArtKey(Domain.D3, 0)).isEmpty()
        assertThat(DomainQuest.bossArtKey(Domain.D3, -1)).isEmpty()
        assertThat(DomainQuest.bossArtKey(Domain.D8, 0)).isEmpty()
    }

    @Test
    fun `P41五领域按守关者本名分档名图一致`() {
        // D1/D4/D5/D7/D8 每领域 4 关 4 名，立绘与 bossName 同一派生（名图一一对应）
        val expected = mapOf(
            Domain.D1 to listOf(
                "boss_d1_indent_imp", "boss_d1_type_nya",
                "boss_d1_recursion_elder", "boss_d1_compile_sha"
            ),
            Domain.D4 to listOf(
                "boss_d4_relayout_imp", "boss_d4_stack_nya",
                "boss_d4_blank_elder", "boss_d4_flicker_sha"
            ),
            Domain.D5 to listOf(
                "boss_d5_cache_imp", "boss_d5_queue_nya",
                "boss_d5_splitbrain_elder", "boss_d5_storm_sha"
            ),
            Domain.D7 to listOf(
                "boss_d7_rollback_imp", "boss_d7_brokenlink_nya",
                "boss_d7_leakyboat_elder", "boss_d7_redlight_sha"
            ),
            Domain.D8 to listOf(
                "boss_d8_inject_imp", "boss_d8_forge_nya",
                "boss_d8_escalate_elder", "boss_d8_leak_sha"
            )
        )
        expected.forEach { (domain, keys) ->
            val got = (1..4).map { DomainQuest.bossArtKey(domain, it) }
            assertThat(got).doesNotContain("")
            assertThat(got).containsExactlyElementsIn(keys).inOrder()
            // 名与图同一派生：bossName 的循环索引与立绘档位一致
            got.forEachIndexed { i, key ->
                val name = DomainQuest.bossName(domain, i + 1)
                val personaKey = DomainQuest.bossPersona(name).skillName // 名存在于人格表
                assertThat(personaKey).isNotEmpty()
                assertThat(got.count { it == key }).isEqualTo(1) // 每名一图不重复
            }
        }
    }

    @Test
    fun `D2全部12关按守关者本名一一取图`() {
        // P42：全章共用退役，12 关 12 名一一对应（栈底魅沿用 P38 图）
        val keys = (1..12).map { DomainQuest.bossArtKey(Domain.D2, it) }
        assertThat(keys).doesNotContain("")
        assertThat(keys.toSet()).hasSize(12)
        assertThat(DomainQuest.bossArtKey(Domain.D2, 1)).isEqualTo("boss_d2_stack_imp") // 栈底魅
    }

    @Test
    fun `八领域55名守关者名图全量一致`() {
        // P42 统一闸门：bossArtKey 与 bossName 同一循环派生（名图恒一致），
        // 覆盖全部合法章节（D2/D6 为循环领域，含第 13 关起的重名关卡）
        val chapterCounts = mapOf(
            Domain.D1 to 4, Domain.D2 to 12, Domain.D3 to 11, Domain.D4 to 4,
            Domain.D5 to 4, Domain.D6 to 21, Domain.D7 to 4, Domain.D8 to 4
        )
        val allKeys = mutableSetOf<String>()
        chapterCounts.forEach { (domain, maxChapter) ->
            (1..maxChapter).forEach { ch ->
                val name = DomainQuest.bossName(domain, ch)
                val key = DomainQuest.bossArtKey(domain, ch)
                assertThat(key).isNotEmpty()
                assertThat(DomainQuest.bossPersona(name).skillName).isNotEmpty() // 名在人格表
                allKeys += key
            }
        }
        // 全项目 55 名守关者（D1/D4/D5/D7/D8 各 4 + D2 12 + D3 11 + D6 12），每名一图
        assertThat(allKeys).hasSize(55)
    }

    @Test
    fun `bossSpec继承关卡立绘artKey`() {
        val level = DomainQuest.Level(
            id = "D3-2", domain = Domain.D3, chapter = 2, title = "第 2 关",
            bossName = "迷障吏", kpCount = 4, cardCount = 9, difficulty = 3,
            artKey = "boss_d3_beast"
        )
        assertThat(DomainQuest.bossSpec(level).artKey).isEqualTo("boss_d3_beast")
    }

    @Test
    fun `BOSS立绘artKey写入战斗状态`() {
        val boss = DomainQuest.BossSpec("忘忧兽", "第 1 关", 1.0f, 1.0f, "boss_d3_beast")
        val state = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        assertThat(state.bossArtKey).isEqualTo("boss_d3_beast")
        assertThat(state.isBossBattle).isTrue()
    }

    @Test
    fun `普通战斗与旧存档无立绘时为空串`() {
        val normal = engine.createInitialState(cards, slots, mapOf("s1" to scholar))
        assertThat(normal.bossArtKey).isEmpty()
        // 旧快照 JSON 没有 bossArtKey 字段也能反序列化为默认值
        val oldJson = """{"phase":"QUESTION_SHOW","cards":[],"currentIndex":0,"team":[],"enemyHp":1,"enemyMaxHp":1,"enemyAtk":1,"combo":0,"maxCombo":0,"correctCount":0,"firstMoveMine":true,"logs":[],"floating":[],"rngSeed":1}"""
        val restored = Json { ignoreUnknownKeys = true }.decodeFromString<com.moyun.academy.core.model.BattleState>(oldJson)
        assertThat(restored.bossArtKey).isEmpty()
    }

    @Test
    fun `立绘字段不影响学习底线`() {
        val boss = DomainQuest.BossSpec("忘忧兽", "第 1 关", 1.0f, 1.0f, "boss_d3_beast")
        val before = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        val wrong = engine.reduce(before, BattleEvent.Answer("c1", "s1", false, 1000))
        assertThat(wrong.enemyHp).isEqualTo(before.enemyHp)
        assertThat(wrong.bossArtKey).isEqualTo("boss_d3_beast") // 演出字段在状态转移中保持
    }
}
