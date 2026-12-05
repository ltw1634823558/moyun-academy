package com.moyun.academy.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moyun.academy.ui.codex.CodexScreen
import com.moyun.academy.ui.deck.DeckEditorScreen
import com.moyun.academy.ui.catalog.CatalogScreen
import com.moyun.academy.ui.deck.DeckListScreen
import com.moyun.academy.ui.home.HomeScreen
import com.moyun.academy.ui.practice.PracticePreset
import com.moyun.academy.ui.practice.PracticeScreen
import com.moyun.academy.ui.result.ResultScreen
import com.moyun.academy.ui.settings.SettingsScreen
import com.moyun.academy.ui.stats.StatsScreen
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.ui.study.SettleUi
import com.moyun.academy.ui.study.StudyScreen
import com.moyun.academy.ui.wrongbook.WRONG_REPRACTICE_LIMIT
import com.moyun.academy.ui.wrongbook.WrongBookScreen
import com.moyun.academy.ui.learn.KnowledgeDetailScreen
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import kotlinx.serialization.json.Json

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

/**
 * 打开全屏子页：同一页面已在栈顶时不重复入栈。
 *
 * 快速双击一个入口会连着导航两次；没有 launchSingleTop 就会开出两层同样的页面，
 * 答完一局返回，还有一局一模一样的等着。
 */
private fun NavHostController.push(route: String, block: NavOptionsBuilder.() -> Unit = {}) {
    navigate(route) {
        launchSingleTop = true
        block()
    }
}

/**
 * 关闭指定页面：只有它确实在栈里才弹。
 *
 * 页面自己触发的返回用这个而不是裸 `popBackStack()`：万一回调来得晚（页面已经不在栈顶），
 * 裸 pop 弹掉的是别的页面，用户会莫名其妙少一层。
 */
private fun NavHostController.popRoute(route: String) {
    popBackStack(route, inclusive = true)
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
    /** 题型专练：BY_TYPE 策略必填。此前全链路没传，导致点「开始练习」必然报错。 */
    val typeFilter: com.moyun.academy.core.model.CardType? = null,
    /** 来源标签（如「D1.4」「栈与队列」），用于答题页标题，让用户知道此刻练的是哪一块。 */
    val sourceLabel: String = ""
)

/**
 * StudyIntent 的保存器：旋转/进程重建后意图不能丢。
 * 丢了会让答题页按默认意图重算模式指纹，与进行中的会话对不上，直接丢弃快照。
 */
