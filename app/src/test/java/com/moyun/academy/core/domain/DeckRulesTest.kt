package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.SrsState
import org.junit.Test

/**
 * 自选卡组规则单测（P22）。
 *
 * 覆盖三件会影响用户真实感受的事：
 *  1. 名字校验（空/超长/重名）——错在入口比错在列表里好；
 *  2. 选点上限——拒绝时必须**不改集合**，否则用户以为勾上了、保存后却少一个；
 *  3. 开战取卡顺序——到期优先、弱项补位、结果稳定（同输入同顺序，便于复现问题）。
 */
class DeckRulesTest {

    private val now = 1_700_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    private fun card(id: String, kp: String, mastery: Float = 0f) = Card(
        cardId = id,
        kpId = kp,
        domain = Domain.D3,
        type = CardType.SINGLE_CHOICE,
        question = "q-$id",
        options = listOf("A"),
        correctOptionIndexes = listOf(0),
        explanation = "",
        difficulty = 2,
        mastery = mastery
    )

    private fun srs(id: String, dueAt: Long) = SrsState(cardId = id, dueAt = dueAt)

    // ---------------- 命名 ----------------

    @Test
    fun `名称去首尾空白并压掉连续空格`() {
        val r = DeckRules.validateName("  操作系统的  进程调度 ")
        assertThat(r).isInstanceOf(DeckRules.NameCheck.Ok::class.java)
        assertThat((r as DeckRules.NameCheck.Ok).name).isEqualTo("操作系统的 进程调度")
    }

    @Test
    fun `空名与纯空白被拒`() {
        assertThat(DeckRules.validateName("")).isInstanceOf(DeckRules.NameCheck.Invalid::class.java)
        assertThat(DeckRules.validateName("   ")).isInstanceOf(DeckRules.NameCheck.Invalid::class.java)
    }

    @Test
    fun `超过十六字被拒`() {
        val ok = "一二三四五六七八九十一二三四五六"
        assertThat(ok.length).isEqualTo(DeckRules.NAME_MAX)
        assertThat(DeckRules.validateName(ok)).isInstanceOf(DeckRules.NameCheck.Ok::class.java)
        val tooLong = ok + "七"
        val r = DeckRules.validateName(tooLong)
        assertThat(r).isInstanceOf(DeckRules.NameCheck.Invalid::class.java)
        assertThat((r as DeckRules.NameCheck.Invalid).reason).contains("16")
    }

    @Test
    fun `重名按不区分大小写拒绝`() {
        val r = DeckRules.validateName("OS", existingNames = listOf("os"))
        assertThat(r).isInstanceOf(DeckRules.NameCheck.Invalid::class.java)
    }

    @Test
    fun `改自己的名字时不算重名`() {
        val r = DeckRules.validateName("OS", existingNames = listOf("OS"), ignoreName = "OS")
        assertThat(r).isInstanceOf(DeckRules.NameCheck.Ok::class.java)
    }

    // ---------------- 选点上限 ----------------

    @Test
    fun `勾选与取消勾选`() {
        val added = DeckRules.toggle(emptySet(), "D3.1.1.001")
        assertThat(added.selected).containsExactly("D3.1.1.001")
        assertThat(added.rejected).isFalse()

        val removed = DeckRules.toggle(added.selected, "D3.1.1.001")
        assertThat(removed.selected).isEmpty()
    }

    @Test
    fun `达到上限后再勾选被拒且集合不变`() {
        val full = (1..DeckRules.MAX_KPS).map { "D3.1.1.$it" }.toSet()
        val r = DeckRules.toggle(full, "D3.9.9.999")
        assertThat(r.rejected).isTrue()
        assertThat(r.selected).hasSize(DeckRules.MAX_KPS)
        // 被拒时不能把新点塞进去（否则保存后数量超限，用户看到的计数是假的）
        assertThat(r.selected).doesNotContain("D3.9.9.999")
    }

