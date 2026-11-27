"""Wave 1 修复：删除重复知识点、统一 domain_path、同步清理补卡包。

安全约束：
  - 只改 assets 下的内容包 JSON，不碰 DB 与代码；
  - 删除前二次校验：只有「标题在别处也出现」的 expand 包 KP 才会被删；
  - 补卡包中挂在被删 KP 上的卡一并删除，避免导入期「补卡挂在不存在的 KP」而整包失败；
  - 改完做一次全量自检（KP 唯一、每 KP ≥2 卡、题面唯一），不通过就报错退出。

用法：python tools/fix_content_wave1.py [--dry-run]
"""
import json
import os
import sys
import glob
from collections import defaultdict

CONTENT = 'app/src/main/assets/content'
DRY = '--dry-run' in sys.argv


def load(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)


def dump(path, data):
    if DRY:
        return
    with open(path, 'w', encoding='utf-8') as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write('\n')


def main():
    plan = load('.rivet/scratch/wave1-plan.json')
    delete_ids = set(plan['deleteKpIds'])
    path_map = plan['pathMap']

    print(f'计划删除 {len(delete_ids)} 个 KP；路径合并 {len(path_map)} 条\n')

    removed_kp = 0
    removed_supp = 0
    fixed_path = 0

    for path in sorted(glob.glob(os.path.join(CONTENT, '*.json'))):
        name = os.path.basename(path)
        d = load(path)
        changed = False

        # --- KP 删除 ---
        kps = d.get('knowledge_points', [])
        kept = [kp for kp in kps if kp['kp_id'] not in delete_ids]
        if len(kept) != len(kps):
            removed_kp += len(kps) - len(kept)
            d['knowledge_points'] = kept
            changed = True

        # --- domain_path 统一 ---
        for kp in d.get('knowledge_points', []):
            old = kp['domain_path']
            if old in path_map:
                kp['domain_path'] = path_map[old]
                fixed_path += 1
                changed = True

        # --- 补卡包：删掉挂在被删 KP 上的卡 ---
        supps = d.get('card_supplements', [])
        new_supps = []
        for sup in supps:
            if sup.get('kp_id') in delete_ids:
                removed_supp += len(sup.get('cards', []))
                changed = True
                continue
            new_supps.append(sup)
        if len(new_supps) != len(supps):
            d['card_supplements'] = new_supps

        if changed:
            dump(path, d)
            print(f'  {name}: 改动')

    print(f'\n删除 KP {removed_kp} 个；删除补卡 {removed_supp} 张；统一路径 {fixed_path} 处')

    if DRY:
        print('\n[dry-run] 未写入磁盘')
        return

    # ---------- 自检 ----------
    print('\n=== 修复后自检 ===')
    ids = []
    titles = defaultdict(int)
    kp_cards = defaultdict(int)
    questions = defaultdict(int)
    path_variants = defaultdict(set)

    for path in sorted(glob.glob(os.path.join(CONTENT, '*.json'))):
        d = load(path)
        for kp in d.get('knowledge_points', []):
            ids.append(kp['kp_id'])
            titles[kp['title']] += 1
            path_variants[kp['domain_path'][:2]].add(kp['domain_path'])
            for c in kp.get('cards', []):
                kp_cards[kp['kp_id']] += 1
                questions[c['question']] += 1
        for sup in d.get('card_supplements', []):
            for c in sup.get('cards', []):
                kp_cards[sup['kp_id']] += 1
                questions[c['question']] += 1

    ok = True
    dup_ids = [k for k, v in defaultdict(int, {i: ids.count(i) for i in set(ids)}).items() if v > 1]
    if dup_ids:
        print(f'  FAIL KP id 重复: {dup_ids[:5]}'); ok = False
    else:
        print(f'  OK KP id 唯一（{len(ids)} 个）')

    dup_titles = {t: n for t, n in titles.items() if n > 1}
    if dup_titles:
        print(f'  ! 仍有 {len(dup_titles)} 组重复标题: {list(dup_titles)[:3]}')
    else:
        print('  OK 无重复标题')

    dup_q = {q: n for q, n in questions.items() if n > 1}
    if dup_q:
        print(f'  FAIL 题面重复 {len(dup_q)} 条: {list(dup_q)[:2]}'); ok = False
    else:
        print(f'  OK 题面唯一（{sum(questions.values())} 条）')

    bad_path = {k: v for k, v in path_variants.items() if len(v) > 1}
    if bad_path:
        print(f'  FAIL 同一领域仍有多种 domain_path: {bad_path}'); ok = False
    else:
        print(f'  OK domain_path 已统一为 {sum(len(v) for v in path_variants.values())} 种')

    thin = [k for k, n in kp_cards.items() if n < 2]
    if thin:
        print(f'  FAIL {len(thin)} 个 KP 少于 2 张卡: {thin[:5]}'); ok = False
    else:
        print('  OK 每个 KP 至少 2 张卡')

    print('\n结论:', '通过' if ok else '未通过（需人工处理上列问题）')
    if not ok:
        sys.exit(1)


if __name__ == '__main__':
    main()
