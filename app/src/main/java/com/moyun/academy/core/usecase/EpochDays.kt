package com.moyun.academy.core.usecase

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 作答时间戳 → 本地自然日的 epochDay。
 *
 * P15 研习台账与 P37 学习曲线都必须按**设备本地时区**分桶；抽出来共用一处，
 * 避免两条曲线在夏令时/跨日边界给出不同答案。
 */
internal object EpochDays {
    fun of(timestampMs: Long, zone: ZoneId): Long =
        LocalDate.ofInstant(Instant.ofEpochMilli(timestampMs), zone).toEpochDay()
}
