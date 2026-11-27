package com.moyun.academy.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 自绘图标家族「墨韵线性」（docs/墨韵算力录-UI规格.md 第十一节）。
 *
 * 家族同源五要素（所有图标必须一致，缺一即破坏家族感）：
 *  1. 线宽：1.8f（24dp 网格），圆端点 + 圆接头
 *  2. 透视：正视平面，无立体投影
 *  3. 圆角：转角一律圆接头处理，无尖角
 *  4. 留白率：图形占 24dp 网格约 83%（四周各留 ~2dp），对齐 2 的倍数
 *  5. 光源：无（纯线性，不做高光）
 *
 * 风格参考新中式奢雅门类（黛青+描金的线性表达），造型全部原创：
 * 毛笔 / 双人 / 礼盒 / 简牍 / 罗盘 / 令旗 / 书卷 / 靶心 / 错题卷 / 火焰 / 循环 / 回头箭。
 * 通过 Icon(tint=...) 统一染色，路径本身不关心颜色。
 */
object MoyunIcons {

    /** 家族参数：只在这里改，全家族同步。 */
    private const val STROKE = 1.8f

    private fun ImageVector.Builder.strokePath(
        block: PathBuilder.() -> Unit
    ) = path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = STROKE,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block
    )

    /** 学习 · 毛笔（笔杆 + 笔头三角） */
    val Learn: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 4f); lineTo(12f, 12.5f)              // 笔杆
                moveTo(9.5f, 12.5f); lineTo(14.5f, 12.5f)        // 笔箍
                moveTo(9.5f, 12.5f)
                quadTo(8.5f, 17f, 12f, 20f)           // 笔锋左缘
                quadTo(15.5f, 17f, 14.5f, 12.5f)      // 笔锋右缘
            }
        }.build()
    }

    /** 名士 · 双人（大小双头 + 肩弧） */
    val Team: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                // 前人
                moveTo(9f, 8.5f)
                quadTo(9f, 5.2f, 12f, 5.2f)
                quadTo(15f, 5.2f, 15f, 8.5f)
                quadTo(15f, 11.5f, 12f, 11.5f)
                quadTo(9f, 11.5f, 9f, 8.5f)
                moveTo(5f, 19.5f)
                quadTo(5.5f, 14.5f, 12f, 14.5f)
                quadTo(18.5f, 14.5f, 19f, 19.5f)
            }
        }.build()
    }

    /** 结交 · 礼盒（盒体 + 缎带十字 + 蝴蝶结） */
    val Gacha: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(4.5f, 11f); lineTo(19.5f, 11f)             // 盒盖
                lineTo(19.5f, 13.5f); lineTo(4.5f, 13.5f); close()
                moveTo(6f, 13.5f); lineTo(6f, 19.5f)              // 盒身
                lineTo(18f, 19.5f); lineTo(18f, 13.5f)
                moveTo(12f, 11f); lineTo(12f, 19.5f)              // 缎带
                moveTo(12f, 11f)
                quadTo(8.5f, 10.2f, 9f, 7.8f)          // 结左
                quadTo(10.8f, 6.6f, 12f, 11f)
                quadTo(13.2f, 6.6f, 15f, 7.8f)         // 结右
                quadTo(15.5f, 10.2f, 12f, 11f)
            }
        }.build()
    }

    /** 统计 · 简牍（三根简条 + 上下编绳） */
    val Stats: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(6.5f, 8f); lineTo(6.5f, 16f)                // 短简
                moveTo(12f, 5f); lineTo(12f, 16f)                  // 长简
                moveTo(17.5f, 10f); lineTo(17.5f, 16f)             // 中简
                moveTo(4f, 6f); lineTo(20f, 6f)                    // 上编绳
                moveTo(4f, 18f); lineTo(20f, 18f)                  // 下编绳
            }
        }.build()
    }

    /** 设置 · 罗盘（外圈 + 指针菱形 + 中心点） */
    val Settings: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 4.5f)
                quadTo(18.5f, 4.5f, 18.5f, 12f)
                quadTo(18.5f, 19.5f, 12f, 19.5f)
                quadTo(5.5f, 19.5f, 5.5f, 12f)
                quadTo(5.5f, 4.5f, 12f, 4.5f)
                moveTo(12f, 7.5f); lineTo(15f, 12f)                // 指针
                lineTo(12f, 16.5f); lineTo(9f, 12f); close()
            }
        }.build()
    }

    /** 编队 · 令旗（旗杆 + 三角旗） */
    val Formation: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(6.5f, 4f); lineTo(6.5f, 20f)                 // 旗杆
                moveTo(6.5f, 5.5f)
                lineTo(18.5f, 8.5f)                                // 旗面上缘
                lineTo(6.5f, 12.5f)                                // 旗面下缘
            }
        }.build()
    }

    /** 图鉴 · 书卷（开卷双页 + 书脊） */
    val Codex: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 6.5f)
                quadTo(9f, 4.8f, 4.5f, 5.5f)            // 左页上缘
                lineTo(4.5f, 17f)
                quadTo(9f, 16.3f, 12f, 18f)             // 左页下缘
                moveTo(12f, 6.5f)
                quadTo(15f, 4.8f, 19.5f, 5.5f)          // 右页上缘
                lineTo(19.5f, 17f)
                quadTo(15f, 16.3f, 12f, 18f)            // 右页下缘
                moveTo(12f, 6.5f); lineTo(12f, 18f)                // 书脊
            }
        }.build()
    }

    /** 专项练习 · 靶心（双环 + 靶心点） */
    val Practice: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 5f)
                quadTo(18.9f, 5f, 18.9f, 12f)
                quadTo(18.9f, 19f, 12f, 19f)
                quadTo(5.1f, 19f, 5.1f, 12f)
                quadTo(5.1f, 5f, 12f, 5f)
                moveTo(12f, 8.5f)
                quadTo(15.4f, 8.5f, 15.4f, 12f)
                quadTo(15.4f, 15.5f, 12f, 15.5f)
                quadTo(8.6f, 15.5f, 8.6f, 12f)
                quadTo(8.6f, 8.5f, 12f, 8.5f)
            }
            // 靶心实心点
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 11f)
                quadTo(13.1f, 11f, 13.1f, 12f)
                quadTo(13.1f, 13f, 12f, 13f)
                quadTo(10.9f, 13f, 10.9f, 12f)
                quadTo(10.9f, 11f, 12f, 11f)
            }
        }.build()
    }

    /** 错题本 · 叹号（书册 + 书脊 + 感叹号） */
    val WrongBook: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(6f, 4.5f); lineTo(16.5f, 4.5f)               // 书封
                lineTo(16.5f, 19.5f); lineTo(6f, 19.5f); close()
                moveTo(9f, 4.5f); lineTo(9f, 19.5f)                 // 书脊线
                moveTo(12.5f, 8.5f); lineTo(12.5f, 13.5f)           // 叹号竖
            }
            path(fill = SolidColor(Color.Black)) {                  // 叹号点
                moveTo(12.5f, 15.5f)
                quadTo(13.3f, 15.5f, 13.3f, 16.3f)
                quadTo(13.3f, 17.1f, 12.5f, 17.1f)
                quadTo(11.7f, 17.1f, 11.7f, 16.3f)
                quadTo(11.7f, 15.5f, 12.5f, 15.5f)
            }
        }.build()
    }

    /** 战斗 · 火焰（怒气/出招，单线火苗） */
    val Flame: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 3.5f)
                quadTo(14.5f, 7f, 17f, 9.5f)             // 右缘上
                quadTo(19f, 12.5f, 17.5f, 15.8f)
                quadTo(16f, 19f, 12f, 19.5f)             // 右缘下
                quadTo(8f, 19f, 6.5f, 15.8f)
                quadTo(5f, 12.5f, 7f, 9.5f)              // 左缘
                quadTo(9.5f, 7f, 12f, 3.5f)
                moveTo(12f, 10.5f)
                quadTo(13.8f, 12.5f, 13.2f, 14.8f)       // 内焰
                quadTo(12.6f, 16.8f, 10.8f, 16.2f)
                quadTo(9.2f, 15.4f, 10.4f, 13.2f)
                quadTo(11f, 12f, 12f, 10.5f)
            }
        }.build()
    }

    /** 通用 · 循环箭头（刷新/重练） */
    val Refresh: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(19f, 12f)
                quadTo(19f, 16f, 15.5f, 18.3f)           // 外弧下
                quadTo(12f, 20.5f, 8.2f, 18.8f)
                quadTo(5f, 17.3f, 4.2f, 14f)
                moveTo(4.5f, 8.5f); lineTo(4.5f, 14.2f)             // 箭杆
                lineTo(10f, 14.2f)                                  // 箭头横
                moveTo(19f, 12f)
                quadTo(19f, 8f, 15.5f, 5.7f)             // 外弧上
                quadTo(12f, 3.5f, 8.2f, 5.2f)
                quadTo(5.6f, 6.5f, 4.6f, 9f)
            }
        }.build()
    }

    /** 通用 · 回头箭（返回/退出） */
    val Back: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(14.5f, 5.5f); lineTo(8f, 12f)                 // 箭杆
                lineTo(14.5f, 18.5f)
            }
        }.build()
    }

    /** 通用 · 圆勾（已选/达成） */
    val Check: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(5f, 12.5f); lineTo(10f, 17.5f)               // 勾
                lineTo(19f, 7f)
            }
        }.build()
    }

    /** 通用 · 空心圆（未选） */
    val RadioOff: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 5f)
                quadTo(18.9f, 5f, 18.9f, 12f)
                quadTo(18.9f, 19f, 12f, 19f)
                quadTo(5.1f, 19f, 5.1f, 12f)
                quadTo(5.1f, 5f, 12f, 5f)
            }
        }.build()
    }

    /** 领域闯关 · 令旗（旗杆 + 三角旗面 + 星），守关/关卡印记 */
    val Quest: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                // 旗杆
                moveTo(6f, 21f); lineTo(6f, 3f)
                // 旗面：从杆顶飘出的三角旗，右侧带回折
                moveTo(6f, 4f)
                lineTo(18f, 4f)
                lineTo(14.5f, 9f)
                lineTo(18f, 14f)
                lineTo(6f, 14f)
                // 旗面中心一颗小星（闯关星级意象）
                moveTo(10f, 8.2f); lineTo(10.9f, 9.4f)
                lineTo(12.4f, 9.4f); lineTo(11.2f, 10.3f)
                lineTo(11.7f, 11.7f); lineTo(10f, 10.9f)
                lineTo(8.3f, 11.7f); lineTo(8.8f, 10.3f)
                lineTo(7.6f, 9.4f); lineTo(9.1f, 9.4f)
                close()
            }
        }.build()
    }

    /** 通用 · 实心圆勾（已选圆） */
    val CheckCircle: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                moveTo(12f, 5f)
                quadTo(18.9f, 5f, 18.9f, 12f)
                quadTo(18.9f, 19f, 12f, 19f)
                quadTo(5.1f, 19f, 5.1f, 12f)
                quadTo(5.1f, 5f, 12f, 5f)
                moveTo(8f, 12.2f); lineTo(11f, 15.2f)
                lineTo(16.2f, 8.8f)
            }
        }.build()
    }

    /** 卡组 · 三张叠放的卡（错位两层 + 顶层带书签口） */
    val Deck: ImageVector by lazy {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokePath {
                // 底层（错位向右下）
                moveTo(8.5f, 17.5f); lineTo(19f, 17.5f)
                moveTo(8.5f, 17.5f); lineTo(8.5f, 15.8f)
                lineTo(16.2f, 15.8f)
                // 中层
                moveTo(6.8f, 15.2f); lineTo(6.8f, 13.5f)
                lineTo(17.3f, 13.5f)
                // 顶层卡面
                moveTo(5f, 13f); lineTo(5f, 5.5f)
                lineTo(16.3f, 5.5f); lineTo(16.3f, 13f)
                close()
            }
        }.build()
    }
}
