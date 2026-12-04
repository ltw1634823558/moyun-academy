package com.moyun.academy.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 全屏页面背景：竖向雾蓝渐变 + 两团极淡的光（右上主色、左下暮紫）。
 *
 * 光晕的作用是给玻璃一点可“透”的颜色——纯平背景上的玻璃看起来只是白块。
 * 同一主题内所有页共用同一张背景，切页时背景不动，只有前景在变。
 *
 * 实现：一次 `drawBehind`，三个渐变画完，不需要额外的合成层或逐帧采样。
 */
@Composable
fun MoyunBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val s = LocalMoyunSurfaces.current
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(s.backdropTop, s.backdropBottom)))
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(s.glowPrimary, Color.Transparent),
                        center = Offset(size.width * 0.86f, size.height * 0.10f),
                        radius = size.width * 0.62f
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(s.glowSecondary, Color.Transparent),
                        center = Offset(size.width * 0.10f, size.height * 0.92f),
                        radius = size.width * 0.55f
                    )
                )
            }
    ) { content() }
}
