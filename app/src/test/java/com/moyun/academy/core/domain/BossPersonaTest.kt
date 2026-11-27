package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * P10：BOSS 人格化文案 + 演出快照。
 *  - 23 个 BOSS 均有完整文案（技能名 + 登场/受击/胜/负台词），未收录名回退通用；
 *  - 文案沿 BossSpec → BattleState 传递，新字段带默认值保证旧存档兼容；
 *  - lastFx 在 advance 清 floating 后仍保留，且 seq 递增驱动每次出招演出；
 *  - 绝技（不写 logs）也写 lastFx——修复 P9 遗留的绝技不触发演出问题；
 *  - 文案/演出不参与伤害公式，守住「答对才出招 + mastery 系数」学习底线。
 */
class BossPersonaTest {

    private val engine = BattleEngine()
    private val scholar = Scholar(
        id = "s1", name = "测试名士", title = "测试",
        domain = Domain.D3, rarity = Rarity.SR,
        skillName = "拥塞控制", skillType = SkillType.SINGLE_TARGET,
        baseHp = 80, baseAtk = 55, baseDef = 8, crit = 0.0f, speed = 20,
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
    private val boss = DomainQuest.BossSpec(
        name = "忘忧兽", title = "第 1 关 · 计算机基础", hpMultiplier = 1f, atkMultiplier = 1f,
        artKey = "boss_d3_beast", skillName = "噬忆之爪", entryLine = "凡入此关者，记忆皆归吾有。",
        hitLine = "唔…竟被尔等伤到。", winLine = "尔等所学，已成吾之食粮。", loseLine = "…竟有人记得清清楚楚。"
    )

    @Test
    fun `D3全部11关BOSS都有完整人格文案`() {
        val names = (1..11).map { DomainQuest.bossName(Domain.D3, it) }
        assertThat(names.toSet().size).isEqualTo(11) // 11 关名字不重复
        names.forEach { name ->
            val p = DomainQuest.bossPersona(name)
            assertThat(p.skillName).isNotEmpty()
            assertThat(p.entryLine).isNotEmpty()
            assertThat(p.hitLine).isNotEmpty()
            assertThat(p.winLine).isNotEmpty()
            assertThat(p.loseLine).isNotEmpty()
        }
    }

    @Test
    fun `D6全部12个BOSS都有完整人格文案`() {
        val names = (1..12).map { DomainQuest.bossName(Domain.D6, it) }
        assertThat(names.toSet().size).isEqualTo(12)
        names.forEach { name ->
            val p = DomainQuest.bossPersona(name)
            assertThat(p.skillName).isNotEmpty()
            assertThat(p.entryLine).isNotEmpty()
            assertThat(p.hitLine).isNotEmpty()
            assertThat(p.winLine).isNotEmpty()
            assertThat(p.loseLine).isNotEmpty()
        }
    }

    @Test
    fun `未收录BOSS名回退通用文案而非空`() {
        val p = DomainQuest.bossPersona("未知守关者")
        assertThat(p.skillName).isNotEmpty()
        assertThat(p.entryLine).isNotEmpty()
    }

    @Test
    fun `bossSpec从关卡BOSS名注入全部文案`() {
        val level = DomainQuest.Level(
            id = "D3-1", domain = Domain.D3, chapter = 1, title = "第 1 关",
            bossName = "奇点尊", kpCount = 4, cardCount = 9, difficulty = 3
        )
        val spec = DomainQuest.bossSpec(level)
        assertThat(spec.skillName).isEqualTo("奇点湮灭")
        assertThat(spec.entryLine).contains("奇点")
        assertThat(spec.winLine).isNotEmpty()
        assertThat(spec.loseLine).isNotEmpty()
    }

    @Test
    fun `BOSS文案写入战斗状态且普通战斗为空`() {
        val s = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        assertThat(s.bossSkillName).isEqualTo("噬忆之爪")
        assertThat(s.bossEntryLine).contains("记忆")
        assertThat(s.bossHitLine).contains("伤")
        assertThat(s.bossWinLine).contains("食粮")
        assertThat(s.bossLoseLine).contains("记得")

        val normal = engine.createInitialState(cards, slots, mapOf("s1" to scholar))
        assertThat(normal.bossSkillName).isEmpty()
        assertThat(normal.bossEntryLine).isEmpty()
    }

    @Test
    fun `旧存档快照缺新字段时按默认值兼容`() {
        val oldJson = """{"phase":"QUESTION_SHOW","cards":[],"currentIndex":0,"team":[],"enemyHp":1,"enemyMaxHp":1,"enemyAtk":1,"combo":0,"maxCombo":0,"correctCount":0,"firstMoveMine":true,"logs":[],"floating":[],"rngSeed":1}"""
        val restored = Json { ignoreUnknownKeys = true }.decodeFromString<BattleState>(oldJson)
        assertThat(restored.lastFx).isNull()
        assertThat(restored.bossSkillName).isEmpty()
        assertThat(restored.bossEntryLine).isEmpty()
    }

    @Test
    fun `答对写入演出快照且跨题保留seq递增`() {
        val s0 = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        assertThat(s0.lastFx).isNull()

        val s1 = engine.reduce(s0, BattleEvent.Answer("c1", "s1", true, 1000))
        assertThat(s1.lastFx).isNotNull()
        assertThat(s1.lastFx!!.seq).isEqualTo(1)
        assertThat(s1.lastFx!!.kind).isEqualTo(FloatingText.Kind.DAMAGE)
        assertThat(s1.lastFx!!.skillName).isEqualTo("拥塞控制")
        // advance 清了 floating 但保留 lastFx（这是 P9 bug 的根治点）
        assertThat(s1.floating).isEmpty()
        assertThat(s1.lastFx!!.text).contains("-")

        val s2 = engine.reduce(s1, BattleEvent.Answer("c2", "s1", true, 1000))
        assertThat(s2.lastFx!!.seq).isEqualTo(2)
    }

    @Test
    fun `答错写入HURT快照不触发BOSS出招演出`() {
        val s0 = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        val s1 = engine.reduce(s0, BattleEvent.Answer("c1", "s1", false, 1000))
        assertThat(s1.lastFx).isNotNull()
        assertThat(s1.lastFx!!.kind).isEqualTo(FloatingText.Kind.HURT)
        assertThat(s1.enemyHp).isEqualTo(s0.enemyHp) // 答错不掉敌血
    }

    @Test
    fun `绝技写lastFx且用名士真实技能名`() {
        val s0 = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        val s1 = engine.reduce(s0, BattleEvent.UseUltimate("s1"))
        assertThat(s1.lastFx).isNotNull()
        assertThat(s1.lastFx!!.kind).isEqualTo(FloatingText.Kind.CRIT)
        assertThat(s1.lastFx!!.skillName).isEqualTo("拥塞控制")
        assertThat(s1.lastFx!!.text).contains("拥塞控制")
        assertThat(s1.lastFx!!.text).doesNotContain("绝技 -")
        assertThat(s1.enemyHp).isLessThan(s0.enemyHp) // 绝技确实造成伤害
    }

    @Test
    fun `BOSS文案与演出不参与伤害公式`() {
        val plain = engine.createInitialState(cards, slots, mapOf("s1" to scholar))
        val withBoss = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss.copy(hpMultiplier = 1f, atkMultiplier = 1f))
        val plainHit = engine.reduce(plain, BattleEvent.Answer("c1", "s1", true, 1000))
        val bossHit = engine.reduce(withBoss, BattleEvent.Answer("c1", "s1", true, 1000))
        // 同为 1.0 倍率、同 mastery、同 combo → 伤害一致，文案/演出字段无副作用
        assertThat(bossHit.enemyMaxHp - bossHit.enemyHp).isEqualTo(plainHit.enemyMaxHp - plainHit.enemyHp)
    }

    @Test
    fun `新五领域BOSS都有完整人格文案`() {
        // P28 内容扩到五新领域后，闯关守关者回退通用名号（「守关者」×3 关毫无性格）。
        // P29 补上魅/魇/叟/煞家族的名号与台词；立绘仍回退墨山剪影占位（同 D2，21A.4 路径）。
        listOf(Domain.D1, Domain.D4, Domain.D5, Domain.D7, Domain.D8).forEach { d ->
            val names = (1..4).map { DomainQuest.bossName(d, it) }
            assertThat(names.toSet().size).isEqualTo(4) // 各领域名号不重复
            names.forEach { name ->
                val p = DomainQuest.bossPersona(name)
                assertThat(p.skillName).isNotEmpty()
                assertThat(p.entryLine).isNotEmpty()
                assertThat(p.hitLine).isNotEmpty()
                assertThat(p.winLine).isNotEmpty()
                assertThat(p.loseLine).isNotEmpty()
            }
        }
    }
}
