# 墨韵学习（Moyun Academy）

> 单机 Android 学习 APP：**答题即复习**。答对/答错决定这张卡下次什么时候出现（SM-2 简化排期），
> 掌握度按题型权重累积。无账号、无云同步、无网络请求。

| 项 | 内容 |
|---|---|
| 包名 | `com.moyun.academy` |
| 技术栈 | Kotlin + Jetpack Compose(M3) + MVVM + Hilt + Room + Coroutines/Flow |
| 最低版本 | minSdk 26 / targetSdk 35 |
| 数据库 | Room **v10**，11 张表，禁止破坏性重建 |
| 内容 | **102 包 / 1246 知识点 / 3738 张卡**，八领域全覆盖 |
| 测试 | 427 条 JVM 单测（`core/domain` 纯函数层 + 主题对比度守卫，无 Android 依赖） |

> **历史说明**：本项目曾是「学科拟人 + 抽卡回合制」游戏，于 `341e895` 裁剪为纯学习 APP，
> 战斗/抽卡/养成/闯关等模块已全部删除。重构前的文档见 `docs/archive/pre-refactor/`，
> **不要**按那些文档改代码或验收。

## 它做什么

一个只做一件事的刷题工具：把 1246 个知识点拆成 3738 张卡，按遗忘曲线安排每天该复习哪些，
答错的自动进错题本、答对的后推间隔。首页只回答一个问题——**今天该学什么**。

### 学习闭环

- **到期优先出题**：`SrsScheduler` 按 `dueDate` 取卡，不足时用「最久未复习的已解锁卡」补位，
  保证每天都有东西可学，同时不越过前置解锁闸门
- **十种题型**：单选 / 多选 / 判断 / 填空 / 匹配 / 排序 / 代码填空 / 代码输出 / 情景 / 代码实现
- **判分与掌握度**：`AnswerEvaluator` 按题型判分；答对涨掌握度（选择题 0.04 ~ 情景 0.07，
  答对不低于当前等级的题额外 +0.02，单次封顶 0.10），答错只影响排期不扣掌握度
- **回炉补漏**：答错且前置知识点薄弱 → 自动把前置卡提前加入复习（只改 `dueDate`，
  不伪造 `repetitions` / `interval` / `ease` / `lapses`）
- **练习与复习严格分开**：专项练习/卡组/讲解页测验是**自测**（`practice=true`），
  结算不写 `battle_answers` / `srs_states` / 掌握度；错题本重练走真实复习

### 目录与讲解

- **三级浏览**：8 个大目录 → 102 个小目录 → 知识点，任意一级都能直接开练
- **职业路径**：按岗位方向组织的跨目录路线（前端 / 后端 / DevOps / 数据科学 / AI 工程）
- **讲解页**：概念 + 知识要点 + 「开始测验」，先学再测
- **技能树图谱**：DAG 分层布局 + 三态节点（已点亮 / 可点亮 / 锁定），锁定节点给「建议先学」；
  章号按**数值**排序（`D2.10` 不会排在 `D2.2` 前）

### 统计

- **复习负荷预测**：未来 7 日到期投影（逾期 / 今日 / 峰值），超载时引导去设置页「一键分摊」
- **学习诊断**：基于 `battle_answers` 的真实逐题正确率，给出薄弱领域与题型；样本 <3 不下结论
- **研习台账**：跨天连续天数 + 12 周打卡热力图（纯派生不入库）
- **学习曲线**：按自然周正确率折线；空白周留空不当 0%、样本不足不判趋势

### 数据

- **备份导出/恢复**：导出到任意文件位置（系统文件选择器），可换机带走；
  恢复前先给摘要（导出时间 / 知识点数 / 排期数 / 作答数 / 卡组数），确认后才覆盖
- **一键分摊**：把逾期卡摊到未来 7 天，缓解负荷峰值
- **清空进度**：重置掌握度与排期、清空作答与卡组（题库内容不删）

## 目录结构