private val StudyIntentSaver = listSaver<StudyIntent, Any>(
    save = { i ->
        listOf(
            i.practice, i.strategy.name, ArrayList(i.deckKpIds), ArrayList(i.deckCardIds),
            i.limit, i.domainFilter?.name ?: "", i.sourceLabel, i.typeFilter?.name ?: ""
        )
    },
    restore = { v ->
        @Suppress("UNCHECKED_CAST")
        StudyIntent(
            practice = v[0] as Boolean,
            strategy = StartSessionUseCase.PickStrategy.valueOf(v[1] as String),
            deckKpIds = v[2] as List<String>,
            deckCardIds = v[3] as List<String>,
            limit = v[4] as Int,
            domainFilter = (v[5] as String).takeIf { it.isNotBlank() }
                ?.let { n -> com.moyun.academy.core.model.Domain.entries.firstOrNull { it.name == n } },
            sourceLabel = v[6] as String,
            typeFilter = (v[7] as String).takeIf { it.isNotBlank() }
                ?.let { n -> com.moyun.academy.core.model.CardType.entries.firstOrNull { it.name == n } }
        )
    }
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
    // 结算页数据必须跨旋转/进程重建存活：rememberSaveable + JSON（SettleUi 是 @Serializable）。
    // 旧实现用 remember，旋转后 lastSettle 变 null，结算页会把用户直接弹回主页，成绩看不到。
    val settleJson = remember { Json { ignoreUnknownKeys = true } }
    var lastSettleJson by rememberSaveable { mutableStateOf<String?>(null) }
    val lastSettle: SettleUi? = remember(lastSettleJson) {
        lastSettleJson?.let { s ->
            runCatching { settleJson.decodeFromString(SettleUi.serializer(), s) }.getOrNull()
        }
    }
    // 答题页的启动意图：由「开始复习 / 专项练习 / 卡组」等入口写入，StudyScreen 读取后开局。
    var studyIntent by rememberSaveable(stateSaver = StudyIntentSaver) { mutableStateOf(StudyIntent()) }
    // 练习页的预填（统计页诊断 → 练习页），JSON 字符串以便跨进程重建；练习页消费后清空。
    var practicePresetJson by rememberSaveable { mutableStateOf<String?>(null) }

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
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        bottomBar = {
            if (showBottomBar) {
                // 悬浮分段胶囊（参照 dsh-Go）：外层淡蓝胶囊，选中项是白色小胶囊 + 轻微投影，
                // 未选中只留文字。比整条底栏更轻，也不抢内容的视觉重心。
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = MSpace.gutter.dp, vertical = MSpace.sm.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MShape.xl,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp, LocalMoyunSurfaces.current.hairline
                        )
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(5.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                if (selected) {
                                    Surface(
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        shape = MShape.pill,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        shadowElevation = 2.dp
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                tab.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                } else {
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(MShape.pill)
                                            .clickable {
                                                navController.navigate(tab.route) {
                                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            tab.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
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
                        navController.push(Routes.STUDY)
                    },
                    onOpenPractice = { navController.push(Routes.PRACTICE) },
                    onOpenWrongBook = { navController.push(Routes.WRONG_BOOK) },
                    onOpenDecks = { navController.push(Routes.DECKS) },
                    onOpenCodex = { navController.push(Routes.CODEX) },
                    onOpenDomain = { domain ->
                        // 主页点领域卡片 = 直接按该领域开一局复习（计分，不是练习）
                        studyIntent = StudyIntent(domainFilter = domain, limit = 10)
                        navController.push(Routes.STUDY)
                    }
                )
            }
            // 目录（第 4 个 Tab）：大目录 → 小目录 → 知识点，任意一级可直接开练
            composable(Routes.CATALOG) {
                CatalogScreen(
                    onPracticeKpIds = { kpIds, label ->
                        // 目录里的「测验」是学习闭环的一部分：页面承诺更新掌握度与排期，
                        // 因此必须走真实结算；专项练习 / 卡组才是自测（practice=true）。
                        studyIntent = StudyIntent(
                            practice = false,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckKpIds = kpIds,
                            limit = minOf(kpIds.size * 2, 30),
                            sourceLabel = label
                        )
                        navController.push(Routes.STUDY)
                    },
                    onLearnKp = { kpId, title ->
                        navController.push(
                            "learn/$kpId?title=" + java.net.URLEncoder.encode(title, "UTF-8")
                        )
                    }
                )
            }
            composable(Routes.STATS) {
                StatsScreen(
                    // 诊断卡「按此建议专练」：把建议带到练习页预填。
                    // 最早这里用空参调用，按钮点了没有任何反应；修好之后也只是打开一张空白表单。
                    onOpenPractice = { recommendation ->
                        practicePresetJson = recommendation
                            ?.let(PracticePreset::from)
                            ?.let { p ->
                                runCatching { settleJson.encodeToString(PracticePreset.serializer(), p) }.getOrNull()
                            }
                        navController.push(Routes.PRACTICE)
                    }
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
                    typeFilter = studyIntent.typeFilter,
                    sourceLabel = studyIntent.sourceLabel,
                    onExit = { navController.popRoute(Routes.STUDY) },
                    onFinished = { settle ->
                        lastSettleJson = runCatching {
                            settleJson.encodeToString(SettleUi.serializer(), settle)
                        }.getOrNull()
                        navController.push(Routes.RESULT) {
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
                        navController.push(Routes.HOME) {
                            popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                        }
                    }
                } else {
                    ResultScreen(
                        settle = settle,
                        onContinue = {
                            navController.push(Routes.HOME) {
                                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                            }
                        }
                    )
                }
            }

            composable(Routes.PRACTICE) {
                PracticeScreen(
                    onStart = { strategy, limit, domain, type ->
                        studyIntent = StudyIntent(
                            practice = true,
                            strategy = strategy,
                            limit = limit,
                            domainFilter = domain,
                            typeFilter = type
                        )
                        navController.push(Routes.STUDY)
                    },
                    onBack = { navController.popRoute(Routes.PRACTICE) },
                    presetJson = practicePresetJson,
                    onPresetConsumed = { practicePresetJson = null }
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
                            limit = cardIds.size.coerceAtMost(WRONG_REPRACTICE_LIMIT)
                        )
                        navController.push(Routes.STUDY)
                    },
                    // 错题详情里的「知识点出处」：直接进讲解页，先学再测。
                    onOpenKp = { kpId, title ->
                        navController.push(
                            "learn/$kpId?title=" + java.net.URLEncoder.encode(title, "UTF-8")
                        )
                    },
                    onBack = { navController.popRoute(Routes.WRONG_BOOK) }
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
                        // 讲解页底部写明「测验后会更新掌握度与复习排期」——必须是真实结算，
                        // 否则学完一个知识点，掌握度与已点亮永远是 0（真机反馈）。
                        studyIntent = StudyIntent(
                            practice = false,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckKpIds = listOf(id),
                            limit = 10,
                            sourceLabel = t
                        )
                        navController.push(Routes.STUDY)
                    },
                    onBack = { navController.popRoute(Routes.LEARN) }
                )
            }
            composable(Routes.CODEX) {
                CodexScreen(
                    onBack = { navController.popRoute(Routes.CODEX) },
                    onLearnKp = { kpId, title ->
                        navController.push(
                            "learn/$kpId?title=" + java.net.URLEncoder.encode(title, "UTF-8")
                        )
                    }
                )
            }
            composable(Routes.DECKS) {
                DeckListScreen(
                    onOpenEditor = { deckId -> navController.push(Routes.deckEditor(deckId)) },
                    onStartBattle = { kpIds, cardIds ->
                        studyIntent = StudyIntent(
                            practice = true,
                            strategy = StartSessionUseCase.PickStrategy.DECK,
                            deckKpIds = kpIds,
                            deckCardIds = cardIds
                        )
                        navController.push(Routes.STUDY)
                    },
                    onBack = { navController.popRoute(Routes.DECKS) }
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
            ) { backStackEntry ->
                // 必须把路由里的 deckId 传下去：否则「编辑卡组」按空串走「新建」分支，
                // 保存时新建一条重复卡组，原卡组根本没被修改。
                DeckEditorScreen(
                    onBack = { navController.popRoute(Routes.DECK_EDITOR) },
                    deckId = backStackEntry.arguments?.getString("deckId").orEmpty()
                )
            }
        }
    }
}
