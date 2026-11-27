package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.model.Position

/**
 * TeamEditor（P1-8 / P1-9）：编辑上阵名士——最多 6 人，前后排。
 * P1 以 scholar_progress.owned 作为上阵依据（own=true 即视为上阵），
 * 通过 rank/level 上限约束编队位（玩家等级解锁编队位，但不用于卡池锁）。
 */
class TeamEditorUseCase(private val scholarDao: ScholarDao) {

    data class Result(val team: List<Pair<String, Position>>, val reason: String? = null)

    /** 读取当前已拥有名士作为编队（前 3 前排、后 3 后排）。 */
    suspend fun currentTeam(): List<Pair<String, Position>> =
        scholarDao.ownedProgressOnce().take(MAX_SLOTS).mapIndexed { i, p ->
            p.scholarId to if (i < 3) Position.FRONT else Position.BACK
        }

    /** 校验编队合法性：人数<=6、id 均存在且已拥有。 */
    suspend fun validate(team: List<Pair<String, Position>>): Result {
        if (team.size > MAX_SLOTS) return Result(emptyList(), "最多 6 名名士上阵")
        val owned = scholarDao.ownedProgressOnce().map { it.scholarId }.toSet()
        val invalid = team.filter { it.first !in owned }
        if (invalid.isNotEmpty()) return Result(emptyList(), "名士未拥有: ${invalid.map { it.first }}")
        return Result(team)
    }

    companion object { const val MAX_SLOTS = 6 }
}