```
app/src/main/java/com/moyun/academy/
├── core/model/     领域模型（StudySession / Card / SrsState / Common）
├── core/domain/    纯 Kotlin 引擎（无 Android 依赖，全部可 JVM 单测）：
│                   SessionEngine（会话状态机）/ QuestionEngine（取卡策略）/
│                   SrsScheduler（SM-2 排期）/ AnswerEvaluator（十题型判分）/
│                   AbilityLevel + MasteryRules（等级与掌握度权重）/ DeckRules（卡组）/
│                   ForecastEngine（负荷预测）/ DiagnosisEngine（诊断）/
│                   HabitEngine + StudyHeatmap（台账）/ LearningCurveEngine（曲线）/
│                   KnowledgeGraphEngine + KnowledgeGraphLabels（技能树）/
│                   CatalogTree + ChapterOrdering（目录树与章序）/
│                   RemediationEngine（回炉补漏）/ DomainGrouping / CodeJudge / BalanceConfig
├── core/data/      Room（DAO / Entity / 9 条 Migration）、内容导入器与校验器、
│                   SessionStore（会话持久化 + 意图指纹）、备份容器、PrefsStore、刷新信号
├── core/usecase/   StartSession / SubmitAnswer / SettleSession / DeckUseCase /
│                   BackupUseCase / RescheduleUseCase / ResetProgressUseCase /
│                   WrongBookUseCase / GetForecast / GetDiagnosis / GetHabit / GetLearningCurve
├── core/notify/    复习提醒（WorkManager）
├── navigation/     AppNavHost（4 Tab + 8 子路由）+ 图标
├── ui/             home / catalog / learn / study / result / practice / wrongbook /
│                   codex / graph / deck / stats / settings / components / theme
└── di/             Hilt 模块
app/src/main/assets/content/   102 个内容包（JSON，schema_version=1）
tools/                         内容生成/体检脚本 + 本地模拟网关（开发用，不随包发布）
docs/                          当前架构 + 重构前归档
```

## 构建与安装

```bash
# 调试包
./gradlew assembleDebug
adb install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk
```

> **MIUI 注意**：只拦流式安装，必须加 `--no-streaming`，否则报安装失败。

本机 JDK 走 Android Studio 自带 JBR：

```bash
export JAVA_HOME="/d/Android/Android Studio/jbr"
export PATH="$JAVA_HOME/bin:$PATH"
```

### 自签 release

```bash
tools/setup-signing.ps1      # 首次一次，生成 keystore + keystore.properties（已 gitignore）
./gradlew assembleRelease    # → app/build/outputs/apk/release/app-release.apk
```

release 与 debug 签名不同，互相覆盖安装需先卸载（会清空本地数据，**先导出备份**）。

## 测试

```bash
./gradlew testDebugUnitTest        # 427 条 JVM 单测
python -m unittest discover -s tools -p 'test_scrape_official_docs.py'
node tools/verify-code-cards.mjs   # 代码题内容闸门：参考解必须解得出自己的用例
```

覆盖：会话状态机、取卡策略、SRS 排期、十题型判分、能力等级与掌握度权重、卡组规则、
负荷预测、诊断、台账、学习曲线、技能树布局与章序、内容包校验（题干全库不重复 /
配对排序合法性 / 每 KP ≥3 卡 / assets ↔ 随包清单一一对应）、备份往返、内容导入原子性与回滚。

**设备端 instrumentation 用例当前不存在**（`app/src/androidTest` 在重构中移除）。
真机验证靠人工走查 + `adb` 驱动核对落库：

```bash
adb exec-out "run-as com.moyun.academy cat databases/moyun.db" > /tmp/m.db   # 连同 -wal 一起拉
```

## 数据与备份

- 数据库 `moyun.db`（Room v10）。版本变更必须写 `Migration` + 迁移测试，禁止破坏性重建
- 备份走**系统文件选择器**导出/导入，含掌握度、排期、作答记录、卡组
- 恢复是**合并覆盖**语义：不删备份之后新增的本地记录，同名进度被备份覆盖
- 卸载即丢全部数据，建议定期导出

## 内容生产规则

内容包是 `assets/content/*.json`，`BootstrapUseCase.SHIPPED_PACKAGES` 必须与目录一一对应
（有测试守着）。新增内容必须过 `ContentValidator` + `ContentLibraryGateTest` 闸门。

**禁止模板批量生成题目**。`tools/gen_types_supp.py` 曾用模板套壳产出 1779 张题
（正确项就是 KP 的 statement 原文、干扰项是「X 在所有场景下都是最优选择」这类废话），
真机上一眼可辨，已整体移除。补题只能：人工编写，或 AI 出题 + 结构闸门 + 人工抽检。

## 已知边界

1. 单机无同步，换机靠备份文件手工迁移
2. 备份是合并覆盖，不是镜像还原
3. 部分历史内容题干偏套路（模板化补卡已清理，其余需逐包重写）
4. 技能树图谱章内横向滚动，滚出屏幕的节点不进无障碍树（平台裁剪）
5. TalkBack 未做人耳听感核对（本机 GMS 停用）

## 文档

- `docs/当前架构.md` — **当前实现的准确描述**（分层、引擎、数据、内容、测试）
- `docs/refactor/裁剪重构计划.md` — 本次裁剪的取舍依据
- `docs/archive/pre-refactor/` — 重构前的游戏版文档（**已失效，仅供追溯**）
- `docs/UI设计规范.md` — 雾蓝玻璃设计系统（色板/间距/组件/骨架/文案）
- `docs/讲义精写执行计划.md` — 讲义精写的唯一操作手册
- `docs/P0实施说明.md` / `P1实施说明.md` — 仅剩这两份与当前内容相关