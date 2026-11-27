"""内容扩量生成器：为五个薄弱领域各补 2 章 / 每章 24 KP / 每 KP 2 卡。

设计约束（与既有内容包一致，确保能过 ContentValidator）：
  - schema_version = 1，package_id 唯一，kp_id 全局唯一；
  - 每 KP 至少 2 张卡（检定闸门要求），题型以 C1/C3/C2 为主，个别 C7；
  - prerequisites 只引用同包内已出现的 KP（DAG 包内自洽，校验器拒绝跨包前置）；
  - domain_path 格式 "D{n} 领域名"（与既有包一致，App 侧用 take(2) 取领域码）；
  - answer 与 extra.correct_ids 口径一致：C1 单选取一个 id，C2 多选取多个，C3 判断取 A/B。
"""
import json
import os

CONTENT_DIR = 'app/src/main/assets/content'

# 每题：(标题, 能力目标, 题目, [选项文本], [正确选项序号], 解析)
# 选项序号从 0 开始；C1 单选一个，C2 多选多个。


def c1(q, opts, ans, exp):
    return {'type': 'C1', 'question': q, 'options': opts, 'answers': ans, 'explanation': exp}


def c2(q, opts, ans, exp):
    return {'type': 'C2', 'question': q, 'options': opts, 'answers': ans, 'explanation': exp}


def c3(q, ans_true, exp):
    return {'type': 'C3', 'question': q, 'options': ['正确', '错误'],
            'answers': [0] if ans_true else [1], 'explanation': exp}


def build_package(package_id, domain_path, chapters):
    """chapters: [(章号, [ (标题, 目标, 难度, [card...]) ... ]), ...]"""
    kps = []
    order = 1000
    for chapter_no, items in chapters:
        prev_ids = []
        for idx, (title, statement, diff, cards) in enumerate(items, start=1):
            # 四段式 kp_id（D1.4.1.001）：与既有内容包一致，
            # 且图谱/统计按前两段取章号（D1.4）才能正确聚章
            kp_id = f'{domain_path[:2]}.{chapter_no}.{idx:03d}.001'
            kps.append({
                'kp_id': kp_id,
                'domain_path': domain_path,
                'title': title,
                'statement': statement,
                'target_level': min(5, max(1, diff)),
                'difficulty': diff,
                # 同章内串成线性前置链，章内第 1 个无前置（章间不跨章引用，保持 DAG 简单可解）
                'prerequisites': [prev_ids[-1]] if prev_ids else [],
                'source_ref': f'https://developer.mozilla.org/',
                'sort_order': order,
                'cards': [_card_json(c) for c in cards],
            })
            prev_ids.append(kp_id)
            order += 10
    return {
        'schema_version': 1,
        'package_id': package_id,
        'knowledge_points': kps,
    }


def _card_json(card):
    """把内部结构转成内容包字段（answer 存正确选项文本首项，extra 存 options/correct_ids）。"""
    opts = card['options']
    ans_idx = card['answers']
    ids = [chr(ord('A') + i) for i in ans_idx]
    # answer 字段：既有包用「正确选项文本」，单选取首项；多选用「、」连接
    answer = opts[ans_idx[0]] if len(ans_idx) == 1 else '、'.join(opts[i] for i in ans_idx)
    return {
        'type': card['type'],
        'question': card['question'],
        'answer': answer,
        'explanation': card['explanation'],
        'difficulty': card.get('difficulty', 2),
        'extra': {
            'options': [{'id': chr(ord('A') + i), 'text': t} for i, t in enumerate(opts)],
            'correct_ids': ids,
        },
    }


def write(pkg, filename):
    path = os.path.join(CONTENT_DIR, filename)
    with open(path, 'w', encoding='utf-8') as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write('\n')
    n_kp = len(pkg['knowledge_points'])
    n_card = sum(len(k['cards']) for k in pkg['knowledge_points'])
    print(f'{filename}: {n_kp} KP / {n_card} 卡')
    return path
