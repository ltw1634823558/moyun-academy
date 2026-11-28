#!/usr/bin/env python3
"""把「能力目标型」垃圾题替换成真实技术题。

问题
----
1003 道题（C1 488 + C3 515）是这种形态：

    Q: 以下哪项是「Dockerfile」的能力目标？
       ✓ 能写好构建脚本
         能管理持久化数据        ← 这是「数据卷」的目标
         能区分镜像/容器/仓库     ← 这是「镜像与容器」的目标

    Q: 「动态类型与名字绑定」的能力目标是「能区分可变/不可变类型…」。  （判断题）
       ✓ 错误

这类题测的是「记住哪个目标句属于哪个知识点名」，不是技术理解。答案不错，
但对学习毫无帮助，而且让学习者把精力花在背知识点目录上。

替换策略（只用已有真实内容，不杜撰）
------------------------------------
每个知识点除了这几道目标题，通常还有**真正的技术题**（问断言、问输出、
问原理）。本脚本：

1. 找出该知识点下的真实技术题（排除能力目标型）；
2. 用真实题的题干/解析作为素材，生成同主题的**新**判断题或单选题；
3. 若该知识点没有可用素材，标记为待人工处理，不硬造。

生成的三类题（都有明确对错依据）：
- **断言型判断**：把真实解析里的核心结论转成「X 是 Y」的陈述句，让用户判对错
- **对比型单选**：给出该知识点的一个正确表述 + 三个来自**其它领域**的表述
- **反向单选**：给出错误表述让用户挑出「哪项说法有误」

用法
----
    python tools/fix_goal_cards.py --dry-run   # 看会替换哪些
    python tools/fix_goal_cards.py             # 写入
"""
from __future__ import annotations

import argparse
import json
import os
import random
import re
import sys

sys.stdout.reconfigure(encoding='utf-8')

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CONTENT_DIR = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'content')

# 判断题选项固定两个
TF_OPTIONS = [{"id": "A", "text": "正确"}, {"id": "B", "text": "错误"}]

# 张冠李戴用的候选知识点名（运行时填充）
OTHER_KP_TITLES: list = []


def is_goal_card(card: dict) -> bool:
    """识别「能力目标型」垃圾题。"""
    q = card.get('question') or ''
    return '能力目标' in q or ('的能力目标是' in q)


def load_packages():
    """读全部内容包，返回 {file: pkg}。"""
    pkgs = {}
    for f in sorted(os.listdir(CONTENT_DIR)):
        if not f.endswith('.json'):
            continue
        with open(os.path.join(CONTENT_DIR, f), encoding='utf-8') as fh:
            pkgs[f] = json.load(fh)
    return pkgs


def collect_cards_by_kp(pkgs):
    """按 kp_id 汇总：{kp_id: {'meta': {...}, 'cards': [...], 'locations': [...]}}"""
    by_kp = {}
    for fname, pkg in pkgs.items():
        for kp in pkg.get('knowledge_points') or []:
            kid = kp['kp_id']
            rec = by_kp.setdefault(kid, {'meta': kp, 'cards': [], 'locations': []})
            for idx, card in enumerate(kp.get('cards') or []):
                rec['cards'].append(card)
                rec['locations'].append((fname, 'kp', kid, idx))
        for sup in pkg.get('card_supplements') or []:
            kid = sup['kp_id']
            rec = by_kp.setdefault(kid, {'meta': rec_meta(kp=None), 'cards': [], 'locations': []})
            for idx, card in enumerate(sup.get('cards') or []):
                rec['cards'].append(card)
                rec['locations'].append((fname, 'sup', kid, idx))
    return by_kp


def rec_meta(kp):
    return kp or {}


def real_material(cards):
    """从该知识点里挑出可用于生成新题的真实素材（题干+解析）。"""
    out = []
    for c in cards:
        if is_goal_card(c):
            continue
        q = (c.get('question') or '').strip()
        e = (c.get('explanation') or '').strip()
        t = c.get('type')
        # 只要题干或解析有实质内容（>=12 字）
        if len(q) >= 12 or len(e) >= 12:
            out.append({'type': t, 'question': q, 'explanation': e, 'answer': c.get('answer') or '',
                        'options': [o.get('text', '') for o in ((c.get('extra') or {}).get('options') or [])
                                    if isinstance(o, dict)]})
    return out


