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


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--gate", action="store_true", help="覆盖率不达标则非零退出")
    ap.add_argument("--json", action="store_true", help="输出 JSON")
    args = ap.parse_args()

    kp_ids = load_all_kp_ids()
    content = json.loads(KP_CONTENT.read_text(encoding="utf-8")) if KP_CONTENT.exists() else {}
    visual = json.loads(KP_VISUAL.read_text(encoding="utf-8")) if KP_VISUAL.exists() else {}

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
        print()
        print("=== 分步可视化 ===")
        print(f"已配可视化      {len(visual_for_real_kp)}")
        print(f"孤儿可视化      {len(visual_ids - kp_ids)}  (指向不存在的知识点)")
        print()
        print("=== 质量问题 ===")
        print(f"标题被题干截断  {len(truncated)}")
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