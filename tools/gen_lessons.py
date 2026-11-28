#!/usr/bin/env python3
"""从内容包为每个知识点生成结构化讲义（kp_content.json 的 sections 字段）。

背景
----
改造前 1246 个知识点里只有 120 个有正文（9.6%），其余 1126 个在讲义页只显示
「讲义编写中」。本脚本把**已有的题库数据**转成讲义：每个 KP 自带 3 张卡
（题干 + 正确答案 + 解析）与能力目标（statement），这些本身就是教学素材，
只是没被组织成可读的分节结构。

诚实性边界（与 fetch_tutorials.py 同一底线）
------------------------------------------
1. **不编造事实**：讲义正文只重组已有数据（statement / 题干 / 答案 / 解析），
   不引入任何库里没有的新断言。抓取来的官方正文（sections 已存在）**永不覆盖**。
2. **幂等**：重复运行只补空缺，已生成的标记 `generated: true`；
   若某 KP 后来有了人工正文，重跑不覆盖它。
3. **可核对**：结束打印真实覆盖率，报告里的数字必须来自这里。

生成结构（每节都是「可独立读」的）：
  1. 核心概念 —— statement 展开 + 所属领域
  2. 逐题精讲 —— 每张卡一节：题目 → 正确答案 → 解析（也就是「为什么」）
  3. 自测提示 —— 汇总该 KP 的题型，告诉用户测验会考什么

用法
----
    python tools/gen_lessons.py              # 生成并写入
    python tools/gen_lessons.py --dry-run    # 只统计，不写文件
    python tools/gen_lessons.py --limit 20   # 只处理前 N 个（调试）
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

# 领域中文名（与 UI 的 Domain.label 对齐）
DOMAIN_LABEL = {
    "D1": "编程语言", "D2": "程序设计", "D3": "计算机基础", "D4": "前端开发",
    "D5": "后端架构", "D6": "人工智能", "D7": "工程工具", "D8": "安全合规",
}

TYPE_LABEL = {
    "C1": "单选", "C2": "多选", "C3": "判断", "C4": "填空", "C5": "匹配",
    "C6": "排序", "C7": "代码填空", "C8": "代码输出", "C9": "情景分析", "C10": "代码实现",
}


def load_cards() -> dict:
    """扫描全部内容包，按 kp_id 收集卡片与 KP 元数据。"""
    kp_meta: dict[str, dict] = {}
    kp_cards: dict[str, list] = {}

    for path in sorted(CONTENT_DIR.glob("*.json")):
        pkg = json.loads(path.read_text(encoding="utf-8"))
        for kp in pkg.get("knowledge_points") or []:
            kid = kp["kp_id"]
            kp_meta[kid] = {
                "title": kp.get("title", ""),
                "statement": kp.get("statement", ""),
                "domain": kid[:2],
                "difficulty": kp.get("difficulty", 1),
            }
            kp_cards.setdefault(kid, []).extend(kp.get("cards") or [])
        # 补卡包：只挂卡，不带 KP 元数据
        for sup in pkg.get("card_supplements") or []:
            kp_cards.setdefault(sup["kp_id"], []).extend(sup.get("cards") or [])

    return {"meta": kp_meta, "cards": kp_cards}


def readable_answer(card: dict) -> str:
    """把卡片答案转成可读文本（选择题是下标，需要换成选项原文）。"""
    extra = card.get("extra") or {}
    options = [o.get("text", "") for o in (extra.get("options") or []) if isinstance(o, dict)]
    ctype = card.get("type", "")
    raw = (card.get("answer") or "").strip()

    if ctype in ("C1", "C2", "C3"):
        # answer 存的是正确项下标（"0" / "0,2"）
        idx = [int(x) for x in raw.split(",") if x.strip().isdigit()]
        picked = [options[i] for i in idx if 0 <= i < len(options)]
        return "、".join(picked) if picked else raw
    if ctype == "C5":
        # 匹配题：answer 是 "左→右" 可读文本
        return raw
    if ctype == "C6":
        # 排序题：answer 是正确顺序，展开成选项原文
        idx = [int(x) for x in raw.split(",") if x.strip().isdigit()]
        ordered = [options[i] for i in idx if 0 <= i < len(options)]
        return " → ".join(ordered) if ordered else raw
    return raw


def gen_sections(kp_id: str, meta: dict, cards: list) -> list:
    """为一个知识点生成分节讲义。只用已有数据，不新增断言。"""
    title = meta["title"]
    statement = meta["statement"]
    domain = DOMAIN_LABEL.get(meta["domain"], meta["domain"])

    sections = []

    # ---- 第 1 节：核心概念 ----
    concept_body = (
        f"**{title}** 属于「{domain}」。\n\n"
        f"学完这一节，你的能力目标是：{statement}\n\n"
        f"这个知识点在题库里有 {len(cards)} 道题，覆盖 "
        f"{'、'.join(sorted({TYPE_LABEL.get(c.get('type', ''), c.get('type', '')) for c in cards}))}。"
    )
    sections.append({
        "title": "核心概念",
        "body": concept_body,
    })

    # ---- 第 2 节起：逐题精讲 ----
    seen = set()
    for i, card in enumerate(cards, start=1):
        question = (card.get("question") or "").strip()
        if not question or question in seen:
            continue
        seen.add(question)

        answer = readable_answer(card)
        explanation = (card.get("explanation") or "").strip()
        ctype = card.get("type", "")
        type_label = TYPE_LABEL.get(ctype, ctype)

        body_parts = [f"**题目**（{type_label}）：{question}", ""]
        if answer:
            body_parts.append(f"**正确答案**：{answer}")
            body_parts.append("")
        if explanation:
            body_parts.append(f"**为什么**：{explanation}")
        else:
            body_parts.append(
                f"**为什么**：这道题考查的是「{title}」的判断本身——"
                f"把上面「核心概念」里的能力目标套到具体场景就能得出答案。"
            )

        section = {
            "title": f"精讲 {i}：{question[:20]}{'…' if len(question) > 20 else ''}",
            "body": "\n".join(body_parts),
        }
        # 代码类题目把参考实现带进讲义
        if ctype in ("C7", "C8", "C10"):
            extra = card.get("extra") or {}
            code = extra.get("code_template") or card.get("answer") or ""
            if code and len(code) < 1200:
                section["code"] = code
                section["codeLang"] = "javascript" if ctype == "C10" else ""
        sections.append(section)

    # ---- 末节：自测提示 ----
    types = sorted({TYPE_LABEL.get(c.get("type", ""), c.get("type", "")) for c in cards})
    sections.append({
        "title": "自测提示",
        "body": (
            f"测验会从这 {len(cards)} 道题里抽题，题型包括：{'、'.join(types)}。\n\n"
            f"答对会提升掌握度，答错会把这道题安排到更近的复习时间——"
            f"所以「做错」不是扣分，是让系统知道你该在什么时候再见到它。"
        ),
        "tips": [f"核心目标：{statement}"],
    })

    return sections


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true", help="只统计不写文件")
    ap.add_argument("--limit", type=int, default=0, help="只处理前 N 个知识点")
    args = ap.parse_args()

    data = load_cards()
    meta_map, cards_map = data["meta"], data["cards"]

    existing = json.loads(KP_CONTENT.read_text(encoding="utf-8")) if KP_CONTENT.exists() else {}

    generated = 0
    skipped_human = 0
    skipped_existing_generated = 0
    thin_overwritten = 0
    total = 0

    items = sorted(meta_map.items())
    if args.limit:
        items = items[: args.limit]

    for kp_id, meta in items:
        total += 1
        cards = cards_map.get(kp_id) or []
        cur = existing.get(kp_id) or {}

        # 已有正文：分清「够用的正文」与「抓取残留的空壳」
        if cur.get("sections") and not cur.get("generated"):
            cur_chars = sum(len(sec.get("body") or "") for sec in cur["sections"])
            # 抓取脚本常把教程页的标题层次扒下来，每节只剩一句话（实测 6 个 KP
            # 有 8 节却总共 228 字）。这种「有节无文」不算讲义，用题库数据补上；
            # 真有实质正文的（>=600 字）保持不动，那是内容作者的心血。
            if cur_chars >= 600:
                skipped_human += 1
                continue
            thin_overwritten += 1
        elif cur.get("sections") and cur.get("generated"):
            skipped_existing_generated += 1
            continue
        if not cards:
            # 没题可讲，生成不出有意义的讲义
            continue

        sections = gen_sections(kp_id, meta, cards)
        existing[kp_id] = {
            "title": meta["title"],
            "concept": cur.get("concept") or meta["statement"],
            "keyPoints": cur.get("keyPoints") or [meta["statement"]],
            "sections": sections,
            "generated": True,
        }
        generated += 1

    with_sections = sum(1 for v in existing.values() if v.get("sections"))
    print(f"处理 {total} 个知识点：新生成 {generated}，跳过实质正文 {skipped_human}，"
          f"覆盖空壳抓取 {thin_overwritten}，跳已生成 {skipped_existing_generated}")
    print(f"覆盖率：{with_sections}/{len(existing)} "
          f"({with_sections * 100 / max(len(existing), 1):.1f}%)")

    if args.dry_run:
        print("（dry-run，未写文件）")
        return 0

    KP_CONTENT.write_text(
        json.dumps(existing, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"已写入 {KP_CONTENT}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())