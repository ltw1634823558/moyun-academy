package com.moyun.academy.core.data

import com.moyun.academy.core.domain.DomainQuest.BossSpec
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.ExamSpec
import com.moyun.academy.core.usecase.StartBattleUseCase
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 专项练习/错题本 → 战斗页的配置传递（P6）。
 *
 * 为什么用内存单例而不是导航参数：战斗路由是固定的 "battle"，
 * 往 route 里塞枚举/题数既丑又要解析；配置由发起页写好、战斗页读走即可。
 * 练习配置不需要跨进程存活（App 被杀 = 回到默认日常复习）。
 */
@Singleton
class PracticeConfigStore @Inject constructor() {

    /** 当前待开始的战斗配置；null = 普通日常复习（主页「开始战斗」）。 */
    var pending: Config? = null

    /** 发起一次专项练习/错题重练。 */
    fun set(config: Config) { pending = config }

    fun consume(): Config? {
        val c = pending
        pending = null
        return c
    }

    data class Config(
        val strategy: StartBattleUseCase.PickStrategy,
        val domainFilter: Domain? = null,
        val typeFilter: CardType? = null,
        val practice: Boolean = true,
        val limit: Int = 5,
        /** 发起来源（用于战斗页标题与结算提示）：专项练习 / 错题本 / 领域闯关 */
        val source: Source = Source.PRACTICE,
        /** 领域闯关（P8）：守关 BOSS 参数；非空即走 BOSS 战。 */
        val boss: BossSpec? = null,
        /** 领域闯关的关卡 id（如 D3-1），用于通关后写星级。 */
        val questLevelId: String = "",
        /**
         * 自选卡组（P22）：组成员知识点。DECK 策略必填——
         * 传知识点而不是卡片，与卡组成员口径一致（内容包补卡后自动纳入）。
         */
        val deckKpIds: List<String> = emptyList(),
        /** 卡组名，用于战斗页标题（「卡组·进程调度」），空则不显示。 */
        val deckName: String = "",
        /**
         * 升级检定（P25）：出题范围知识点。EXAM 策略必填——
         * 知识点升级传 1 个 KP；名士升星传其绑定的全部 KP。
         */
        val examKpIds: List<String> = emptyList(),
        /** 检定选题轮换量（当前等级），保证每次检定换一批题。 */
        val examRotation: Int = 0,
        /** P26：本次检定针对的能力等级——决定抽哪一级的题。 */
        val examLevel: Int = 1,
        /** 检定规格；非空即检定战斗（结算时按真实对错推进等级/星级）。 */
        val exam: ExamSpec? = null
    ) {
        val isQuest: Boolean get() = source == Source.QUEST
        val isExam: Boolean get() = source == Source.EXAM || exam != null

        /**
         * P25：本场战斗的「意图指纹」，写进战斗快照，用来判断退出后重进是不是同一场。
         *
         * 背景：此前 `startBattle` 只要发现有存档就直接恢复，完全不管本次是从哪个入口进来的。
         * 结果是从日常战斗退出后，点「专项练习 / 卡组 / 闯关 / 检定」拿到的仍是上一场日常复习——
         * 用户的新意图被静默丢弃。
         */
        fun modeKey(): String = listOf(
            strategy.name, source.name, practice.toString(), limit.toString(),
            domainFilter?.code ?: "-", typeFilter?.name ?: "-",
            deckKpIds.sorted().joinToString(","),
            exam?.kind?.name ?: "-", exam?.scholarId ?: "-", exam?.kpId ?: "-",
            examKpIds.sorted().joinToString(","), examLevel.toString(),
            questLevelId
        ).joinToString("|")
    }

    enum class Source { PRACTICE, WRONG_BOOK, QUEST, DECK, EXAM }
}
