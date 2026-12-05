package com.moyun.academy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.notify.ReminderScheduler
import com.moyun.academy.core.usecase.BootstrapUseCase
import com.moyun.academy.navigation.AppNavHost
import com.moyun.academy.ui.theme.MoyunBackdrop
import com.moyun.academy.ui.theme.MoyunTheme
import com.moyun.academy.ui.theme.resolveDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 单 Activity 架构：全部页面由 Navigation Compose 承载。
 *
 * 裁剪后变化：
 *  - 主题改为 Material 3 默认外观（不再传 fontScale/highContrast/reduceMotion 三参，
 *    字号缩放由 MoyunTheme 内部从 PrefsStore 读取后统一换算）；
 *  - 移除全局水墨宣纸背景图（bg_light_mist 随 K 模块一起删除）。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var bootstrap: BootstrapUseCase
    @Inject lateinit var prefs: PrefsStore
    @Inject lateinit var reminder: ReminderScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        // 固定浅色主题：系统栏用深色图标，避免系统处于深色时白底配浅色图标看不见。
        // 系统栏透明；图标明暗在 setContent 里按当前外观模式逐帧校正（见 SideEffect）。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)
        // 提醒任务与偏好对账（幂等）：旧版本只在「开启」时排期、关掉从不取消，
        // 重装 / 换机恢复后队列又可能是空的。两种偏差都在这里纠正，不靠每次冷启动重排。
        // 通知权限改为在设置页打开提醒时再申请——冷启动先弹一个系统授权框太突兀。
        lifecycleScope.launch {
            runCatching {
                val p = prefs.prefs.value
                if (p.reminderEnabled) reminder.scheduleIfMissing(p.reminderHour) else reminder.cancel()
            }
        }

        // 首次启动导入内置内容包（可安全重复调用）。
        // 必须记录失败原因：静默吞异常会表现为「内容导入了但表为空」的极难定位状态。
        lifecycleScope.launch {
            runCatching { bootstrap() }.onFailure { e ->
                android.util.Log.e("Bootstrap", "初始化失败（内容可能只导入了部分）", e)
            }
        }

        setContent {
            val appPrefs by prefs.prefs.collectAsStateWithLifecycle()
            val dark = resolveDarkTheme(appPrefs.themeMode, isSystemInDarkTheme())
            // 设置页切「浅色 / 深色 / 跟随系统」后即时生效：系统栏图标跟着翻转，
            // 避免深色底上出现深色图标（或反之）导致状态栏「看不见」。
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            MoyunTheme(prefs = appPrefs, darkTheme = dark) {
                // 页面背景铺到屏幕边：雾蓝渐变 + 两团几乎看不见的光（见 MoyunBackdrop）。
                // 下层背景不随切页变化，只有前景内容在动——这是切换顺滑的关键。
                MoyunBackdrop {
                    // 大屏/横屏适配：内容限宽 720dp 并居中（与 dsh-Go 的阅读列同宽）。
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val contentWidth = if (maxWidth > 720.dp) 720.dp else maxWidth
                        Box(
                            modifier = Modifier
                                .width(contentWidth)
                                .fillMaxHeight()
                                .align(Alignment.TopCenter)
                        ) {
                            AppNavHost()
                        }
                    }
                }
            }
        }
    }
}
