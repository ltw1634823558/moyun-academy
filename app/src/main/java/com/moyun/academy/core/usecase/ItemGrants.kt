package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.entity.PlayerItemEntity

/**
 * 道具入账助手（P31）：四个产出点（战斗结算/每日任务/签到/月挑战）共用的加算写入。
 * 幂等语义由调用方保证（与金叶子同款：每个产出点各有防刷门槛），这里只做「加 N」。
 */
suspend fun GameDao.grantItems(drops: Map<String, Int>) {
    val real = drops.filterValues { it > 0 }
    if (real.isEmpty()) return
    upsertItems(real.map { (id, n) ->
        PlayerItemEntity(itemId = id, count = (item(id)?.count ?: 0) + n)
    })
}
