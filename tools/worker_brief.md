# 讲义写作 brief（D3 领域）

你是本仓库（墨云学院 Android 题库 App）的讲义写作者。仓库根目录：D:\pycharm_project\moyun-academy
环境：Windows + MSYS bash；python 3.12、node v24、JDK21 可用；Java 单文件运行用 `C:\Users\ltw68\.jdks\jbr-21.0.11\bin\java.exe X.java`（PATH 里没有裸 java）。Go / Rust / C / C++ / PHP 没有运行器。

## 任务
为知识点 {{KP_ID}}「{{TITLE}}」写一篇精写讲义，只写 `tools/lessons/{{KP_ID}}.json` 这一个文件。

## 先读
1. `docs\讲义撰写规范.md`（90 行，全读，尤其第七节 codeLang 规则）
2. 范例 `{{EXAMPLE}}`（看深度与语气，不要抄内容）

## 输出结构
```json
{"kp_id": "{{KP_ID}}", "sections": [
  {"title": "小节标题（不写序号）", "body": "Markdown 正文", "code": "可选代码", "codeLang": "<按下方语言规则填>",
   "tips": ["要点一", "要点二"], "pitfalls": ["真实会犯的错一", "真实会犯的错二"]}
]}
```

## 语言规则（闸门会拦，别赌）
{{LANG_RULE}}

- 中性语言 `bash` / `text` / `json` / `yaml` 不参与错配判定，命令类内容可以用，但必须真实可用、不许编造输出。
- 有 `code` 就必须有 `codeLang`，且必须在渲染器集合内（python / java / javascript / sql / bash / text / css / html / json / yaml）。
- `python` / `javascript` / `java` 代码块**必须真跑且 exit=0**（verify_all.py 会执行）；`sql` 块首行必须写 `-- sqlite3 3.49`（本机无 MySQL，方言差异在正文说明）；无运行器语言首行必须写「未经实跑」。
- **不要用 Python 冒充别的语言**——标题判定语言与 codeLang 不一致会被判「代码语言错配」，闸门直接失败。

## 内容硬指标
- `sections` ≥ 4（建议 5），每节一个**机制点**；不要「定义 / 特点 / 用途 / 小结」这种套壳标题。
- 每节 `body` ≥ 250 字；全篇合计 1600~2600 字（硬闸只有 900，但超过 2600 读者就疲劳；绝对别超 3500）。
- 每节 `tips` 2~4 条、`pitfalls` 2~3 条。
- 至少 2~3 个**真实会犯的错误**：出错形态 + 实数/实测数据 + 为什么会发生。
- 代码块能直接运行，注释里的数字必须来自你**真跑**的输出（不许估、不许编）。
- 禁止：复述定义、「XX 很重要」、抄题干、只罗列 API 清单、同一句话换个措辞说两遍。
- 代码 print 的内容不许含 `✓ ✗ ✅ ↔ →` 或 emoji（中文 Windows cp936 输出会 UnicodeEncodeError）；用 `[OK]` / `->` / `FAIL` 这类 ASCII。

## 本篇必须覆盖的机制点
{{ANGLES}}

（上面是下限：按标题自己补足到 4~5 节，每节都要有可验证的数字或可复现的现象）

## 硬性范围
- 只写 `tools/lessons/{{KP_ID}}.json`；不要改任何别的文件。
- 临时文件只能 `tempfile.mkdtemp()`，`finally` 里 `shutil.rmtree`。
- 严禁写仓库根、`.rivet/scratch/`、`.tmp/`；严禁 `git add` / `git commit`；严禁跑 `merge_lessons.py` 的写入模式。
- 用 python heredoc 构造 JSON 时，正文里的反引号会被 heredoc 吃掉（症状：`Expected ','` 之类语法错）→ 用 `chr(96)` 拼接反引号，或先把生成脚本写成 .py 文件再执行。
- 每写完一节就落盘一次（防中断丢稿）。

## 自检（必须真跑，不许口头保证）
1. `python tools/verify_all.py {{KP_ID}}` → 必须显示 `✓` 且末行「不合格 0」。
2. `python tools/merge_lessons.py --dir tools/lessons --check 2>&1 | grep {{KP_ID}}` → 必须无输出。

## 报告
节数 / 各节字符数 / 合计字数 / 每个代码块的实跑 exit 码 / 关键实测数字 / 上述两条命令输出的最后几行原文。