    @Test
    fun `满额时仍可取消已有勾选`() {
        val full = (1..DeckRules.MAX_KPS).map { "D3.1.1.$it" }.toSet()
        val r = DeckRules.toggle(full, "D3.1.1.1")
        assertThat(r.rejected).isFalse()
        assertThat(r.selected).hasSize(DeckRules.MAX_KPS - 1)
    }

    // ---------------- 开战取卡 ----------------

    @Test
    fun `到期卡优先且按到期时间升序`() {
        val cards = listOf(card("c1", "kp1"), card("c2", "kp2"), card("c3", "kp3"))
        val srs = mapOf(
            "c1" to srs("c1", now + day),        // 未到期
            "c2" to srs("c2", now - day),        // 到期更早
            "c3" to srs("c3", now - 1)           // 刚到期
        )
        val picked = DeckRules.pickCards(cards, srs, now, 5)
        assertThat(picked.map { it.cardId }).containsExactly("c2", "c3", "c1").inOrder()
    }

    @Test
    fun `卡组选卡最久没练的先出 不会每次都是同一批`() {
        // 卡组是练习局、不写排期：只按到期时间和 cardId 排的话，这几张到期卡的顺序永远不变
        val cards = (1..5).map { card("c$it", "kp1") }
        val srs = cards.associate { it.cardId to srs(it.cardId, now - day) }
        // 第一局：没练过的按 cardId 出前两张
        assertThat(DeckRules.pickCards(cards, srs, now, 2).map { it.cardId })
            .containsExactly("c1", "c2").inOrder()
        // 第二局：刚练过的 c1、c2 排到最后，换成没练过的 c3、c4
        val afterFirst = mapOf("c1" to 1_000L, "c2" to 1_001L)
        assertThat(DeckRules.pickCards(cards, srs, now, 2, afterFirst).map { it.cardId })
            .containsExactly("c3", "c4").inOrder()
        // 全部练过之后：最早练过的先再来一遍
        val all = mapOf("c1" to 1_000L, "c2" to 1_001L, "c3" to 1_002L, "c4" to 1_003L, "c5" to 1_004L)
        assertThat(DeckRules.pickCards(cards, srs, now, 2, all).map { it.cardId })
            .containsExactly("c1", "c2").inOrder()
    }

    @Test
    fun `到期不足时用掌握度最低的补位`() {
        val cards = listOf(
            card("c1", "kp1", mastery = 0.8f),
            card("c2", "kp2", mastery = 0.1f),
            card("c3", "kp3", mastery = 0.5f)
        )
        val srs = mapOf(
            "c1" to srs("c1", now + day),
            "c2" to srs("c2", now + day),
            "c3" to srs("c3", now + day)
        )
        val picked = DeckRules.pickCards(cards, srs, now, 2)
        assertThat(picked.map { it.cardId }).containsExactly("c2", "c3").inOrder()
    }

    @Test
    fun `没复习过的卡按到期处理`() {
        val cards = listOf(card("c1", "kp1"), card("c2", "kp2"))
        // c1 没有 SRS 行（dueAt 视为 0），应排在 c2 之前
        val picked = DeckRules.pickCards(cards, mapOf("c2" to srs("c2", now + day)), now, 5)
        assertThat(picked.map { it.cardId }).containsExactly("c1", "c2").inOrder()
    }

    @Test
    fun `同分时按卡号稳定排序`() {
        val cards = listOf(card("c3", "kp3", 0.2f), card("c1", "kp1", 0.2f), card("c2", "kp2", 0.2f))
        val picked = DeckRules.pickCards(cards, emptyMap(), now, 5)
        assertThat(picked.map { it.cardId }).containsExactly("c1", "c2", "c3").inOrder()
    }

    @Test
    fun `题数上限与空输入`() {
        val cards = (1..10).map { card("c$it", "kp$it") }
        assertThat(DeckRules.pickCards(cards, emptyMap(), now, 3)).hasSize(3)
        assertThat(DeckRules.pickCards(cards, emptyMap(), now, 0)).isEmpty()
        assertThat(DeckRules.pickCards(emptyList(), emptyMap(), now, 5)).isEmpty()
    }

