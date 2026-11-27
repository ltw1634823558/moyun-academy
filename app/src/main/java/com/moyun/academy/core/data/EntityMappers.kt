package com.moyun.academy.core.data

import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint

/** Room 实体 ↔ 领域模型映射（边界转换，保持 core-model 纯 Kotlin）。 */

/** KP 实体 → 领域知识点。 */
fun KnowledgePointEntity.toKp(): KnowledgePoint = KnowledgePoint(
    kpId = kpId,
    domain = Domain.from(domainPath.take(2)),
    title = title,
    statement = statement,
    difficulty = difficulty,
    targetLevel = targetLevel,
    currentLevel = currentLevel,
    mastery = mastery,
    sourceRef = sourceRef,
    sortOrder = sortOrder
)
