package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * P11：逐 SkillType 独立粒子演出——领域层数据契约验证。
 *  - 5 种 SkillType → 5 个不同母题，参数（粒子数/时长/中文标签）齐全且各异；
 *  - 引擎在答对/绝技写出招技能类型，答错(HURT)不写（UI 据此不演出，守「答对才出招」）；
 *  - 新字段带默认值，P10 及更早的 BattleFx 旧快照反序列化兼容；
 *  - 演出为纯表现层，不参与伤害公式。
 */
class SkillFxTest {

    private val engine = BattleEngine()
    private fun scholar(type: SkillType) = Scholar(
        id = "s1", name = "测试名士", title = "测试",
        domain = Domain.D3, rarity = Rarity.SR,
        skillName = "测试绝技", skillType = type,
        baseHp = 80, baseAtk = 55, baseDef = 8, crit = 0f, speed = 20,
        initialRage = 100
    )
    private val slots = listOf(TeamSlot("s1", Position.FRONT))
    private val cards = listOf(
        Card(
            cardId = "c1", kpId = "D3.1.1.001", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
            question = "q1", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
            explanation = "", difficulty = 3, mastery = 0.5f
        ),
        Card(
            cardId = "c2", kpId = "D3.1.1.002", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
            question = "q2", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
            explanation = "", difficulty = 3, mastery = 0.5f
        )
    )

    @Test
    fun `五种技能类型映射到五个不同母题且参数齐全`() {
        val motifs = SkillType.entries.map { SkillFxMotif.of(it) }
        assertThat(motifs.toSet().size).isEqualTo(5) // 一一对应，不撞车
        motifs.forEach {
            assertThat(it.label).isNotEmpty()
            assertThat(it.particleCount).isGreaterThan(0)
            assertThat(it.durationMs).isGreaterThan(0)
        }
    }

    @Test
    fun `技能类型与母题的具体对应关系`() {
        assertThat(SkillFxMotif.of(SkillType.SINGLE_TARGET)).isEqualTo(SkillFxMotif.SLASH)
        assertThat(SkillFxMotif.of(SkillType.AREA)).isEqualTo(SkillFxMotif.SHOCKWAVE)
        assertThat(SkillFxMotif.of(SkillType.HEAL)).isEqualTo(SkillFxMotif.BLOOM)
        assertThat(SkillFxMotif.of(SkillType.SHIELD)).isEqualTo(SkillFxMotif.WARD)
        assertThat(SkillFxMotif.of(SkillType.SUPPORT)).isEqualTo(SkillFxMotif.AURA)
    }

    @Test
    fun `未知或空技能类型回退单体斩击不为空`() {
        assertThat(SkillFxMotif.of(null)).isEqualTo(SkillFxMotif.SLASH)
    }

    @Test
    fun `答对写出出招名士的技能类型`() {
        SkillType.entries.forEach { type ->
            val s0 = engine.createInitialState(cards, slots, mapOf("s1" to scholar(type)))
            val s1 = engine.reduce(s0, BattleEvent.Answer("c1", "s1", true, 1000))
            assertThat(s1.lastFx).isNotNull()
            assertThat(s1.lastFx!!.skillType).isEqualTo(type)
        }
    }

    @Test
    fun `答错HURT不写技能类型故UI不演出玩家出招`() {
        val s0 = engine.createInitialState(cards, slots, mapOf("s1" to scholar(SkillType.AREA)))
        val s1 = engine.reduce(s0, BattleEvent.Answer("c1", "s1", false, 1000))
        assertThat(s1.lastFx!!.kind).isEqualTo(FloatingText.Kind.HURT)
        assertThat(s1.lastFx!!.skillType).isNull()
        assertThat(s1.enemyHp).isEqualTo(s0.enemyHp) // 答错不掉血
    }

    @Test
    fun `绝技写出招名士技能类型沿用普通出招演出`() {
        SkillType.entries.forEach { type ->
            val s0 = engine.createInitialState(cards, slots, mapOf("s1" to scholar(type)))
            val s1 = engine.reduce(s0, BattleEvent.UseUltimate("s1"))
            assertThat(s1.lastFx).isNotNull()
            assertThat(s1.lastFx!!.skillType).isEqualTo(type)
        }
    }

    @Test
    fun `P10旧BattleFx快照缺skillType时按默认值null兼容`() {
        val oldJson = """{"seq":3,"kind":"DAMAGE","skillName":"拥塞控制","text":"-42"}"""
        val restored = Json { ignoreUnknownKeys = true }.decodeFromString<BattleFx>(oldJson)
        assertThat(restored.seq).isEqualTo(3)
        assertThat(restored.skillName).isEqualTo("拥塞控制")
        assertThat(restored.skillType).isNull() // 旧快照没有类型 → UI 按无演出处理，不崩
        assertThat(SkillFxMotif.of(restored.skillType)).isEqualTo(SkillFxMotif.SLASH)
    }

    @Test
    fun `演出字段不参与伤害公式`() {
        val slash = scholar(SkillType.SINGLE_TARGET)
        val area = scholar(SkillType.AREA).copy() // 同属性，仅技能类型不同
        val s1 = engine.createInitialState(cards, slots, mapOf("s1" to slash))
        val s2 = engine.createInitialState(cards, slots, mapOf("s1" to area))
        val r1 = engine.reduce(s1, BattleEvent.Answer("c1", "s1", true, 1000))
        val r2 = engine.reduce(s2, BattleEvent.Answer("c1", "s1", true, 1000))
        // 相同 ATK/mastery/combo → 伤害一致；skillType 只影响演出，不影响数值
        assertThat(r1.lastFx!!.skillType).isNotEqualTo(r2.lastFx!!.skillType)
        assertThat(s1.enemyHp - r1.enemyHp).isEqualTo(s2.enemyHp - r2.enemyHp)
    }
}
