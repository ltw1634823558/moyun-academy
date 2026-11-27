package com.moyun.academy.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.KpContentRepository
import com.moyun.academy.core.data.KpContent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LearnUiState(
    val loading: Boolean = true,
    val content: KpContent? = null
)

@HiltViewModel
class LearnViewModel @Inject constructor(
    private val kpContentRepo: KpContentRepository
) : ViewModel() {
    private val _ui = kotlinx.coroutines.flow.MutableStateFlow(LearnUiState())
    val ui: kotlinx.coroutines.flow.StateFlow<LearnUiState> = _ui

    fun load(kpId: String) {
        viewModelScope.launch {
            _ui.value = LearnUiState(
                loading = false,
                content = kpContentRepo.get(kpId)
            )
        }
    }
}

/**
 * 知识讲解页：先看讲解，再进测验。
 *
 * 结构：标题 → 概念 → 知识要点 → 教程正文（有则显示）→ 测验按钮
 *
 * 正文用「分节卡」呈现而不是整段长文：安卓竖屏一屏只放得下 300 字左右，
 * 一次性铺开几千字的教程等于把滚动条变成唯一导航。每节有标题，读完一节
 * 视线有落点，也方便以后加「本节已读」标记。
 */
@Composable
fun KnowledgeDetailScreen(
    kpId: String,
    kpTitle: String,
    onQuiz: (String, String) -> Unit,
    onBack: () -> Unit,
    vm: LearnViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    LaunchedEffect(kpId) { vm.load(kpId) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // 返回 + 标题
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.width(4.dp))
            Text(
                ui.content?.title ?: kpTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(16.dp))

        if (ui.loading) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@Column
        }

        val content = ui.content
        if (content == null) {
            // 没有讲解内容时，至少展示能力目标
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("学习目标", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("完成本知识点后，你将能够：", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(kpTitle, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            // 概念卡
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("📌 概念", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(content.concept, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(12.dp))

            // 知识要点卡
            if (content.keyPoints.isNotEmpty()) {
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("🔑 知识要点", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        content.keyPoints.forEach { point ->
                            Row(Modifier.padding(vertical = 4.dp)) {
                                Text("• ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                Text(point, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 教程正文（分节）：只有抓取/编写到正文的知识点才有，缺的保持摘要版
            if (content.sections.isNotEmpty()) {
                content.sections.forEachIndexed { i, section ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "${i + 1}. ${section.title.ifBlank { "讲义" }}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            section.body.split("\n\n").filter { it.isNotBlank() }.forEach { para ->
                                Text(
                                    para.trim(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }
                            section.code?.let { code ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    code,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .padding(10.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // 测验按钮
        Button(
            onClick = { onQuiz(kpId, kpTitle) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("开始测验", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "测验后会根据答题表现更新掌握度与复习排期",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}
