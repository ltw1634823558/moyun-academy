#!/usr/bin/env python3
"""精写讲义（人工撰写内容的落盘工具）。

背景
----
自动生成的讲义（tools/gen_lessons.py）本质是把题库数据重排成章节——
「核心概念 + 题目原样 + 自测提示」。它**不是讲义**：没有一个字在讲
「这个技术为什么这样设计」「什么时候该用它」。

真正详尽的讲义必须人工撰写。这个脚本负责把手工写好的 JSON 片段
合并进 kp_content.json，并提供质量闸门（字数/结构校验），
避免「看起来写了很多，其实还是套话」。

数据格式（tools/lessons/D1.1.1.001.json）：
{
  "kp_id": "D1.1.1.001",
  "sections": [
    {"title": "...", "body": "Markdown 正文", "code": "...", "codeLang": "python",
     "tips": ["..."], "pitfalls": ["..."]}
  ]
}

用法
----
    python tools/merge_lessons.py --dir tools/lessons          # 合并全部
    python tools/merge_lessons.py --dir tools/lessons --check  # 只校验不写
"""
from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding='utf-8')

ROOT = Path(__file__).resolve().parent.parent
KP_CONTENT = ROOT / 'app' / 'src' / 'main' / 'assets' / 'config' / 'kp_content.json'

# 质量闸门：低于这些说明还是「摘要」而不是讲义
MIN_BODY_CHARS = 900      # 单个知识点正文总字数
MIN_SECTIONS = 3          # 至少 3 节
MIN_ONE_SECTION = 200     # 任意一节不少于 200 字（防「一节一句话」凑数）


def check_lesson(lesson: dict) -> list[str]:
    """校验一篇讲义是否达到「详尽」标准，返回问题列表。"""
    problems = []
    sections = lesson.get('sections') or []
    if len(sections) < MIN_SECTIONS:
        problems.append(f'只有 {len(sections)} 节，至少要 {MIN_SECTIONS} 节')
    total = 0
    for s in sections:
        body = s.get('body') or ''
        total += len(body)
        if len(body) < MIN_ONE_SECTION:
            problems.append(f'节「{s.get("title", "")[:20]}」正文只有 {len(body)} 字，至少 {MIN_ONE_SECTION}')
    if total < MIN_BODY_CHARS:
        problems.append(f'正文合计 {total} 字，至少 {MIN_BODY_CHARS}')
    return problems


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument('--dir', default='tools/lessons')
    ap.add_argument('--check', action='store_true', help='只校验，不写入')
    args = ap.parse_args()

    lesson_dir = ROOT / args.dir
    if not lesson_dir.exists():
        print(f'目录不存在：{lesson_dir}')
        return 1

    files = sorted(lesson_dir.glob('*.json'))
    if not files:
        print('没有找到讲义文件')
        return 1

    content = json.loads(KP_CONTENT.read_text(encoding='utf-8'))
    merged = 0
    failed = []

    for f in files:
        lesson = json.loads(f.read_text(encoding='utf-8'))
        kp_id = lesson.get('kp_id') or f.stem
        problems = check_lesson(lesson)
        if problems:
            failed.append((kp_id, problems))
            continue
        if args.check and content.get(kp_id, {}).get("sections") != lesson["sections"]:
            failed.append((kp_id, ["源讲义与打包结果不一致，请先合并讲义"]))
            continue
        content[kp_id] = {
            'title': content.get(kp_id, {}).get('title', kp_id),
            'concept': content.get(kp_id, {}).get('concept', ''),
            'keyPoints': content.get(kp_id, {}).get('keyPoints', []),
            'sections': lesson['sections'],
            # manual 标记：gen_lessons.py 不会覆盖它，也不会被误判成自动生成
            'manual': True,
        }
        merged += 1

    print(f'合格：{merged} / {len(files)}')
    for kp_id, problems in failed:
        print(f'  ✗ {kp_id}')
        for p in problems:
            print(f'      {p}')

    if args.check:
        print('（--check，未写入）')
        return 0 if not failed else 1

    if failed:
        print("存在不合格讲义，未改动打包内容")
        return 1
    KP_CONTENT.write_text(
        json.dumps(content, ensure_ascii=False, indent=2) + '\n', encoding='utf-8'
    )
    print(f'已写入 {KP_CONTENT}')
    return 0 if not failed else 1


if __name__ == '__main__':
    raise SystemExit(main())
