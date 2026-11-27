package com.moyun.academy

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * 应用入口。P0 阶段 Hilt 仅完成初始化，依赖由 [com.moyun.academy.di.AppModule] 提供。
 */
@HiltAndroidApp
class MoyunApplication : Application()
