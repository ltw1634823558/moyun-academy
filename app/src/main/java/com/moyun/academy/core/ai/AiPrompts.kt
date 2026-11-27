package com.moyun.academy.core.ai

/**
 * 出题 / 判定 / 讲解的提示词模板（P2-8、P2-10）。
 *
 * 设计原则：
 *  - 系统提示固定「只输出 JSON」，减少解析失败；
 *  - 明确的字段约束（数量、选项数、正确答案 id、解析长度），让质量闸门能机器校验；
 *  - 把已有题干作为「禁止重复」清单一起给模型，从生成端就降低重复率（TC-P2-02）。
 */
object AiPrompts {

    const val QUIZ_SYSTEM = """你是严格的计算机与 AI 领域命题老师。只输出 JSON，不要解释、不要 Markdown 代码块。
题目必须：事实正确、表述无歧义、四个选项只有一个正确、干扰项看似合理但确实错误、解析要说明为什么对以及为什么错项错。"""

    /**
     * P33：支持 C1/C2/C3/C4/C7/C8/C9 七种题型（其余结构复杂，走人工内容管线）。
     * [cardType] 默认 C1，保持 P2 起的调用与测试兼容。
     */
    fun generateQuestions(
        domain: String,
        kpTitle: String,
        kpStatement: String,
        count: Int,
        difficulty: Int,
        avoidQuestions: List<String>,
        cardType: String = "C1"
    ): List<ChatMessage> {
        val avoid = if (avoidQuestions.isEmpty()) "（无）"
        else avoidQuestions.take(20).joinToString("\n") { "- $it" }
        val type = cardType.trim().uppercase().ifEmpty { "C1" }
        val typeRule = when (type) {
            "C1" -> "C1 单选题：options 恰好 4 个且互不相同；correct_indexes 恰好 1 个下标（0-3）。"
            "C2" -> "C2 多选题：options 恰好 4 个且互不相同；correct_indexes 为 2–3 个下标，明确写出全部正确项。"
            "C3" -> "C3 判断题：options 恰好 2 个（正确/错误）；correct_indexes 恰好 1 个下标（0 或 1）。"
            "C4" -> "C4 填空题：options 留空数组；reference 填唯一参考答案文本（归一化可判定的短答案）。"
            "C7" -> "C7 代码填空题：options 留空数组；reference 填应填入的代码文本；test_cases 至少 1 组，args/expect 均为合法 JSON。"
            "C8" -> "C8 代码输出题：options 留空数组；reference 填确定的输出文本；test_cases 至少 1 组，args/expect 均为合法 JSON。"
            "C9" -> "C9 情景分析题：options 留空数组；reference 填评分要点（rubric），便于无网时自评。"
            else -> "C1 单选题：options 恰好 4 个且互不相同；correct_indexes 恰好 1 个下标（0-3）。"
        }
        val user = """
请围绕知识点「$kpTitle」（领域 $domain）命制 $count 道题，题型 $type，难度 $difficulty（1-5）。

【知识点原始陈述（只能据此出题，不得编造其中没有的 API 或行为）】
$kpStatement

【题型硬性要求】
$typeRule

【禁止与下列已有题目重复或近似】
$avoid

输出严格符合此结构的 JSON（字段齐全，不需要的字段填空数组/空串）：
{"questions":[{"type":"$type","question":"题干","options":["选项A","选项B","选项C","选项D"],"correct_indexes":[0],"reference":"参考答案或评分要点","explanation":"解析","difficulty":$difficulty,"test_cases":[{"args":"[]","expect":"null"}]}]}

要求：
1. questions 数量必须等于 $count，type 必须是 "$type"；
2. explanation 不少于 20 字，说明正确项依据，并点明一个易错点；
3. 不要输出 Markdown 代码块或任何解释文字。"""
        return listOf(ChatMessage.system(QUIZ_SYSTEM), ChatMessage.user(user))
    }

    const val JUDGE_SYSTEM = """你是严谨的阅卷老师。只输出 JSON，不要解释。"""

    fun judge(cardType: String, question: String, reference: String, userAnswer: String): List<ChatMessage> {
        val user = """
题型：$cardType
题目：$question
参考答案：$reference
学生作答：$userAnswer

若学生作答与参考答案语义等价（表述不同但意思一致）判为正确。输出：
{"correct":true,"score":1.0,"reason":"不超过 60 字的判定依据"}"""
        return listOf(ChatMessage.system(JUDGE_SYSTEM), ChatMessage.user(user))
    }

    const val EXPLAIN_SYSTEM = """你是耐心的助教，面向正在复习的开发者讲解错题。只输出纯文本，不要 Markdown 标题，不要 JSON。"""

    fun explainMistake(
        question: String,
        correctAnswer: String,
        userAnswer: String?,
        presetExplanation: String
    ): List<ChatMessage> {
        val user = """
题目：$question
正确答案：$correctAnswer
我的选择：${userAnswer ?: "（未作答/超时）"}
已有要点：$presetExplanation

请用不超过 150 字：① 指出我错在哪；② 给出正确思路；③ 补一个容易混淆的点。语气简洁。"""
        return listOf(ChatMessage.system(EXPLAIN_SYSTEM), ChatMessage.user(user))
    }
}
