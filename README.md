# 墨韵学习 · Moyun Academy

<p>
  <img alt="Platform" src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white&style=flat-square">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white&style=flat-square">
  <img alt="Compose" src="https://img.shields.io/badge/Compose%20M3-BOM%202024.12-4285F4?logo=jetpackcompose&logoColor=white&style=flat-square">
  <img alt="Room" src="https://img.shields.io/badge/Room-v11-003B57?style=flat-square">
  <img alt="Tests" src="https://img.shields.io/badge/JVM%20tests-485%20passed-brightgreen?style=flat-square">
  <img alt="Version" src="https://img.shields.io/badge/version-0.3.0-blue?style=flat-square">
  <img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue?style=flat-square">
</p>

**单机、离线、答题即复习的 Android 学习应用。** 把 1246 个知识点拆成 3738 张卡，按遗忘曲线安排每天该复习什么；答错自动进错题本，答对后推间隔。无账号、无云同步、无广告。

<p>
  <img src=".github/assets/screens/home.png" width="215" alt="首页">
  <img src=".github/assets/screens/stats.png" width="215" alt="统计">
  <img src=".github/assets/screens/learn.png" width="215" alt="讲解">
  <img src=".github/assets/screens/wrongbook.png" width="215" alt="错题详情（深色）">
</p>

## 下载安装