    // ---------------- 统计 ----------------

    @Test
    fun `统计知识点数_卡数_到期数_平均掌握度`() {
        val cards = listOf(card("c1", "kp1"), card("c2", "kp1"), card("c3", "kp2"))
        val srs = mapOf(
            "c1" to srs("c1", now - 1),      // 到期
            "c2" to srs("c2", now + day),    // 未到期
            "c3" to srs("c3", now - day)     // 到期
        )
        val s = DeckRules.summarize(
            kpIds = listOf("kp1", "kp2"),
            cards = cards,
            srs = srs,
            masteryByKp = mapOf("kp1" to 0.4f, "kp2" to 0.8f),
            now = now
        )
        assertThat(s.kpCount).isEqualTo(2)
        assertThat(s.liveKpCount).isEqualTo(2)
        assertThat(s.cardCount).isEqualTo(3)
        assertThat(s.dueCount).isEqualTo(2)
        assertThat(s.avgMastery).isWithin(0.001f).of(0.6f)
        assertThat(s.missingKps).isEmpty()
        assertThat(s.startable).isTrue()
    }

    @Test
    fun `内容包里已不存在的知识点计入缺失`() {
        val s = DeckRules.summarize(
            kpIds = listOf("kp1", "gone"),
            cards = listOf(card("c1", "kp1")),
            srs = emptyMap(),
            masteryByKp = mapOf("kp1" to 0.5f),
            now = now
        )
        assertThat(s.kpCount).isEqualTo(2)
        assertThat(s.liveKpCount).isEqualTo(1)
        assertThat(s.missingKps).containsExactly("gone")
    }

    @Test
    fun `选了知识点但一张卡都没有时不可开战`() {
        val s = DeckRules.summarize(
            kpIds = listOf("kp1"),
            cards = emptyList(),
            srs = emptyMap(),
            masteryByKp = mapOf("kp1" to 0f),
            now = now
        )
        assertThat(s.cardCount).isEqualTo(0)
        assertThat(s.startable).isFalse()
        assertThat(s.avgMastery).isEqualTo(0f)
    }

    // ---------------- 题目级成员（v10） ----------------

    @Test
    fun `只钉题目不选知识点也算组成立`() {
        val s = DeckRules.summarize(
            kpIds = emptyList(),
            cards = listOf(card("c1", "kp1")),
            srs = emptyMap(),
            masteryByKp = emptyMap(),
            now = now,
            cardIds = listOf("c1")
        )
        assertThat(s.kpCount).isEqualTo(0)
        assertThat(s.cardCount).isEqualTo(1)
        assertThat(s.startable).isTrue()
    }

    @Test
    fun `钉住的题恰好落在成员知识点下时只算一次`() {
        val s = DeckRules.summarize(
            kpIds = listOf("kp1"),
            cards = listOf(card("c1", "kp1"), card("c2", "kp1")),
            srs = emptyMap(),
            masteryByKp = mapOf("kp1" to 0.4f),
            now = now,
            cardIds = listOf("c1")
        )
        // 知识点展开出 c1+c2，再钉 c1 —— 去重后仍是 2 张，不是 3 张
        assertThat(s.cardCount).isEqualTo(2)
    }

    @Test
    fun `钉住的题不属于任何成员知识点时仍计入`() {
        val s = DeckRules.summarize(
            kpIds = listOf("kp1"),
            cards = listOf(card("c1", "kp1"), card("c9", "kp9")),
            srs = emptyMap(),
            masteryByKp = mapOf("kp1" to 0.4f),
            now = now,
            cardIds = listOf("c9")
        )
        assertThat(s.cardCount).isEqualTo(2)
    }


    @Test
    fun `空卡组统计为零而不是崩`() {
        val s = DeckRules.summarize(emptyList(), emptyList(), emptyMap(), emptyMap(), now)
        assertThat(s.kpCount).isEqualTo(0)
        assertThat(s.startable).isFalse()
    }
}
