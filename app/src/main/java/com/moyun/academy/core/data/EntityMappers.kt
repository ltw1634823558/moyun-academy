package com.moyun.academy.core.data

import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.model.*

/** Room 实体 ↔ 领域模型映射（边界转换，保持 core-model 纯 Kotlin）。 */

fun ScholarEntity.toScholar(): Scholar = Scholar(
    id = scholarId,
    name = name,
    title = subDomain.ifBlank { name },
    domain = Domain.from(mainDomain.take(2)),
    rarity = rarityIntToEnum(rarity),
    skillName = skillId,
    skillType = SkillType.entries.getOrNull(skillType) ?: SkillType.SINGLE_TARGET,
    baseHp = baseHp, baseAtk = baseAtk, baseDef = baseDef,
    crit = crit, speed = speed,
    artKey = artKey, paletteSeed = paletteSeed, biography = biography
)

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

fun rarityIntToEnum(v: Int): Rarity = when (v) { 6 -> Rarity.UR; 5 -> Rarity.SSR; 4 -> Rarity.SR; else -> Rarity.R }
fun rarityToInt(r: Rarity): Int = when (r) { Rarity.R -> 3; Rarity.SR -> 4; Rarity.SSR -> 5; Rarity.UR -> 6 }

/** 领域名士 → Room 主表实体（Bootstrap 落库，补齐 P0 阶段只写 progress 未写主表的缺口）。 */
fun Scholar.toEntity(archetype: Int = 1): ScholarEntity = ScholarEntity(
    scholarId = id,
    name = name,
    archetype = archetype,
    rarity = rarityToInt(rarity),
    mainDomain = domain.code,
    subDomain = title,
    skillType = skillType.ordinal,
    baseHp = baseHp, baseAtk = baseAtk, baseDef = baseDef,
    skillId = skillName, crit = crit, speed = speed,
    artKey = artKey, paletteSeed = paletteSeed, biography = biography
)

/** 领域卡池 → Room 卡池实体。type: 0 常驻 / 1 领域 / 2 新手 / 3 专精（P36，二级领域从 id 派生，零迁移）。 */
fun GachaPool.toEntity(): GachaPoolEntity = GachaPoolEntity(
    id = id,
    name = name,
    type = when {
        specialty != null -> 3
        isNewbie -> 2
        domain != null -> 1
        else -> 0
    },
    domain = domain?.code,
    isOpen = true   // 恒开放：禁止任何解锁
)

fun PoolMember.toEntity(poolId: String): PoolScholarEntity =
    PoolScholarEntity(poolId = poolId, scholarId = scholarId, weight = weight)

/** Room 卡池（含成员 + 名士主表）→ 领域 GachaPool，供抽卡 UseCase 使用。 */
fun toGachaPool(
    pool: GachaPoolEntity,
    members: List<PoolScholarEntity>,
    scholars: List<ScholarEntity>
): GachaPool {
    val rarityBy = scholars.associate { it.scholarId to rarityIntToEnum(it.rarity) }
    return GachaPool(
        id = pool.id,
        name = pool.name,
        domain = pool.domain?.let { Domain.from(it) },
        isNewbie = pool.type == 2,
        isOpen = pool.isOpen,
        members = members.map { PoolMember(it.scholarId, rarityBy[it.scholarId] ?: Rarity.R, it.weight) }
    )
}

/** 成就：Room 实体 ↔ 领域模型（P2-5）。 */
fun AchievementEntity.toModel(): Achievement = Achievement(
    id = id, title = title, description = description,
    target = target, progress = progress,
    unlocked = unlocked, unlockedAt = unlockedAt
)

fun Achievement.toEntity(): AchievementEntity = AchievementEntity(
    id = id, title = title, description = description,
    target = target, progress = progress,
    unlocked = unlocked, unlockedAt = unlockedAt
)
