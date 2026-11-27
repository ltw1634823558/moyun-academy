#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P43 检定 3 题局：为全部 1006 个 KP 生成第三张卡（8 个领域补卡包）。

设计口径（与 P27 补卡管线一致，schema_version=1）：
  - 补卡包只挂既有 KP（card_supplements），不定义 KP 元数据、不碰 KP 行
  - 每个_KP 恰好 +1 张卡 → 全库每 KP 3 张已发布卡 → 检定 3 题局（ExamPlanner.limit=3）

第三卡语义设计（statement 是「能力目标句」而非事实句，P43 盘点结论）：
  - C1 目标辨析：以下哪项是「X」的能力目标？（正确项=本 KP statement，
    干扰项=同章节其他 KP 的 statement——同章概念天然易混，辨析即复习）
  - C3-T：「X」的能力目标是「<本 KP statement>」。→ 正确
  - C3-F：「X」的能力目标是「<同章他 KP statement>」。→ 错误
    （把他人目标张冠李戴到 X 上，解析给出 X 的真实目标）
  - 题型优先补该 KP 缺的类型（与原卡错开，沿用 P27 原则）；其余按确定性哈希轮转
  - 题面全库唯一（脚本内断言）；解释非空且给出真实目标的对照

用法：python tools/gen_supp3.py
"""
import json
import os
import random
import glob
import re
import collections

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets", "content")
random.seed(43)

TF = ("正确", "错误")

def tf_options(correct):
    return {
        "options": [{"id": "A", "text": TF[0]}, {"id": "B", "text": TF[1]}],
        "correct_ids": ["A" if correct else "B"],
    }

def c1_options(correct_text, distract):
    opts = [correct_text] + distract
    order = list(range(4))
    random.shuffle(order)
    letters = ["A", "B", "C", "D"]
    options = [{"id": letters[i], "text": opts[order[i]]} for i in range(4)]
    correct_ids = [letters[order.index(0)]]
    return {"options": options, "correct_ids": correct_ids}

def main():
    # 1) 读全部定义包：KP 元数据 + KP 自带卡题型 + 全库既有题面
    kps = {}
    existing_types = collections.defaultdict(set)
    questions = set()
    supp_types = collections.defaultdict(set)
    for path in sorted(glob.glob(os.path.join(ASSETS, "*.json"))):
        if "-supp3-" in os.path.basename(path):
            continue  # 跳过自身历史输出，避免二次生成时把旧输出当既有库
        j = json.load(open(path, encoding="utf-8"))
        is_supp = bool(j.get("card_supplements"))
        if not is_supp:
            for kp in j["knowledge_points"]:
                kps[kp["kp_id"]] = kp
                for c in kp.get("cards", []):
                    existing_types[kp["kp_id"]].add(c["type"])
                    questions.add(c["question"])
        else:
            for s in j["card_supplements"]:
                for c in s["cards"]:
                    supp_types[s["kp_id"]].add(c["type"])
                    questions.add(c["question"])

    title_count = collections.Counter(kp["title"] for kp in kps.values())

    # 2) 分组索引：章(D1.1.1) → 段(D1.1) → 领域(D1)
    by_ch, by_sub, by_dom = collections.defaultdict(list), collections.defaultdict(list), collections.defaultdict(list)
    for kid, kp in kps.items():
        parts = kid.split(".")
        by_ch[".".join(parts[:3])].append(kid)
        by_sub[".".join(parts[:2])].append(kid)
        by_dom[parts[0]].append(kid)

    def pick_siblings(kid, need, exclude_prefix):
        """候选兄弟 statement：章 > 段 > 领域逐级回退。
        约束：与本题 statement 前 8 字不同；三者 statement 互不相同（选项文本不得重复）。"""
        own = kps[kid]["statement"]
        for pool in (by_ch[".".join(kid.split(".")[:3])],
                     by_sub[".".join(kid.split(".")[:2])],
                     by_dom[kid.split(".")[0]]):
            cands, seen_stmt = [], {own}
            for other in sorted(pool):
                if other == kid:
                    continue
                st = kps[other]["statement"]
                if st[:8] == own[:8] or st[:len(exclude_prefix)] == exclude_prefix or st in seen_stmt:
                    continue
                seen_stmt.add(st)
                cands.append(other)
            if len(cands) >= need:
                return random.sample(cands, need)
        return None

    packs = collections.defaultdict(list)
    stats = collections.Counter()
    generated = set()

    for kid in sorted(kps):
        kp = kps[kid]
        title, stmt, diff = kp["title"], kp["statement"], kp["difficulty"]
        have = existing_types[kid] | supp_types[kid]
        title_unique = title_count[title] == 1
        sibs = pick_siblings(kid, 3, exclude_prefix=stmt[:4])
        h = int(re.sub(r"\D", "", kid) or 0)

        card = None
        # 题型优先补缺（P27 原则），同既有双型齐备时按哈希轮转（约 1/3 C1）
        if ("C1" not in have or h % 3 == 0) and title_unique and sibs:
            q = "以下哪项是「%s」的能力目标？" % title
            if q not in questions and q not in generated and len(sibs) >= 3:
                s1, s2, s3 = (kps[s]["statement"] for s in sibs)
                card = {
                    "type": "C1", "question": q, "answer": None,
                    "explanation": "「%s」的能力目标：「%s」。其余选项分别对应「%s」「%s」「%s」的目标。" % (
                        title, stmt, kps[sibs[0]]["title"], kps[sibs[1]]["title"], kps[sibs[2]]["title"]),
                    "difficulty": diff,
                    "extra": c1_options(stmt, [s1, s2, s3]),
                }
                card["answer"] = card["extra"]["correct_ids"][0]
                stats["C1"] += 1
        if card is None:
            # T/F 由独立哈希位决定（与 C1 分支正交），约 50/50
            use_t = (h // 7) % 2 == 0
            if use_t:
                q = "「%s」的能力目标是「%s」。" % (title, stmt)
                if q in questions or q in generated:
                    use_t = False
            if not use_t:
                sib = sibs[0]
                q = "「%s」的能力目标是「%s」。" % (title, kps[sib]["statement"])
                card = {
                    "type": "C3", "question": q, "answer": TF[1],
                    "explanation": "该描述是「%s」的目标。「%s」要求的是：%s。" % (
                        kps[sib]["title"], title, stmt),
                    "difficulty": diff, "extra": tf_options(correct=False),
                }
                stats["C3-F"] += 1
            else:
                card = {
                    "type": "C3", "question": q, "answer": TF[0],
                    "explanation": "「%s」（%s）定义的掌握标准即此句，与知识点解析一致。" % (title, kid),
                    "difficulty": diff, "extra": tf_options(correct=True),
                }
                stats["C3-T"] += 1

        assert card["question"] not in questions, "题面冲突: " + card["question"]
        assert card["question"] not in generated, "生成重复: " + card["question"]
        generated.add(card["question"])
        packs[kid.split(".")[0]].append({"kp_id": kid, "cards": [card]})

    # 3) 写 8 个领域补卡包
    total = 0
    for d in "12345678":
        dom = "D%s" % d
        items = packs[dom]
        pack = {
            "schema_version": 1,
            "package_id": "%s-supp3-v1" % dom.lower(),
            "knowledge_points": [],
            "card_supplements": items,
        }
        out = os.path.join(ASSETS, "%s-supp3-v1.json" % dom.lower())
        json.dump(pack, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        total += len(items)
        print("%s-supp3-v1: %d cards" % (dom, len(items)))
    print("total:", total, "| types:", dict(stats))
    assert total == len(kps), "每 KP 一张，应等于 KP 总数"

if __name__ == "__main__":
    main()
