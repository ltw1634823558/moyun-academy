package com.moyun.academy.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moyun.academy.ui.codex.CodexScreen
import com.moyun.academy.ui.deck.DeckEditorScreen
import com.moyun.academy.ui.catalog.CatalogScreen
import com.moyun.academy.ui.deck.DeckListScreen
import com.moyun.academy.ui.home.HomeScreen
import com.moyun.academy.ui.practice.PracticeScreen
import com.moyun.academy.ui.result.ResultScreen
import com.moyun.academy.ui.settings.SettingsScreen
import com.moyun.academy.ui.stats.StatsScreen
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.ui.study.SettleUi
import com.moyun.academy.ui.study.StudyScreen
import com.moyun.academy.ui.wrongbook.WrongBookScreen
import com.moyun.academy.ui.learn.KnowledgeDetailScreen

/** 路由常量。 */
private object Routes {
    const val HOME = "home"
    const val CATALOG = "catalog"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val STUDY = "study"
    const val RESULT = "result"
    const val PRACTICE = "practice"
    const val WRONG_BOOK = "wrong_book"
    const val LEARN = "learn/{kpId}?title={title}"
    const val CODEX = "codex"
    const val DECKS = "decks"
    const val DECK_EDITOR = "deck_editor?deckId={deckId}"
    fun deckEditor(deckId: String): String = "deck_editor?deckId=$deckId"
}

private data class TabItem(val route: String, val label: String)

/** 答题页启动意图（哪套策略、是否练习局、卡组范围、题量）。 */
private data class StudyIntent(
    val practice: Boolean = false,
    val strategy: StartSessionUseCase.PickStrategy = StartSessionUseCase.PickStrategy.SRS_DUE,
    val deckKpIds: List<String> = emptyList(),
    /** 卡组的题目级成员（v10）。 */
    val deckCardIds: List<String> = emptyList(),
    val limit: Int = 5,
    /** 按领域出题：null = 全部领域。 */
    val domainFilter: com.moyun.academy.core.model.Domain? = null,
    /** 来源标签（如「D1.4」「栈与队列」），用于答题页标题，让用户知道此刻练的是哪一块。 */
    val sourceLabel: String = ""
)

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
    // 答题页的启动意图：由「开始复习 / 专项练习 / 卡组」等入口写入，StudyScreen 读取后开局。
    var studyIntent by remember { mutableStateOf(StudyIntent()) }

    val tabs = listOf(
        TabItem(Routes.HOME, "学习"),
        TabItem(Routes.CATALOG, "目录"),
        TabItem(Routes.STATS, "统计"),
        TabItem(Routes.SETTINGS, "设置")
    )
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in tabs.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                // 力扣风格底部导航栏：白底 + 顶部细分割线 + 图标/文字 + 选中橙色
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val tint = if (selected) MaterialTheme.colorScheme.primary
                                       else MaterialTheme.colorScheme.onSurfaceVariant
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    MoyunIcons.forRoute(tab.route),
                                    contentDescription = tab.label,
                                    tint = tint,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tint,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                                // 选中指示条
                                if (selected) {
                                    Spacer(Modifier.height(3.dp))
                                    Box(
                                        Modifier
                                            .width(18.dp)
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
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
                    onStartStudy = {
                        studyIntent = StudyIntent()
                        navController.navigate(Routes.STUDY)
                    },
                    onOpenPractice = { navController.navigate(Routes.PRACTICE) },
                    onOpenWrongBook = { navController.navigate(Routes.WRONG_BOOK) },
                    onOpenDecks = { navController.navigate(Routes.DECKS) },
                    onOpenCodex = { navController.navigate(Routes.CODEX) },
                    onOpenDomain = { domain ->
                        // 主页点领域卡片 = 直接按该领域开一局复习（计分，不是练习）
                        studyIntent = StudyIntent(domainFilter = domain, limit = 10)
                        navController.navigate(Routes.STUDY)
                    }
                )
            }
            // 目录（第 4 个 Tab）：大目录 → 小目录 → 知识点，任意一级可直接开练
            composable(Routes.CATALOG) {
                CatalogScreen(
                    onPracticeKpIds = { kpIds, label ->
                        studyIntent = StudyIntent(
                            practice = true,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckKpIds = kpIds,
                            limit = minOf(kpIds.size * 2, 30),
                            sourceLabel = label
                        )
                        navController.navigate(Routes.STUDY)
                    },
                    onLearnKp = { kpId, title ->
                        navController.navigate(
                            "learn/$kpId?title=" + java.net.URLEncoder.encode(title, "UTF-8")
                        )
                    }
                )
            }
            composable(Routes.STATS) {
                StatsScreen(
                    // 诊断卡「按此建议专练」直达练习页。此前这里用空参调用，
                    // onOpenPractice 取默认空 lambda，按钮点了没有任何反应（真机走查坐实）。
                    onOpenPractice = { navController.navigate(Routes.PRACTICE) }
                )
            }
            composable(Routes.SETTINGS) { SettingsScreen() }

            composable(Routes.STUDY) {
                StudyScreen(
                    practice = studyIntent.practice,
                    strategy = studyIntent.strategy,
                    deckKpIds = studyIntent.deckKpIds,
                    deckCardIds = studyIntent.deckCardIds,
                    limit = studyIntent.limit,
                    domainFilter = studyIntent.domainFilter,
                    sourceLabel = studyIntent.sourceLabel,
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
                    onStart = { strategy, limit, domain ->
                        studyIntent = StudyIntent(
                            practice = true,
                            strategy = strategy,
                            limit = limit,
                            domainFilter = domain
                        )
                        navController.navigate(Routes.STUDY)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.WRONG_BOOK) {
                WrongBookScreen(
                    onStartPractice = { cardIds ->
                        // 错题本重练要计入复习：答对才能修复排期（练习局不写 SRS 会失去意义）。
                        // 按题目级成员开局（DECK + deckCardIds），不再用 NEMESIS 策略：
                        // 手动钉进来的题 lapses 可能为 0，NEMESIS 取不到它们。
                        studyIntent = StudyIntent(
                            practice = false,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckCardIds = cardIds,
                            limit = cardIds.size.coerceAtMost(20)
                        )
                        navController.navigate(Routes.STUDY)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                Routes.LEARN,
                arguments = listOf(
                    androidx.navigation.navArgument("kpId") { type = androidx.navigation.NavType.StringType },
                    androidx.navigation.navArgument("title") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { backStackEntry ->
                val kpId = backStackEntry.arguments?.getString("kpId") ?: ""
                val title = backStackEntry.arguments?.getString("title") ?: ""
                KnowledgeDetailScreen(
                    kpId = kpId,
                    kpTitle = title,
                    onQuiz = { id, t ->
                        studyIntent = StudyIntent(
                            practice = true,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckKpIds = listOf(id),
                            limit = 10,
                            sourceLabel = t
                        )
                        navController.navigate(Routes.STUDY)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.CODEX) {
                CodexScreen(
                    onBack = { navController.popBackStack() },
                    onLearnKp = { kpId, title ->
                        navController.navigate(
                            "learn/$kpId?title=" + java.net.URLEncoder.encode(title, "UTF-8")
                        )
                    }
                )
            }
            composable(Routes.DECKS) {
                DeckListScreen(
                    onOpenEditor = { deckId -> navController.navigate(Routes.deckEditor(deckId)) },
                    onStartBattle = { kpIds, cardIds ->
                        studyIntent = StudyIntent(
                            practice = true,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckKpIds = kpIds,
                            deckCardIds = cardIds
                        )
                        navController.navigate(Routes.STUDY)
                    },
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
