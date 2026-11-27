package com.moyun.academy.core.model

import kotlinx.serialization.Serializable

/** 战斗状态机（8.7）。 */
@Serializable
enum class BattlePhase {
    IDLE, TEAM_CONFIRM, FIRST_MOVE, QUESTION_SHOW, ANSWER_INPUT, RESOLVE, BATTLE_WIN, BATTLE_LOSE, SETTLE
}

/** 单名士战斗态。rage 上限 150，满 100 可放技能（8.4/8.6）。 */
@Serializable
data class BattleScholarState(
    val scholarId: String,
    val name: String,
    val rarity: Rarity,
    val position: Position,
    val skillType: SkillType,
    val hp: Int,
    val maxHp: Int,
    val atk: Int,
    val def: Int,
    val crit: Float,
    val rage: Int,
    val skillName: String,
    /** P34：技能等级（L1~L7），只影响绝技倍率；普通答对伤害口径不变。 */
    val skillLevel: Int = 1,
    val paletteSeed: Int = 0,
    val artKey: String = ""
) {
    val isDown: Boolean get() = hp <= 0
    val canUltimate: Boolean get() = !isDown && rage >= 100
}

/** 伤害飘字 / 反馈事件（20.2 反馈层）。 */
@Serializable
data class FloatingText(
    val id: Long,
    val scholarId: String,
    val text: String,
    val kind: Kind
) {
    @Serializable
    enum class Kind { DAMAGE, CRIT, HEAL, HURT, RAGE, MISS }
}

/**
 * P10：单击演出快照。引擎 reduce 后 advance 会清空 floating（换题），但 UI 仍需知道
 * 「刚这一击」的类型/技能名/序号来触发 BOSS 抖动与技能横幅，故单独存一份不可变快照，
 * advance 时保留、下次出招覆盖。带 seq 递增保证每次出招都能触发 LaunchedEffect。
 */
@Serializable
data class BattleFx(
    val seq: Int,
    val kind: FloatingText.Kind,
    val skillName: String = "",
    val text: String = "",
    /**
     * P11：出招名士的技能类型。UI 据此选独立粒子演出（SkillFxMotif.of）。
     * 带默认值 null 保证 P10 旧存档快照反序列化不受影响；答错(HURT)分支不写类型 → 不演出。
     */
    val skillType: SkillType? = null
)

/**
 * 检定战斗规格（P25）。
 *
 * 升级检定不是「点一下按钮」，而是一场真实作答：从题库抽 2~3 题、全对才算通过。
 * 为了复用战斗页的十种题型与判分链路，检定以 `practice=true` 的战斗形式进行
 * （不写 SRS、不计战绩、不发经验金币），只在结算时按真实对错推进等级/星级。
 */
@Serializable
data class ExamSpec(
    val kind: Kind,
    /** SCHOLAR_STAR 时必填：被检定名士。 */
    val scholarId: String = "",
    /** KP_LEVEL 时必填：被检定知识点。 */
    val kpId: String = "",
    /** 展示名（战斗页/结算页用），如「名士检定 · 网络学士」「升级检定 · 进程与线程」。 */
    val title: String = "",
    /** 检定前的等级（KP 的 currentLevel 或名士星级），用于「Lv.1 → Lv.2」的对照。 */
    val levelBefore: Int = 1,
    /**
     * P26：本次检定针对的能力等级（L1~L5）。
     * 抽题时优先取「正好这一级」的题；不确定的是，题库里该级题可能不足 2 道。
     */
    val level: Int = 1,
    /** P26：实际抽到的「该级题」数量（结算页据此说明本次是否含补位题）。 */
    val exactCount: Int = 0,
    /** P26：补位题数量（等级与该级不同，只是在题库不足时凑够题量）。 */
    val fillerCount: Int = 0
) {
    @Serializable
    enum class Kind { SCHOLAR_STAR, KP_LEVEL }
}

/** 逐题明细日志（17.2：生成战斗日志，不写库）。 */
@Serializable
data class BattleLogEntry(
    val cardId: String,
    val scholarId: String,
    val correct: Boolean,
    val costMs: Long,
    val damage: Int,
    val masteryUsed: Float,
    val critTriggered: Boolean,
    val rageAfter: Int
)

/** 战斗结算数据（20.3）。 */
@Serializable
data class BattleResult(
    val win: Boolean,
    val total: Int,
    val correct: Int,
    val maxCombo: Int,
    val exp: Int,
    val gold: Int,
    val logs: List<BattleLogEntry>
) {
    val accuracy: Float get() = if (total == 0) 0f else correct.toFloat() / total
}

/**
 * 不可变战斗状态。reduce(state, event) 返回新状态（17.2 纯函数）。
 * rngSeed 为确定性随机源，保证同输入同输出（事件顺序无关性测试的关键）。
 */
@Serializable
data class BattleState(
    val phase: BattlePhase,
    val cards: List<Card>,
    val currentIndex: Int,
    val team: List<BattleScholarState>,
    val enemyHp: Int,
    val enemyMaxHp: Int,
    val enemyAtk: Int,
    val combo: Int,
    val maxCombo: Int,
    val correctCount: Int,
    val firstMoveMine: Boolean,
    val logs: List<BattleLogEntry>,
    val floating: List<FloatingText>,
    val rngSeed: Long,
    val result: BattleResult? = null,
    /**
     * 专项练习标记（P6）：true 时结算**不写库**（不计 SRS / 战斗记录 / 掌握度 / 成就），
     * 用于「面试自测」——练习不应消耗复习排期，也不该把练习战绩混进真实统计。
     * 放在 state 里而不是 ViewModel 里，是因为退出重进要靠 BattleStateStore 恢复这个属性。
     */
    val practice: Boolean = false,
    /**
     * 领域闯关（P8）：守关 BOSS 名与关卡 id。空字符串=普通战斗（遗忘怪兽），
     * 带默认值保证 BattleStateStore 里旧快照反序列化不受影响。
     */
    val bossName: String = "",
    val bossTitle: String = "",
    val questLevelId: String = "",
    /** P9：守关 BOSS 立绘资源名；带默认值保证 BattleStateStore 旧快照兼容。 */
    val bossArtKey: String = "",
    /**
     * P10：单击演出快照（含 seq/类型/技能名）。advance 清 floating 但保留本字段，
     * 让 BOSS 抖动与技能横幅在中途题目也能真实触发；null=尚无出招。
     */
    val lastFx: BattleFx? = null,
    /** P10：BOSS 人格化文案（技能名 + 登场/受击/胜负台词），均由 bossSpec 注入。 */
    val bossSkillName: String = "",
    val bossEntryLine: String = "",
    val bossHitLine: String = "",
    val bossWinLine: String = "",
    val bossLoseLine: String = "",
    /** P25：检定战斗规格；null = 普通/练习战斗。带默认值保证旧快照反序列化不受影响。 */
    val exam: ExamSpec? = null
) {
    val isBossBattle: Boolean get() = bossName.isNotBlank()
    val currentCard: Card? get() = cards.getOrNull(currentIndex)
    val total: Int get() = cards.size
    val frontline: List<BattleScholarState> get() = team.filter { it.position == Position.FRONT && !it.isDown }
    val anyAlive: Boolean get() = team.any { !it.isDown }
}

/** 战斗事件（17.2）。 */
sealed interface BattleEvent {
    data class Answer(val cardId: String, val scholarId: String, val correct: Boolean, val costMs: Long) : BattleEvent
    data object Timeout : BattleEvent
    data class UseUltimate(val scholarId: String) : BattleEvent
    data object Skip : BattleEvent
    data object Flee : BattleEvent
}