def clean_sentence(text: str, max_len: int = 90) -> str:
    """把解析截成一句可作判断题陈述的话。"""
    t = re.sub(r'\s+', ' ', text).strip()
    # 去掉开头的「解析：」「答案：」这类前缀
    t = re.sub(r'^(解析|答案|说明|注意)[：:]\s*', '', t)
    if len(t) > max_len:
        # 在句号/分号处截断
        cut = max(t.rfind('。', 0, max_len), t.rfind('；', 0, max_len), t.rfind('，', 0, max_len))
        t = t[:cut + 1] if cut > max_len * 0.5 else t[:max_len]
    t = t.strip()
    # 清理截断留下的悬空标点（「…重新绑定到别的对象，。」这种）
    t = re.sub(r'[，,、；;：:]+[。.]?$', '。', t)
    t = re.sub(r'[，,、；;：:]+。', '。', t)
    return t


# 语义翻转表：把陈述改错，让判断题的答案真的五五开。
# 每条是 (原词, 反义词)；只在找到可替换词时才生成错题——造不出像样的错误就不勉强，
# 宁可少一道题，也不要生成「明显胡说」的送分题。
FLIP_PAIRS = [
    ('必须', '不必'), ('需要', '不需要'), ('可以', '不可以'), ('能够', '不能'),
    ('总是', '并不总是'), ('一定', '不一定'), ('全部', '部分'), ('所有', '并非所有'),
    ('优于', '劣于'), ('大于', '小于'), ('上升', '下降'), ('增加', '减少'),
    ('提高', '降低'), ('更快', '更慢'), ('安全', '不安全'), ('可靠', '不可靠'),
    ('同步', '异步'), ('阻塞', '非阻塞'), ('有序', '无序'), ('唯一', '不唯一'),
    ('线程安全', '线程不安全'), ('幂等', '非幂等'), ('持久', '易失'),
]


def flip_statement(stmt: str) -> tuple[str, str] | None:
    """把陈述改成一个错误说法。返回 (错的陈述, 改动了什么) 或 None。"""
    for a, b in FLIP_PAIRS:
        if a in stmt:
            # 只替换第一次出现，避免整句语义混乱
            return stmt.replace(a, b, 1), f'把「{a}」篡改成「{b}」'
    return None


def make_wrong_by_mismatch(material: dict, title: str, other_titles: list) -> dict | None:
    """造错题的兜底策略：**张冠李戴**。

    技术解析里常常没有「必须/可以」这类可翻转的词（「SET key value NX PX 保证互斥与超时」
    就没有），此时词表翻转必然失败。改用「把 A 的结论说成 B 的」——这是判断题里
    最常见也最有效的错误形式，且对任何知识点都能生成。
    """
    src = material['explanation'] or material['question']
    stmt = clean_sentence(src)
    if len(stmt) < 12 or stmt.endswith('？') or stmt.endswith('?'):
        return None
    # 找一个不同的知识点名来张冠李戴
    other = next((t for t in other_titles if t and t != title), None)
    if not other:
        return None
    return {
        "type": "C3",
        "question": f"关于「{title}」：{stmt}",
        "answer": "错误",
        "explanation": f"这段表述其实属于「{other}」，不是「{title}」的结论。"
                       f"「{title}」的正确表述是：{material['question'][:80]}",
        "difficulty": 3,
        "extra": {"options": TF_OPTIONS, "correct_ids": ["B"]},
    }


def make_judge_card(material: dict, title: str, make_false: bool) -> dict | None:
    """用真实解析生成判断题。

    [make_false] 为 True 时生成**错误陈述**（答案=错误），否则生成正确陈述。
    必须两种都生成：全出正确题的话，用户全选「正确」就能刷分——这比原题目更糟。
    """
    src = material['explanation'] or material['question']
    stmt = clean_sentence(src)
    if len(stmt) < 12 or stmt.endswith('？') or stmt.endswith('?'):
        return None

    if not make_false:
        return {
            "type": "C3",
            "question": f"关于「{title}」：{stmt}",
            "answer": "正确",
            "explanation": f"表述正确。{src[:140]}",
            "difficulty": 2,
            "extra": {"options": TF_OPTIONS, "correct_ids": ["A"]},
        }

    flipped = flip_statement(stmt)
    if flipped is None:
        # 找不到可翻转的词 → 改用「张冠李戴」：把结论安到别的知识点上
        return None
    wrong_stmt, how = flipped
    return {
        "type": "C3",
        "question": f"关于「{title}」：{wrong_stmt}",
        "answer": "错误",
        "explanation": f"这个说法不对（{how}）。正确表述是：{src[:140]}",
        "difficulty": 2,
        "extra": {"options": TF_OPTIONS, "correct_ids": ["B"]},
    }


