package com.moyun.academy.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moyun.academy.ui.codex.CodexScreen
import com.moyun.academy.ui.deck.DeckEditorScreen
import com.moyun.academy.ui.deck.DeckListScreen
import com.moyun.academy.ui.home.HomeScreen
import com.moyun.academy.ui.practice.PracticeScreen
import com.moyun.academy.ui.result.ResultScreen
import com.moyun.academy.ui.settings.SettingsScreen
import com.moyun.academy.ui.stats.StatsScreen
import com.moyun.academy.ui.study.SettleUi
import com.moyun.academy.ui.study.StudyScreen
import com.moyun.academy.ui.wrongbook.WrongBookScreen

/** 路由常量。 */
private object Routes {
    const val HOME = "home"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val STUDY = "study"
    const val RESULT = "result"
    const val PRACTICE = "practice"
    const val WRONG_BOOK = "wrong_book"
    const val CODEX = "codex"
    const val DECKS = "decks"
    const val DECK_EDITOR = "deck_editor?deckId={deckId}"
    fun deckEditor(deckId: String): String = "deck_editor?deckId=$deckId"
}

private data class TabItem(val route: String, val label: String)

/**
 * 导航图（裁剪重构后：5 Tab → 3 Tab）。
 *
 * 学习（主页 + 答题 + 练习 + 错题本 + 卡组 + 图鉴）/ 统计 / 设置。
 * 已移除：名士、结交两个 Tab 与其子页（名士详情、编队、抽卡结果、领域闯关）。
 */
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    var lastSettle by remember { mutableStateOf<SettleUi?>(null) }

    val tabs = listOf(
        TabItem(Routes.HOME, "学习"),
        TabItem(Routes.STATS, "统计"),
        TabItem(Routes.SETTINGS, "设置")
    )
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in tabs.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(MoyunIcons.forRoute(tab.route), contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onStartStudy = { navController.navigate(Routes.STUDY) },
                    onOpenPractice = { navController.navigate(Routes.PRACTICE) },
                    onOpenWrongBook = { navController.navigate(Routes.WRONG_BOOK) },
                    onOpenDecks = { navController.navigate(Routes.DECKS) },
                    onOpenCodex = { navController.navigate(Routes.CODEX) }
                )
            }
            composable(Routes.STATS) { StatsScreen() }
            composable(Routes.SETTINGS) { SettingsScreen() }

            composable(Routes.STUDY) {
                StudyScreen(
                    onExit = { navController.popBackStack() },
                    onFinished = { settle ->
                        lastSettle = settle
                        navController.navigate(Routes.RESULT) {
                            popUpTo(Routes.STUDY) { inclusive = true }
                        }
                    }
                )
            }
            composable(Routes.RESULT) {
                val settle = lastSettle
                if (settle == null) {
                    // 直接进结算页（进程重启）时无数据，回主页
                    LaunchedEffect(Unit) {
                        navController.navigate(Routes.HOME) {
                            popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                        }
                    }
                } else {
                    ResultScreen(
                        settle = settle,
                        onContinue = {
                            navController.navigate(Routes.HOME) {
                                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                            }
                        }
                    )
                }
            }

            composable(Routes.PRACTICE) {
                PracticeScreen(
                    onStart = { navController.navigate(Routes.STUDY) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.WRONG_BOOK) {
                WrongBookScreen(
                    onStartPractice = { navController.navigate(Routes.STUDY) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.CODEX) {
                CodexScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.DECKS) {
                DeckListScreen(
                    onOpenEditor = { deckId -> navController.navigate(Routes.deckEditor(deckId)) },
                    onStartBattle = { navController.navigate(Routes.STUDY) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.DECK_EDITOR,
                arguments = listOf(
                    androidx.navigation.navArgument("deckId") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    }
                )
            ) {
                DeckEditorScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
