#!/usr/bin/env python3
"""内容覆盖率与质量闸门（讲义 + 可视化）。

用途
----
1. **覆盖率**：多少知识点有讲义正文、多少配了分步可视化。
2. **质量红线**：抓出「标题是填空题题干」「正文只有一句空话」这类瑕疵。
3. **可作 CI 闸门**：`--gate` 模式下覆盖率不达标就非零退出。

为什么需要这个脚本
------------------
改造前 1246 个知识点只有 120 个有正文（9.6%），讲义页对 90% 的知识点只显示
「讲义编写中」。补完之后必须能**随时量出来**到底补到哪了，否则「已经全覆盖」
就变成一句无法核实的声称。

用法
----
    python tools/audit_lessons.py            # 打印报告
    python tools/audit_lessons.py --gate     # 作为闸门（覆盖率不足则退出码 1）
    python tools/audit_lessons.py --json     # 机器可读输出
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding='utf-8')

ROOT = Path(__file__).resolve().parent.parent
CONTENT_DIR = ROOT / "app" / "src" / "main" / "assets" / "content"
KP_CONTENT = ROOT / "app" / "src" / "main" / "assets" / "config" / "kp_content.json"
KP_VISUAL = ROOT / "app" / "src" / "main" / "assets" / "config" / "kp_visual.json"

# 闸门阈值：低于这些就判失败
MIN_LESSON_COVERAGE = 1.00      # 每个知识点都要有讲义正文
MIN_VISUAL_COUNT = 150          # 真正有逐步过程可演的约 150 个（<a href="关键词粗筛 207">，其余为概念性）
MIN_SECTION_COUNT = 2           # 一节正文不算讲义
MIN_BODY_CHARS = 300            # 讲义正文总字数下限


def load_all_kp_ids() -> set:
    """从内容包统计真实存在的知识点（以题库为准，不以 kp_content 为准）。"""
    ids = set()
    for path in sorted(CONTENT_DIR.glob("*.json")):
        pkg = json.loads(path.read_text(encoding="utf-8"))
        for kp in pkg.get("knowledge_points") or []:
            ids.add(kp["kp_id"])
    return ids


def is_truncated_title(title: str) -> bool:
    """标题以填空下划线结尾 → 生成内容包时把题干当成了标题。"""
    t = title.rstrip()
    return t.endswith("____") or t.endswith("___") or t.endswith("__") or "____" in t


import re

GENERIC_TITLES = {
    '实例', '基本概念与特点', '声明数组', '初始化数组', '核心概念', '全局组件实例',
    '语法', '演示数据库', '应用实例', '什么是指针？', '如何处理', '变量范围',
    '前提条件', '浏览器支持',
}


def _entities(text: str) -> list:
    parts = re.split(r'[|\s()：:，,、]+', text or '')
    return [p.strip() for p in parts if len(p.strip()) >= 2 and p.strip() not in GENERIC_TITLES]


def _related(sec_titles: list, kp_title: str) -> bool:
    """章节主题词与知识点标题是否有语义交集（双向子串）。"""
    kl = (kp_title or '').lower()
    ke = _entities(kp_title)
    for st in sec_titles:
        for e in _entities(st):
            el = e.lower()
            if el in kl:
                return True
            for k in ke:
                if k.lower() in el or el in k.lower():
                    return True
    return False


def _title_lang(t: str):
    tl = (t or '').lower()
    if 'javascript' in tl or 'console.log' in tl:
        return 'js'
    if 'vue' in tl or 'typescript' in tl or ' ts' in tl:
        return 'js'
    if 'python' in tl or 'numpy' in tl or 'pytorch' in tl:
        return 'python'
    if 'java' in tl and 'javascript' not in tl:
        return 'java'
    # 顺序与边界都重要：「Cargo 构建」里含 "go " 会被旧判断当成 Go 篇目，
    # 进而把 Rust 代码判成语言错配。rust/cargo 先判，go 用词边界。
    if 'rust' in tl or 'cargo' in tl:
        return 'rust'
    if re.search(r'\bgo\b', tl) or tl.startswith('go'):
        return 'go'
    if 'sql' in tl or 'mysql' in tl:
        return 'sql'
    return None


def _code_lang(code: str):
    s = (code or '').strip()
    if re.search(r'public static void main|System\.out\.println|public class', s):
        return 'java'
    if re.search(r'^\s*(def|class)\s+\w+.*:', s, re.M):
        return 'python'
    if re.search(r'\bfunc\s+\w+\(|:=', s):
        return 'go'
    if re.search(r'\b(SELECT|INSERT INTO)\b', s, re.I):
        return 'sql'
    if re.search(r'\b(let\s+mut|impl\s+\w+|fn\s+\w+\s*\(|println!)', s):
        return 'rust'
    if re.search(r'console\.log|const\s+\w+\s*=|=>', s):
        return 'js'
    return None


# 「中性语言」不参与错配判定：shell 命令、配置片段、纯文本说明在任何主题的
# 讲义里都可能合法出现。2026-11 实测：讲 go.mod 的篇目里写了 go 命令，
# 被旧逻辑当作 js 错配，闸门误拦。
NEUTRAL_LANGS = {'bash', 'shell', 'sh', 'text', 'toml', 'yaml', 'yml', 'json',
                 'ini', 'diff', 'powershell', 'ps1'}
FAMILY = {
    'js': 'js', 'javascript': 'js', 'typescript': 'js', 'ts': 'js', 'vue': 'js',
    'py': 'python', 'python': 'python',
    'java': 'java', 'kotlin': 'java', 'kt': 'java', 'scala': 'java',
    'go': 'go', 'golang': 'go',
    'rust': 'rust',
    'sql': 'sql', 'mysql': 'sql', 'postgresql': 'sql', 'sqlite': 'sql',
    'c': 'c', 'c++': 'c', 'cpp': 'c',
    'php': 'php',
    'neutral': 'neutral',
}


def _lang_family(lang):
    """把 codeLang 归一到「语言家族」；中性语言返回 'neutral'，未知返回 None。"""
    l = (lang or '').strip().lower()
    if not l:
        return None
    if l in NEUTRAL_LANGS:
        return 'neutral'
    return FAMILY.get(l)


def audit_code_material(content: dict) -> dict:
    """核对代码素材与知识点是否匹配。

    两类真实发生过的错配（2026-11 逐条核对发现）：
    1. **语言错配**：JavaScript 知识点挂着 Java 的 TestArray.java
    2. **主题误挂**：多个知识点共用同一份抓取章节，其中只有 1 个对得上
       （如「Windows WSL 版本区别」被 5 个 Linux 知识点共用）
    """
    lang_mismatch = []
    topic_mismatch = []
    groups: dict = {}

    for kp_id, item in content.items():
        sections = item.get('sections') or []
        if not sections:
            continue
        title = item.get('title', '')
        # 语言错配
        tlang = _title_lang(title)
        if tlang:
            for sec in sections:
                code = sec.get('code')
                if code and len(code.strip()) > 10:
                    # 优先用作者声明的 codeLang（渲染器也用它）；只有缺声明时才靠内容嗅探。
                    # 中性语言（shell/配置/纯文本）不参与判定，否则会把
                    # 「讲 go.mod 却只写 go 命令」这类正常讲义误判成语言错配。
                    clang = _lang_family(sec.get('codeLang')) or _code_lang(code)
                    if clang and clang != 'neutral' and clang != tlang:
                        lang_mismatch.append((kp_id, title, tlang, clang))
                        break
        # 主题误挂：只对未生成的（抓取来的）内容判，生成内容按题库构造不会错
        if not item.get('generated'):
            sig = '|'.join((s.get('title') or '')[:16] for s in sections[:3])
            groups.setdefault(sig, []).append((kp_id, title, [s.get('title') for s in sections[:5]]))

    for sig, items in groups.items():
        if len(items) < 2:
            continue
        for kp_id, title, sts in items:
            if not _related(sts, title):
                topic_mismatch.append((kp_id, title))

    return {
        'lang_mismatch': lang_mismatch,
        'topic_mismatch': topic_mismatch,
    }


def audit_card_quality() -> dict:
    """题目质量检查：目标题、代码片段标题、判断题答案分布。

    这三项都是真实发生过的问题：
    1. **目标题**：1003 道「以下哪项是「X」的能力目标？」——测的是背目录，不是技术
    2. **代码片段标题**：40 个知识点名被写成 `console.log([1,2,3].reduce((` 这类代码
    3. **判断题一边倒**：877/977 答案是「正确」，全选「正确」能拿 90% 分
    """
    import collections
    goal_cards = 0
    empty_expl = 0
    code_titles = []
    judge_answers = collections.Counter()

    for path in sorted(CONTENT_DIR.glob('*.json')):
        pkg = json.loads(path.read_text(encoding='utf-8'))
        for kp in pkg.get('knowledge_points') or []:
            t = kp.get('title', '')
            # 排除合法的复杂度写法（O(n log n)、O(1)）与常见术语括号
            probe = re.sub(r'O\([^)]*\)', '', t)
            probe = re.sub(r'（[^）]*）', '', probe)
            probe = re.sub(r'\([^)]*\)', '', probe)
            if re.search(r'[(){}\[\]=<>]', probe) or probe.rstrip().endswith(('(', '（', '=', '=>')):
                code_titles.append((kp['kp_id'], t))
        pools = []
        for kp in pkg.get('knowledge_points') or []:
            pools += kp.get('cards') or []
        for sup in pkg.get('card_supplements') or []:
            pools += sup.get('cards') or []
        for c in pools:
            q = c.get('question') or ''
            if '能力目标' in q or '的能力目标是' in q:
                goal_cards += 1
            if not (c.get('explanation') or '').strip():
                empty_expl += 1
            if c.get('type') == 'C3':
                judge_answers[c.get('answer')] += 1

    ok = judge_answers.get('正确', 0)
    ng = judge_answers.get('错误', 0)
    true_ratio = ok / max(ok + ng, 1)

    return {
        'goal_cards': goal_cards,
        'empty_explanation': empty_expl,
        'code_style_titles': code_titles,
        'judge_true_ratio': round(true_ratio, 4),
        'judge_counts': dict(judge_answers),
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--gate", action="store_true", help="覆盖率不达标则非零退出")
    ap.add_argument("--json", action="store_true", help="输出 JSON")
    args = ap.parse_args()

    kp_ids = load_all_kp_ids()
    content = json.loads(KP_CONTENT.read_text(encoding="utf-8")) if KP_CONTENT.exists() else {}
    visual = json.loads(KP_VISUAL.read_text(encoding="utf-8")) if KP_VISUAL.exists() else {}

    # 区分「人工精写」与「自动生成」：用户要的是前者，混在一起会虚报进度
    manual_count = sum(1 for v in content.values() if v.get('manual'))
    generated_count = sum(1 for v in content.values() if v.get('generated'))

    with_lesson = []
    thin_lesson = []
    body_chars_total = 0
    for kp_id in kp_ids:
        item = content.get(kp_id) or {}
        sections = item.get("sections") or []
        chars = sum(len(s.get("body") or "") for s in sections)
        body_chars_total += chars
        if sections and len(sections) >= MIN_SECTION_COUNT and chars >= MIN_BODY_CHARS:
            with_lesson.append(kp_id)
        elif sections:
            thin_lesson.append((kp_id, len(sections), chars))

    missing_lesson = sorted(kp_ids - set(with_lesson) - {k for k, _, _ in thin_lesson})

    visual_ids = {
        k for k, v in visual.items()
        if v.get("frames") and v.get("kind") in {"array", "tree", "graph", "pointer", "flow"}
    }
    visual_for_real_kp = visual_ids & kp_ids

    code_audit = audit_code_material(content)
    truncated = [
        (kp_id, (content.get(kp_id) or {}).get("title", ""))
        for kp_id in kp_ids
        if is_truncated_title((content.get(kp_id) or {}).get("title", ""))
    ]

    total = len(kp_ids)
    lesson_cov = len(with_lesson) / max(total, 1)

    report = {
        "kp_total": total,
        "lesson_covered": len(with_lesson),
        "lesson_coverage": round(lesson_cov, 4),
        "lesson_thin": len(thin_lesson),
        "lesson_missing": len(missing_lesson),
        "body_chars_total": body_chars_total,
        "manual_lessons": manual_count,
        "generated_lessons": generated_count,
        "avg_body_chars": round(body_chars_total / max(len(with_lesson), 1), 1),
        "visual_total": len(visual_for_real_kp),
        "visual_orphan": len(visual_ids - kp_ids),
        "truncated_title_count": len(truncated),
    }

    if args.json:
        print(json.dumps(report, ensure_ascii=False, indent=2))
    else:
        print("=== 讲义覆盖 ===")
        print(f"知识点总数      {total}")
        print(f"讲义达标        {len(with_lesson)}  ({lesson_cov * 100:.1f}%)")
        print(f"讲义过薄        {len(thin_lesson)}  (<{MIN_SECTION_COUNT} 节或 <{MIN_BODY_CHARS} 字)")
        print(f"讲义缺失        {len(missing_lesson)}")
        print(f"正文总字数      {body_chars_total}  (平均 {report['avg_body_chars']} 字/知识点)")
        print(f"  ├ 人工精写    {manual_count}  (真讲义)")
        print(f"  └ 自动生成    {generated_count}  (摘要，待重写)")
        print()
        print("=== 分步可视化 ===")
        print(f"已配可视化      {len(visual_for_real_kp)}")
        print(f"孤儿可视化      {len(visual_ids - kp_ids)}  (指向不存在的知识点)")
        print()
        print("=== 质量问题 ===")
        print(f"标题被题干截断  {len(truncated)}")
        print(f"代码语言错配    {len(code_audit['lang_mismatch'])}")
        print(f"章节主题误挂    {len(code_audit['topic_mismatch'])}")
        card_q = audit_card_quality()
        print(f"能力目标型垃圾题 {card_q['goal_cards']}")
        print(f"代码片段标题    {len(card_q['code_style_titles'])}")
        print(f"空解析          {card_q['empty_explanation']}")
        print(f"判断题「正确」占比 {card_q['judge_true_ratio'] * 100:.1f}%  {card_q['judge_counts']}")
        for kp_id, title, tl, cl in code_audit['lang_mismatch'][:5]:
            print(f"  {kp_id}  {title[:26]}  标题={tl} 代码={cl}")
        for kp_id, title in code_audit['topic_mismatch'][:5]:
            print(f"  {kp_id}  {title[:30]}  章节与主题无关")
        if truncated[:5]:
            for kp_id, t in truncated[:5]:
                print(f"  {kp_id}  {t[:40]}")

        if missing_lesson[:5]:
            print()
            print("讲义缺失示例：", ", ".join(missing_lesson[:5]))

    if args.gate:
        failures = []
        if lesson_cov < MIN_LESSON_COVERAGE:
            failures.append(
                f"讲义覆盖率 {lesson_cov * 100:.1f}% < 要求 {MIN_LESSON_COVERAGE * 100:.0f}%"
            )
        cq = audit_card_quality()
        if cq['goal_cards'] > 0:
            failures.append(f"仍有 {cq['goal_cards']} 道「能力目标型」垃圾题")
        if cq['code_style_titles']:
            failures.append(f"仍有 {len(cq['code_style_titles'])} 个知识点标题是代码片段")
        if cq['empty_explanation'] > 0:
            failures.append(f"有 {cq['empty_explanation']} 张卡解析为空")
        if cq['judge_true_ratio'] > 0.70 or cq['judge_true_ratio'] < 0.30:
            failures.append(
                f"判断题答案分布失衡：正确占 {cq['judge_true_ratio'] * 100:.1f}%"
                f"（应在 30%~70%）——用户可能靠全选一边刷分"
            )
        if code_audit['lang_mismatch']:
            failures.append(f"存在 {len(code_audit['lang_mismatch'])} 处代码语言错配")
        if code_audit['topic_mismatch']:
            failures.append(f"存在 {len(code_audit['topic_mismatch'])} 处章节主题误挂")
        if len(visual_for_real_kp) < MIN_VISUAL_COUNT:
            failures.append(
                f"可视化 {len(visual_for_real_kp)} 个 < 要求 {MIN_VISUAL_COUNT} 个"
            )
        if failures:
            print()
            for f in failures:
                print(f"[闸门失败] {f}")
            return 1
        print()
        print("[闸门通过]")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())