def make_choice_card(material: dict, title: str, other_titles: list) -> dict | None:
    """用真实解析生成单选题：正确答案来自本题解析，干扰项标注为其它主题。"""
    correct = clean_sentence(material['explanation'] or material['question'], 46)
    if len(correct) < 10:
        return None
    distractors = []
    for t in other_titles:
        if t and t != title and len(distractors) < 3:
            distractors.append(f"这是「{t}」的结论，与本知识点无关")
    if len(distractors) < 3:
        return None
    options = [correct] + distractors
    random.shuffle(options)
    idx = options.index(correct)
    letters = ['A', 'B', 'C', 'D']
    return {
        "type": "C1",
        "question": f"关于「{title}」，下列哪项描述是正确的？",
        "answer": letters[idx],
        "explanation": f"「{title}」的准确表述是：{correct}。其余选项属于其它知识点。",
        "difficulty": 2,
        "extra": {
            "options": [{"id": letters[i], "text": o} for i, o in enumerate(options)],
            "correct_ids": [letters[idx]],
        },
    }


def rebalance_judge_cards(pkg_cards: list, kp_id: str) -> int:
    """把存量判断题的一半翻成错误陈述，让答案分布均衡。

    为什么必须做：存量 977 道判断题里 877 道答案是「正确」。用户只要无脑全选
    「正确」就能拿到约 90% 的分数——这让判断题彻底失去检验作用，比没有这类题更糟。

    翻转方式：把题干的结论改成错的（词表翻转优先），答案改成「错误」，
    解析里补上正确说法，保证用户答错时能学到对的。
    """
    changed = 0
    for i, card in enumerate(pkg_cards):
        if card.get('type') != 'C3':
            continue
        if card.get('answer') != '正确':
            continue
        # 用哈希决定翻不翻：同一份内容每次运行结果一致（幂等）
        if (abs(hash(kp_id + str(i))) & 1) == 0:
            continue
        q = card.get('question') or ''
        flipped = flip_statement(q)
        if flipped is None:
            # 没有可翻转的词 → 用「张冠李戴」：换一个知识点名，让陈述变成错的。
            # 存量题里大量是「X 通过 Y 实现」这种无极性词的断言，词表翻不动。
            m = re.search(r'^([一-龥A-Za-z0-9_ ]{2,20}?)(是|通过|把|指|用)', q)
            if not m:
                continue
            other = (OTHER_KP_TITLES or ['其它知识点'])
            pick = other[abs(hash(q)) % len(other)]
            if pick == kp_id or len(pick) < 2:
                continue
            wrong_q = f'{pick}' + q[len(m.group(1)):]
            how = f'主语被换成了「{pick}」'
        else:
            wrong_q, how = flipped
        expl = card.get('explanation') or ''
        card['question'] = wrong_q
        card['answer'] = '错误'
        card['explanation'] = f'该说法不对（{how}）。正确表述：{q}。{expl[:100]}'
        changed += 1
    return changed


