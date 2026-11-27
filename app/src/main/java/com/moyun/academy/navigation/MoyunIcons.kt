package com.moyun.academy.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 导航图标（裁剪重构：自绘水墨图标集 → Material Icons）。
 *
 * 原 K 模块的 MoyunIcons 是手绘 Path 的 30+ 图标，被 10 个文件引用；
 * 改为标准 Material Icons 后不再维护自绘资源。
 */
object MoyunIcons {
    val Learn: ImageVector = Icons.Filled.MenuBook
    val Stats: ImageVector = Icons.Filled.Assessment
    val Settings: ImageVector = Icons.Filled.Settings

    fun forRoute(route: String): ImageVector = when (route) {
        "stats" -> Stats
        "settings" -> Settings
        else -> Learn
    }
}