**最新安装包**：前往 [Releases](https://github.com/ltw1634823558/moyun-academy/releases/latest) 下载 `moyun-academy-<版本号>-release.apk`（正式签名，约 25 MB）。
例如当前版本是 `0.3.0`，文件名就是 `moyun-academy-0.3.0-release.apk`。

- 系统要求：**Android 8.0（API 26）及以上**
- MIUI / HyperOS 设备建议用 `adb install --no-streaming` 安装
- 同签名正式版可覆盖升级。旧调试版请先导出备份，确认可读取后再迁移。

也可以自行构建：见下方「快速开始」。

## 简介

墨韵学习只做一件事：**让你每天知道该学什么，并且真的记住**。

- 打开首页只回答一个问题——今天该复习哪些卡；
- 做完一局立刻结算：掌握度、正确率、下次复习时间；
- 学不动的时候可以看讲解、按领域专项练习、攒自己的卡组；
- 所有数据留在本机，换机靠备份文件。

## 功能

### 学习闭环

使用「上一题」与「下一题」翻页和改答，最后一题点「提交」。有漏题时会定位到第一道未完成题。切题和退出时保存草稿，判分与解析在整场提交后展示。系统仅保留最近一场草稿，开始其他模式会替换旧草稿。

- **到期优先**：`SrsScheduler` 按 `dueDate` 取卡；不足时用「最久未复习的已解锁卡」补位，不越过前置解锁闸门。
- **十种题型**：单选、多选、判断、填空、匹配、排序、代码填空、代码输出、情景、代码实现。
- **判分与掌握度**：`AnswerEvaluator` 按题型判分；答对涨掌握度（选择题 0.04 ~ 情景 0.07，答对不低于当前等级的题额外 +0.02，单次封顶 0.10），答错只影响排期、不扣掌握度。
- **点亮口径**：知识点**有过真实作答即点亮**（含练习和自测），掌握度单独计算并展示；没有作答记录的历史数据按 50% 掌握度兜底。
- **回炉补漏**：答错且前置知识点薄弱时，把前置卡提前加入复习（只改 `dueDate`，不伪造 `repetitions`/`interval`/`ease`/`lapses`）。
- **练习与复习的边界**：专项练习 / 卡组是自测——**做题即学习**：写入作答记录与掌握度（因此会点亮、会计入今日与诊断），但**不改 SRS 复习排期**；讲解页与目录的「测验」、错题本重练走完整复习结算（含排期）。

### 内容与浏览

- **三级目录**：8 个大目录 → 102 个小目录 → 知识点，任意一级都能直接开练；支持全局搜索。
- **职业路径**：前端 / 后端 / DevOps / 数据科学 / AI 工程五条跨目录路线。
- **讲解页**：概念、分节目录、要点速记、代码块（行号 + 高亮 + 复制 + 折叠），底部直达测验。
- **技能树图谱**：DAG 分层布局，三态节点（已点亮 / 可点亮 / 锁定），锁定节点给「建议先学」；章号按数值排序（`D2.10` 不排在 `D2.2` 前）。
- **图鉴**：按领域看收集进度，点亮状态与讲解、测验互通。

### 错题本

- **自动收集**：`srs_states.lapses > 0` 的卡自动进入；**手动钉住**的题答对也保留。
- **单题详情**：点开任一题可看题干、参考答案、解析，以及**知识点出处**（编号 + 标题 + 掌握度 + 等级）。
- **一键回溯**：详情里的「去复习这个知识点」直接跳到讲解页，先学再测；也支持「重练这题」和移出。

### 统计与反馈

- **复习负荷预测**：未来 7 日到期投影（逾期 / 今日 / 峰值），超载时引导去设置页「一键分摊」。
- **学习诊断**：基于 `battle_answers` 的逐题正确率，给出薄弱领域与题型；样本不足不下结论。
- **学习台账**：跨天连续天数 + 12 周打卡热力图（纯派生、不入库）。
- **学习曲线**：按自然周正确率折线；空白周留空，样本不足不判趋势。
- **结算页**：正确率、用时、逐题对错与正确答案。

### 数据与外观

- **备份导出 / 恢复**：走系统文件选择器导出到任意位置；恢复前先展示摘要（导出时间 / 知识点数 / 排期数 / 作答数 / 卡组数），确认后合并覆盖。
- **一键分摊**：把逾期卡摊到未来 7 天，缓解负荷峰值。
- **清空进度**：重置掌握度与排期、清空作答与卡组（题库内容不删）。
- **外观三档**：浅色 / 深色 / 跟随系统；深色按 WCAG 对比度校正（正文对卡片 ≥ 7:1），并带对比度单测守卫。
- **阅读设置**：字号 90% / 100% / 115% / 130%、减少动效；每日答题目标与复习提醒时间可调。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Kotlin 2.0.21 |
| UI | Jetpack Compose（Material 3，BOM 2024.12.01）+ Navigation Compose |
| 架构 | MVVM + 单向数据流（StateFlow） |
| DI | Hilt 2.51.1（KSP） |
| 持久化 | Room 2.6.1（v11，10 条手写 Migration） |
| 序列化 | kotlinx.serialization 1.7.3 |
| 异步 | Coroutines / Flow 1.9.0 |
| 后台 | WorkManager 2.9.1（复习提醒） |
| 构建 | AGP 8.13.2 · Gradle 8.13 · JDK 17 · minSdk 26 / target 35 |

## 架构

```mermaid
flowchart LR
  UI[Compose UI<br/>screens · components · theme] --> VM[ViewModel<br/>StateFlow 意图]
  VM --> UC[UseCase<br/>开始/提交/结算/备份]
  UC --> Engine[core/domain<br/>纯 Kotlin 引擎]
  UC --> Repo[core/data<br/>Repository · Room · Importer]
  Repo --> DB[(Room v11<br/>13 张表)]
  Repo --> Store[SessionStore<br/>PrefsStore]
```

设计约束：

- `core/domain` **不依赖 Android**，全部可 JVM 单测；UI 只订阅状态、发意图；
- 结算在 `database.withTransaction { }` 内完成，避免「排期写了一半」；
- 会话快照落在 `SessionStore`，进程被杀后可恢复，但已结算的快照不会重复提交；
- 每个内容包独立事务导入。失败包可在设置页查看原因并重试，已成功导入的包保持可用。

## 快速开始

### 环境要求

- Android Studio（含 JBR 17）或 JDK 17
- Android SDK Platform 35 + Build Tools
- 真机 / 模拟器 Android 8.0（API 26）以上

### 构建与安装

```bash
# 调试包
./gradlew assembleDebug
adb install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk

# 自签 Release（需 keystore.properties，见下）
./gradlew distReleaseApk
adb install --no-streaming -r "dist/moyun-academy-$(grep -m1 'versionName = "' app/build.gradle.kts | cut -d'"' -f2)-release.apk"

# 只构建不复制时用 assembleRelease（产物在 app/build/outputs/apk/release/）
./gradlew assembleRelease
```

> **MIUI / HyperOS**：安装必须加 `--no-streaming`，否则会被系统拦截。
>
> **签名**：从 0.2.1 起，Debug 使用独立的 `.debug` 包名，可以与正式版并存，数据相互隔离。

首次签名（只需一次）：

```powershell
tools/setup-signing.ps1   # 生成 keystore/ 与 keystore.properties（均已 gitignore）
```

Windows 下若 `JAVA_HOME` 未配置，可临时指定 Android Studio 自带 JBR：

```bash
export JAVA_HOME="/c/Users/<you>/.jdks/jbr-21"
export PATH="$JAVA_HOME/bin:$PATH"
```

## 测试与质量

```bash
./gradlew testDebugUnitTest        # JVM 单元测试
./gradlew :app:lintDebug           # Android Lint
./gradlew assembleDebug            # 编译 + 打包

python tools/audit_lessons.py --gate   # 讲义结构与 3738 张卡的内容闸门
node tools/verify-code-cards.mjs       # 代码题：参考解必须解得出自己的用例
```

覆盖范围：会话状态机、取卡策略、SRS 排期、十题型判分、能力等级与掌握度权重、卡组规则、负荷预测、诊断、台账、学习曲线、技能树布局与章序、内容包校验（题干全库不重复 / 配对排序合法性 / 每 KP ≥ 3 卡 / assets 与随包清单一一对应）、备份往返、内容导入原子性与回滚、主题对比度。

> 统一检查入口为 `python tools/check_release.py`。设备端运行 `./gradlew connectedDebugAndroidTest`，覆盖 v1 到 v10 升级、题目迁移、结算幂等、恢复回滚与大数据量统计。

## 内容生产

- 内容包位于 `app/src/main/assets/content/`（102 个 JSON，`schema_version=1`），`BootstrapUseCase.SHIPPED_PACKAGES` 必须与目录一一对应（有测试守着）。
- 讲义与动画的内容源在 `tools/lessons/`、`tools/visuals/`，由 `merge_lessons.py` / `merge_visuals.py` 合并进 assets。
- 每张卡使用永久 `card_id`，格式为 `<package_id>-<包内唯一编号>`，编号部分不含连字符。修订既有包需递增 `content_version`，禁止复用旧编号。修改讲义或分步图后同步更新打包文件。
- 新增内容必须通过 `ContentValidator`、`ContentLibraryGateTest` 与上面的两个内容闸门。
- **禁止模板批量生成题目**：正确项不能是 KP statement 原文，干扰项不能是「X 在所有场景下都是最优选择」这类废话；补题只能人工编写，或 AI 出题 + 结构闸门 + 人工抽检。
- 撰写规范与操作手册见 [docs/讲义精写执行计划.md](docs/讲义精写执行计划.md)。

## 数据与迁移

- 数据库 `moyun.db`，Room **v11**、13 张表；版本变更必须写 `Migration` + 迁移测试，禁止破坏性重建。
- 备份包含掌握度、排期、作答记录、卡组与手动错题；恢复是**合并覆盖**语义，本机新增作答保留。
- 默认导出 `.moyun` 分块压缩备份，不加密。新版可读旧版 JSON，旧版应用不能导入新格式。旧档缺少题库身份时会保留可确认的进度，并在预览中提示跳过项。恢复时覆盖对应进度与排期、合并作答和手动错题，备份中的非空卡组列表整体替换本地卡组。旧版无法确认身份的题目会提示跳过。恢复或重置会清除草稿。
- 卸载即丢全部数据；建议定期在 设置 → 数据 中导出备份。

## 项目结构

```text
app/src/main/java/com/moyun/academy/
├── core/model/      领域模型（StudySession / Card / SrsState / Common）
├── core/domain/     纯 Kotlin 引擎（无 Android 依赖，全部可 JVM 单测）
│                    SessionEngine / QuestionEngine / SrsScheduler / AnswerEvaluator /
│                    AbilityLevel + MasteryRules / DeckRules / ForecastEngine /
│                    DiagnosisEngine / HabitEngine + StudyHeatmap / LearningCurveEngine /
│                    KnowledgeGraphEngine + Labels / CatalogTree + ChapterOrdering /
│                    RemediationEngine / DomainGrouping / CodeJudge / BalanceConfig
├── core/data/       Room（DAO / Entity / Migration）、内容导入与校验、
│                    SessionStore、Backup、PrefsStore、刷新信号
├── core/judge/      WebView 代码题运行判分
├── core/usecase/    StartSession / SubmitAnswer / SettleSession / DeckUseCase /
│                    BackupUseCase / RescheduleUseCase / ResetProgressUseCase /
│                    WrongBookUseCase / GetForecast / GetDiagnosis / GetHabit / GetLearningCurve
├── core/notify/     复习提醒（WorkManager）
├── navigation/      AppNavHost（4 Tab + 子路由）
├── ui/              home / catalog / learn / study / result / practice / wrongbook /
│                    codex / graph / deck / stats / settings / components / theme
└── di/              Hilt 模块
app/src/main/assets/content/   102 个内容包
app/src/main/assets/config/    目录、职业路径、讲义与动画的随包配置
tools/                         内容合并/体检脚本与签名初始化（开发用，不随包发布）
docs/                          讲义精写执行计划
```

## 设计系统

界面采用「雾蓝玻璃」：中性浅蓝底 + 半透明玻璃卡 + 发丝描边，强调色占比 < 5%。令牌集中在 `ui/theme/MoyunTokens.kt`：

- 圆角 6 / 10 / 14 / 20 / 28；间距 4 的倍数，页边距 16，段间距 24；
- 字重只用 400 / 600；数字统一等宽（`tnum`）；
- 动效 90–340 ms，按下列表 8dp 渐入 + 30 ms 错峰；「减少动效」开启后全部归零；
- 深浅色共用同一套组件，深色单独校正对比度而不是简单反色。

## 已知限制

1. 单机无同步，换机只能靠备份文件手工迁移；
2. 备份是合并覆盖，不是镜像还原；
3. 部分历史内容题干偏套路（模板化补卡已清理，其余需逐包重写）；
4. 技能树图谱章内横向滚动，滚出屏幕的节点不进无障碍树（平台裁剪）；
5. TalkBack 未做人耳听感核对（开发机 GMS 停用）。

## 贡献

环境搭建、签名配置与提交流程详见 [CONTRIBUTING.md](CONTRIBUTING.md)。要点：

1. 从 `main` 切分支，保持提交小而聚焦；
2. 提交信息用 `type(scope): summary`（`feat` / `fix` / `refactor` / `test` / `docs` / `chore`）；
3. 提交前必须通过：`python tools/check_release.py`；
4. 涉及数据库、判分、排期的改动，必须同时补 JVM 单测；涉及 UI 的改动请附真机截图。

## 开源许可

原始应用代码、构建与测试工具、项目撰写的文档和学习材料采用 [Apache-2.0](LICENSE)。第三方文档、商标及其原始材料保留各自许可；项目只授予自己有权许可的内容。详见 [NOTICE](NOTICE) 和 [第三方来源说明](THIRD_PARTY_NOTICES.md)。APK 使用签名证书 SHA-256 `476b364714617b44cd01b78a663e7e0f3b130d34d9e96d702082c2dad1f9db97`，CI 会校验指纹并生成构建证明。