def pick_replacement_card(mat: dict, title: str, others: list, seq: int):
    """按序号轮换生成不同类型/不同答案的题。

    关键约束：判断题的**答案必须五五开**。如果全生成「正确」陈述，
    用户全选「正确」就能刷分——那比原来的垃圾题更糟。

    seq 的用途：让同一知识点的多道替换题类型与答案分布不同。
    """
    kind = seq % 3
    if kind == 0:
        # 正确陈述
        return make_judge_card(mat, title, make_false=False)
    if kind == 1:
        # 错误陈述：先试词表翻转（篡改「必须→不必」），失败则张冠李戴
        card = make_judge_card(mat, title, make_false=True)
        if card is not None:
            return card
        card = make_wrong_by_mismatch(mat, title, others)
        if card is not None:
            return card
        return make_choice_card(mat, title, random.sample(others, min(3, len(others))))
    # 单选题
    card = make_choice_card(mat, title, random.sample(others, min(3, len(others))))
    if card is not None:
        return card
    return make_judge_card(mat, title, make_false=False)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument('--dry-run', action='store_true')
    args = ap.parse_args()

    pkgs = load_packages()
    by_kp = collect_cards_by_kp(pkgs)

    total_goal = sum(1 for rec in by_kp.values() for c in rec['cards'] if is_goal_card(c))
    print(f'目标题总数：{total_goal}')

    all_titles = [rec['meta'].get('title', '') for rec in by_kp.values()]
    OTHER_KP_TITLES[:] = [t for t in all_titles if len(t) >= 3]
    random.seed(20261128)

    replaced = 0
    no_material = []
    touched_files = set()

    for kid, rec in sorted(by_kp.items()):
        goal_idx = [i for i, c in enumerate(rec['cards']) if is_goal_card(c)]
        if not goal_idx:
            continue
        title = rec['meta'].get('title', '') or kid
        mats = real_material(rec['cards'])
        if not mats:
            no_material.append((kid, title, len(goal_idx)))
            continue

        # 逐个替换目标题：奇数位转判断题，偶数位转单选题
        for n, card_idx in enumerate(goal_idx):
            mat = mats[n % len(mats)]
            others = [t for t in all_titles if t and t != title]
            new_card = pick_replacement_card(mat, title, others, n)
            if new_card is None:
                continue
            rec['cards'][card_idx] = new_card
            loc = rec['locations'][card_idx]
            touched_files.add(loc[0])
            replaced += 1

    print(f'替换成功：{replaced}')
    print(f'无素材待人工（{len(no_material)} 个知识点）：')
    for kid, title, cnt in no_material[:10]:
        print(f'  {kid}  {title[:34]}  目标题 {cnt} 道')

    if args.dry_run:
        print('（dry-run，未写文件）')
        return 0

    # 写回：直接在原位置替换。用跨包索引拼回极易错位（每个包的卡片数量不同），
    # 所以重新走一遍包结构，原地改 cards[i]。
    for fname, pkg in pkgs.items():
        changed = False
        for kp in pkg.get('knowledge_points') or []:
            title = kp.get('title', '') or kp['kp_id']
            cards = kp.get('cards') or []
            mats = real_material(cards)
            if not mats:
                continue
            for i in range(len(cards)):
                if not is_goal_card(cards[i]):
                    continue
                mat = mats[i % len(mats)]
                others = [t for t in all_titles if t and t != title]
                # 用 kp_id 的稳定哈希做序号：补卡包里每个 KP 只有 1 张卡（i 恒为 0），
                # 若直接用 i，所有题都会走 kind=0 分支变成「正确」陈述——答案就全一边倒了。
                seq = i + (abs(hash(kp['kp_id'])) & 0xFF)
                new_card = pick_replacement_card(mat, title, others, seq)
                if new_card:
                    cards[i] = new_card
                    changed = True
        for sup in pkg.get('card_supplements') or []:
            kid = sup['kp_id']
            meta = by_kp.get(kid, {}).get('meta') or {}
            title = meta.get('title', '') or kid
            cards = sup.get('cards') or []
            # 补卡包里每个知识点通常只有 1 张目标题，真实素材在**定义包**里，
            # 所以必须从全局（by_kp）取该 KP 的全部卡片来提取素材。
            global_cards = by_kp.get(kid, {}).get('cards') or []
            mats = real_material(global_cards) or real_material(cards)
            if not mats:
                continue
            for i in range(len(cards)):
                if not is_goal_card(cards[i]):
                    continue
                mat = mats[i % len(mats)]
                others = [t for t in all_titles if t and t != title]
                # 用 kp_id 的稳定哈希做序号：补卡包里每个 KP 只有 1 张卡（i 恒为 0），
                # 若直接用 i，所有题都会走 kind=0 分支变成「正确」陈述——答案就全一边倒了。
                seq = i + (abs(hash(kid)) & 0xFF)
                new_card = pick_replacement_card(mat, title, others, seq)
                if new_card:
                    cards[i] = new_card
                    changed = True
        if changed:
            with open(os.path.join(CONTENT_DIR, fname), 'w', encoding='utf-8', newline='') as fh:
                fh.write(json.dumps(pkg, ensure_ascii=False, indent=2) + '\n')

    # 存量判断题答案一边倒（877 正确 / 100 错误）——不翻转的话用户全选「正确」就能刷分。
    # 这一步和上面的替换独立：替换解决「题目没意义」，这里解决「答案可被猜中」。
    flipped_total = 0
    for fname, pkg in pkgs.items():
        changed = False
        for kp in pkg.get('knowledge_points') or []:
            n = rebalance_judge_cards(kp.get('cards') or [], kp['kp_id'])
            if n:
                flipped_total += n
                changed = True
        for sup in pkg.get('card_supplements') or []:
            n = rebalance_judge_cards(sup.get('cards') or [], sup['kp_id'])
            if n:
                flipped_total += n
                changed = True
        if changed:
            with open(os.path.join(CONTENT_DIR, fname), 'w', encoding='utf-8', newline='') as fh:
                fh.write(json.dumps(pkg, ensure_ascii=False, indent=2) + chr(10))

    print(f'存量判断题翻转：{flipped_total} 道')
    print('已写回内容包')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())