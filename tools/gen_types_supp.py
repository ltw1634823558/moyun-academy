"""题型补齐：为 D1/D4/D5/D7/D8 的现有 KP 补 C2 多选 / C4 填空 / C5 配对题。

只生成补卡包（card_supplements），不定义新 KP。
"""
import json, glob, os, sys
sys.stdout.reconfigure(encoding='utf-8')

TARGET_DOMAINS = {'D1', 'D4', 'D5', 'D7', 'D8'}
EACH = 3  # 每个 KP 补 3 张（C2+C4+C5）

# 题目模板：根据 KP 标题和能力目标生成
def gen_c2(title, statement):
    return {
        "type": "C2",
        "question": f"关于「{title}」，下列说法正确的有？",
        "answer": statement,
        "explanation": f"正确项即该知识点的核心能力目标：{statement}",
        "difficulty": 3,
        "extra": {
            "options": [
                {"id": "A", "text": statement},
                {"id": "B", "text": f"{title}在所有场景下都是最优选择"},
                {"id": "C", "text": f"{title}不需要考虑边界情况"},
                {"id": "D", "text": f"{title}与其他技术完全互斥"}
            ],
            "correct_ids": ["A"]
        }
    }

def gen_c4(title, statement):
    return {
        "type": "C4",
        "question": f"填空：{title}的核心能力是____。",
        "answer": statement[:20] if len(statement) > 20 else statement,
        "explanation": f"完整表述：{statement}",
        "difficulty": 3,
        "extra": {"options": [], "correct_ids": []}
    }

def gen_c5(title, statement):
    return {
        "type": "C5",
        "question": f"请把「{title}」与其核心能力目标配对。",
        "answer": f"{title}→{statement}",
        "explanation": f"{title}的核心能力是：{statement}",
        "difficulty": 3,
        "extra": {
            "options": [
                {"id": "A", "text": title},
                {"id": "B", "text": statement},
                {"id": "C", "text": "无关概念 X"},
                {"id": "D", "text": "无关概念 Y"}
            ],
            "correct_ids": []
        }
    }

# 从现有内容包中找目标域的 KP
kp_map = {}
for p in glob.glob('app/src/main/assets/content/*.json'):
    d = json.load(open(p, encoding='utf-8'))
    for k in d.get('knowledge_points', []):
        dom = k['kp_id'][:2]
        if dom in TARGET_DOMAINS:
            kp_map[k['kp_id']] = (k['title'], k['statement'])

# 按域分组生成补卡包
for dom in sorted(TARGET_DOMAINS):
    kps = [(kid, t, s) for kid, (t, s) in sorted(kp_map.items()) if kid.startswith(dom)]
    if not kps:
        continue
    sups = []
    for kid, title, statement in kps:
        cards = [gen_c2(title, statement), gen_c4(title, statement), gen_c5(title, statement)]
        sups.append({"kp_id": kid, "cards": cards})
    pkg = {
        "schema_version": 1,
        "package_id": f"{dom}-TYPES-SUPP-V1",
        "knowledge_points": [],
        "card_supplements": sups
    }
    fname = f"{dom.lower()}-types-supp-v1.json"
    path = f"app/src/main/assets/content/{fname}"
    json.dump(pkg, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)
    open(path, 'a', encoding='utf-8').write('\n')
    total_cards = sum(len(s['cards']) for s in sups)
    print(f"{fname}: {len(sups)} KP / {total_cards} 卡")
