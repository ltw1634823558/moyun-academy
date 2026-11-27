package com.moyun.academy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.notify.ReminderScheduler
import com.moyun.academy.core.usecase.BootstrapUseCase
import com.moyun.academy.navigation.AppNavHost
import com.moyun.academy.ui.theme.MoyunTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 单 Activity 架构：全部页面由 Navigation Compose 承载。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var bootstrap: BootstrapUseCase
    @Inject lateinit var prefs: PrefsStore
    @Inject lateinit var reminder: ReminderScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // 重装/清理后 WorkManager 队列会丢，启动时按偏好重新排期（幂等）
        runCatching {
            val p = prefs.prefs.value
            if (p.reminderEnabled) reminder.schedule(p.reminderHour)
        }
        requestNotificationPermission()

        // 首次启动导入骨架内容并初始化玩家状态（可安全重复调用）。
        // 注意：这里必须记录失败原因。此前是裸 `runCatching { bootstrap() }`，
        // 初始化中途抛异常会被静默吞掉，表现为「内容导入了但名士/绑定表为空」这种
        // 极难定位的半初始化状态（P19 真机验证时实际踩到）。
        lifecycleScope.launch {
            runCatching { bootstrap() }.onFailure { e ->
                android.util.Log.e("Bootstrap", "初始化失败（内容可能只导入了部分）", e)
            }
        }
        setContent {
            // P2-14：字号/对比度/动效为全局偏好，在主题层统一下发，各页面自动跟随。
            val appPrefs by prefs.prefs.collectAsStateWithLifecycle()
            MoyunTheme(
                fontScale = appPrefs.fontScale,
                highContrast = appPrefs.highContrast,
                reduceMotion = appPrefs.reduceMotion
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // 大屏/横屏适配（P3）：内容限宽 720dp 并居中。
                    // 平板整屏铺满会让按钮和血条长得离谱，限宽后接近「书本版面」，也避免横屏时元素被拉伸。
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val contentWidth = if (maxWidth > 720.dp) 720.dp else maxWidth
                        Box(
                            modifier = Modifier
                                .width(contentWidth)
                                .fillMaxHeight()
                                .align(Alignment.TopCenter)
                        ) {
                            // v2.2 全局雾影宣纸底（bg_light_mist）：浅色页面透出纸感与远山雾影；
                            // 深色页（战斗/抽卡/结算）自绘全屏背景会盖住它，互不影响。
                            val ctx = androidx.compose.ui.platform.LocalContext.current
                            val paperRes = remember {
                                ctx.resources.getIdentifier("bg_light_mist", "drawable", ctx.packageName)
                            }
                            if (paperRes != 0) {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(paperRes),
                                    contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    alpha = 0.85f,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                            AppNavHost()
                        }
                    }
                }
            }
        }
    }

    /** Android 13+ 需要运行时授权通知；被拒绝也不影响任何学习功能。 */
    private fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }
}
