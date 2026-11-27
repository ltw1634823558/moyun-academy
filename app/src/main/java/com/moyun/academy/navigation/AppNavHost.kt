package com.moyun.academy.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moyun.academy.core.model.BattleResult
import com.moyun.academy.ui.battle.BattleScreen
import com.moyun.academy.ui.battle.AcademyAwardUi
import com.moyun.academy.ui.battle.QuestClearUi
import com.moyun.academy.ui.battle.RemediationUi
import com.moyun.academy.ui.codex.CodexScreen
import com.moyun.academy.ui.deck.DeckEditorScreen
import com.moyun.academy.ui.deck.DeckListScreen
import com.moyun.academy.ui.quest.DomainQuestScreen
import com.moyun.academy.ui.gacha.GachaScreen
import com.moyun.academy.ui.home.HomeScreen
import com.moyun.academy.ui.practice.PracticeScreen
import com.moyun.academy.ui.result.ResultScreen
import com.moyun.academy.ui.settings.SettingsScreen
import com.moyun.academy.ui.stats.StatsScreen
import com.moyun.academy.ui.team.TeamScreen
import com.moyun.academy.ui.theme.*
import com.moyun.academy.ui.wrongbook.WrongBookScreen

/** 路由常量。 */
private object Routes {
    const val HOME = "home"
    const val TEAM = "team"
    const val GACHA = "gacha"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val CODEX = "codex"
    const val BATTLE = "battle"
    const val RESULT = "result"
    const val PRACTICE = "practice"
    const val WRONG_BOOK = "wrong_book"
    const val DOMAIN_QUEST = "domain_quest"
    const val DECKS = "decks"

    /** 卡组编辑器：deckId 为空 = 新建。 */
    const val DECK_EDITOR = "deck_editor?deckId={deckId}"
    fun deckEditor(deckId: String): String = "deck_editor?deckId=$deckId"
}

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

/**
 * 导航图（19 节页面清单，P1 全接真实数据）：
 *  5 Tab + 子页 战斗/结算/图鉴。结算数据由战斗页回调传出。
 */
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    var lastResult by remember { mutableStateOf<BattleResult?>(null) }
    var lastAchievements by remember { mutableStateOf<List<String>>(emptyList()) }
    var lastPractice by remember { mutableStateOf(false) }
    var lastQuestClear by remember { mutableStateOf<QuestClearUi?>(null) }
    var lastRemediation by remember { mutableStateOf<RemediationUi?>(null) }
    // P21：书院入账结果（经验/金币/升级）随结算带到结算页
    var lastAcademy by remember { mutableStateOf<AcademyAwardUi?>(null) }
    // P25：检定结果（通过/未通过 + 前后等级）随结算带到结算页
    var lastExam by remember { mutableStateOf<com.moyun.academy.ui.battle.ExamUi?>(null) }

    val tabs = listOf(
        TabItem(Routes.HOME, "学习", MoyunIcons.Learn),
        TabItem(Routes.TEAM, "名士", MoyunIcons.Team),
        TabItem(Routes.GACHA, "结交", MoyunIcons.Gacha),
        TabItem(Routes.STATS, "统计", MoyunIcons.Stats),
        TabItem(Routes.SETTINGS, "设置", MoyunIcons.Settings)
    )
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in tabs.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                // v2.1：黛青底 + 描金选中（替代默认 M3 紫灰导航）
                NavigationBar(
                    containerColor = DaiInk,
                    tonalElevation = 0.dp
                ) {
                    tabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) GoldLight else TextOnDarkDim
                                )
                            },
                            label = {
                                Text(
                                    tab.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = GoldLight,
                                selectedTextColor = GoldLight,
                                unselectedIconColor = TextOnDarkDim,
                                unselectedTextColor = TextOnDarkDim,
                                indicatorColor = Gold.copy(alpha = 0.18f)
                            )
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
                    onStartBattle = { navController.navigate(Routes.BATTLE) },
                    onOpenTeam = { navController.navigate(Routes.TEAM) },
                    onOpenGacha = { navController.navigate(Routes.GACHA) },
                    onOpenCodex = { navController.navigate(Routes.CODEX) },
                    onOpenPractice = { navController.navigate(Routes.PRACTICE) },
                    onOpenWrongBook = { navController.navigate(Routes.WRONG_BOOK) },
                    onOpenDomainQuest = { navController.navigate(Routes.DOMAIN_QUEST) },
                    onOpenDecks = { navController.navigate(Routes.DECKS) }
                )
            }
            composable(Routes.TEAM) {
                TeamScreen(onStartExam = { navController.navigate(Routes.BATTLE) })
            }
            composable(Routes.GACHA) { GachaScreen() }
            composable(Routes.STATS) {
                StatsScreen(onOpenPractice = { navController.navigate(Routes.PRACTICE) })
            }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.PRACTICE) {
                PracticeScreen(
                    onStart = { navController.navigate(Routes.BATTLE) },
                    onOpenDecks = { navController.navigate(Routes.DECKS) }
                )
            }
            // P22：卡组列表与编辑器（子页，不进底部 Tab）
            composable(Routes.DECKS) {
                DeckListScreen(
                    onOpenEditor = { deckId -> navController.navigate(Routes.deckEditor(deckId)) },
                    onStartBattle = { navController.navigate(Routes.BATTLE) },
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
            composable(Routes.WRONG_BOOK) {
                WrongBookScreen(onStartPractice = { navController.navigate(Routes.BATTLE) })
            }
            composable(Routes.DOMAIN_QUEST) {
                DomainQuestScreen(
                    onStart = { navController.navigate(Routes.BATTLE) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.CODEX) {
                CodexScreenWithBack(
                    onBack = { navController.popBackStack() },
                    onStartExam = { navController.navigate(Routes.BATTLE) }
                )
            }
            composable(Routes.BATTLE) {
                BattleScreen(
                    onExit = { navController.popBackStack() },
                    onBattleEnd = { result, unlocked, practice, questClear, remediation, academy, exam ->
                        lastResult = result
                        lastAchievements = unlocked
                        // 练习模式不落库，结算页要提示「不计入复习排期」
                        lastPractice = practice
                        lastQuestClear = questClear
                        lastRemediation = remediation
                        lastAcademy = academy
                        lastExam = exam
                        navController.navigate(Routes.RESULT) {
                            popUpTo(Routes.BATTLE) { inclusive = true }
                        }
                    }
                )
            }
            composable(Routes.RESULT) {
                ResultScreen(
                    result = lastResult,
                    newAchievements = lastAchievements,
                    practice = lastPractice,
                    questClear = lastQuestClear,
                    remediation = lastRemediation,
                    academy = lastAcademy,
                    exam = lastExam,
                    onContinue = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                        }
                    }
                )
            }
        }
    }
}

/** 图鉴页包一层返回按钮（它是子页，不进底部 Tab）。 */
@Composable
private fun CodexScreenWithBack(onBack: () -> Unit, onStartExam: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        CodexScreen(onStartExam = onStartExam)
        FloatingActionButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = Gold,
            contentColor = InkBlack
        ) {
            Icon(MoyunIcons.Back, contentDescription = "返回")
            Text("返回", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, end = 8.dp))
        }
    }
}
