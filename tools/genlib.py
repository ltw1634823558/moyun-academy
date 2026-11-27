#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P28 内容扩量共享库：KP / 卡片构造与内容包写出。

- 卡片 JSON 格式与既有内容包完全一致（schema_version=1，CardDto 字段）
- C1 单选：4 选项恰好 1 正确；C2 多选：4 选项 ≥2 正确；C3 判断：正确/错误 2 选项
- C4 填空 / C7 代码填空 / C8 代码输出：参考答案写在 answer（/ 或 、 分隔多个可接受写法），
  **归一化后不得为空**（纯符号答案会被判分器永远判错，见 ContentLibraryGateTest）
- 每个 KP 带 source_ref（http 开头）；包内 prerequisites 构成 DAG（不得引用包外 KP）

用法：from genlib import *（脚本放 tools/ 下时 sys.path 已含本目录）
"""
import json
import os

T, F = "T", "F"

_TYPES = {
    "C1": "C1", "C2": "C2", "C3": "C3", "C4": "C4",
    "C7": "C7", "C8": "C8", "C9": "C9", "C10": "C10",
}


def _opts(texts):
    return [{"id": chr(ord("A") + i), "text": t} for i, t in enumerate(texts)]


def c1(question, correct_letter, texts, explanation, diff=3):
    """单选：correct_letter 为 A-D，texts 为 4 个选项文本。"""
    assert len(texts) == 4, question
    letter = correct_letter.upper()
    return {
        "type": "C1", "question": question,
        "answer": texts[ord(letter) - ord("A")],
        "explanation": explanation, "difficulty": diff,
        "extra": {"options": _opts(texts), "correct_ids": [letter]},
    }


def c2(question, correct_letters, texts, explanation, diff=3):
    """多选：correct_letters 为正确项字母列表（≥2 个）。"""
    assert len(texts) == 4 and len(correct_letters) >= 2, question
    letters = [x.upper() for x in correct_letters]
    correct_texts = [texts[ord(x) - ord("A")] for x in letters]
    return {
        "type": "C2", "question": question,
        "answer": "、".join(correct_texts),
        "explanation": explanation, "difficulty": diff,
        "extra": {"options": _opts(texts), "correct_ids": letters},
    }


def c3(question, truth, explanation, diff=2):
    """判断：truth 为 T（陈述正确）/ F（陈述错误）。"""
    assert truth in (T, F), question
    return {
        "type": "C3", "question": question,
        "answer": "正确" if truth == T else "错误",
        "explanation": explanation, "difficulty": diff,
        "extra": {"options": _opts(["正确", "错误"]),
                  "correct_ids": ["A" if truth == T else "B"]},
    }


def c4(question, answer, explanation, diff=3):
    """填空：answer 为参考答案（多个可接受写法用 / 分隔）。"""
    assert answer.strip(), question
    return {
        "type": "C4", "question": question, "answer": answer,
        "explanation": explanation, "difficulty": diff,
        "extra": {"options": [], "correct_ids": []},
    }


def c7(question, answer, explanation, diff=3):
    """代码填空（文本比对，同 C4 判分路径）。"""
    card = c4(question, answer, explanation, diff)
    card["type"] = "C7"
    return card


def c8(question, answer, explanation, diff=3):
    """代码输出预测（文本比对，同 C4 判分路径）。"""
    card = c4(question, answer, explanation, diff)
    card["type"] = "C8"
    return card


def c9(question, answer, explanation, diff=4):
    """情景简答（AI 判定 / 自评降级，文本比对兜底）。"""
    card = c4(question, answer, explanation, diff)
    card["type"] = "C9"
    return card


def kp(kp_id, title, statement, prereqs, cards, level=3, diff=3, source=None, sort=0):
    """知识点：title ≤ 28 字；prereqs 仅限同包 KP；cards 至少 2 张（P27 闸门）。"""
    assert len(cards) >= 2, kp_id
    return {
        "kp_id": kp_id,
        "domain_path": _domain_path(kp_id),
        "title": title[:28],
        "statement": statement,
        "target_level": level,
        "difficulty": diff,
        "prerequisites": list(prereqs),
        "source_ref": source or "https://en.wikipedia.org/wiki/Computer_science",
        "sort_order": sort,
        "cards": cards,
    }


_DOMAIN_NAMES = {
    "D1": "D1 编程语言与语法",
    "D2": "D2 数据结构与算法",
    "D3": "D3 计算机基础",
    "D4": "D4 前端开发",
    "D5": "D5 后端与架构",
    "D6": "D6 人工智能",
    "D7": "D7 工程化与工具链",
    "D8": "D8 安全与合规",
}


def _domain_path(kp_id):
    return _DOMAIN_NAMES.get(kp_id[:2], "D3 计算机基础")


def write_pkg(package_id, out_name, kps):
    """写出内容包 JSON（幂等重跑直接覆盖）。"""
    pkg = {"schema_version": 1, "package_id": package_id, "knowledge_points": kps}
    p = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..",
                                      "app", "src", "main", "assets", "content", out_name))
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    cards = sum(len(k["cards"]) for k in kps)
    print("wrote %-28s %d KP / %d cards" % (out_name, len(kps), cards))
