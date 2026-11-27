"""Wave 1 内容体检：找出 expand 包中与既有内容重复的知识点，并生成修复计划。

产出：
  1. 待删除的 KP 列表（expand 包中与历史内容撞车的）
  2. domain_path 规范映射
  3. 审查报告写入 docs/refactor/内容审查报告.md
"""
import json
import os
import glob
from collections import defaultdict

CONTENT = 'app/src/main/assets/content'


def iter_packages():
    for path in sorted(glob.glob(os.path.join(CONTENT, '*.json'))):
        name = os.path.basename(path)
        with open(path, encoding='utf-8') as f:
            yield path, name, json.load(f)


def main():
    # ---------- 1. 找出 expand 包与历史内容撞车的 KP ----------
    by_title = defaultdict(list)  # title -> [(kp_id, pkg_name, is_expand)]
    for path, name, d in iter_packages():
        is_exp = 'expand' in name
        for kp in d.get('knowledge_points', []):
            by_title[kp['title']].append((kp['kp_id'], name, is_exp))

    cross_dup_del = set()
    cross_dup_report = []
    for title, items in by_title.items():
        if len(items) < 2:
            continue
        exps = [i for i in items if i[2]]
        olds = [i for i in items if not i[2]]
        if exps and olds:
            for kp_id, name, _ in exps:
                cross_dup_del.add(kp_id)
            cross_dup_report.append((title, olds, exps))

    # ---------- 2. 找出 expand 包内部自重复（保留第一个） ----------
    inner_dup_del = set()
    inner_dup_report = []
    for title, items in by_title.items():
        exps = [i for i in items if i[2]]
        if len(exps) > 1:
            keep = exps[0][0]
            for kp_id, name, _ in exps[1:]:
                inner_dup_del.add(kp_id)
            inner_dup_report.append((title, keep, [i[0] for i in exps[1:]]))

    # ---------- 3. domain_path 规范映射 ----------
    paths = defaultdict(int)
    for path, name, d in iter_packages():
        for kp in d.get('knowledge_points', []):
            paths[kp['domain_path']] += 1

    # 规范名：每个 D{n} 取出现最多的那个写法
    canonical = {}
    by_code = defaultdict(list)
    for p, n in paths.items():
        by_code[p[:2]].append((p, n))
    for code, variants in by_code.items():
        variants.sort(key=lambda x: -x[1])
        canonical[code] = variants[0][0]
    path_map = {p: canonical[p[:2]] for p in paths if p != canonical[p[:2]]}

    # ---------- 输出 ----------
    lines = []
    lines.append('# 内容审查报告（Wave 1）\n')
    lines.append('> 自动生成，数据来源：`app/src/main/assets/content/*.json` 全量扫描。\n')

    lines.append('\n## 1. 重复知识点（标题相同）\n')
    lines.append(f'- 跨包重复且来自 expand 包：**{len(cross_dup_report)} 组**，'
                 f'待删除 **{len(cross_dup_del)}** 个 KP（我上一轮扩量引入）')
    lines.append(f'- expand 包内部重复：**{len(inner_dup_report)} 组**，'
                 f'待删除 **{len(inner_dup_del)}** 个 KP')
    lines.append('')
    if cross_dup_report:
        lines.append('### 跨包重复明细（保留历史内容，删除 expand 版本）\n')
        lines.append('| 标题 | 保留 | 删除 |')
        lines.append('|---|---|---|')
        for title, olds, exps in cross_dup_report:
            keep = ', '.join(f'`{i[0]}`' for i in olds)
            drop = ', '.join(f'`{i[0]}`' for i in exps)
            lines.append(f'| {title} | {keep} | {drop} |')
    if inner_dup_report:
        lines.append('\n### expand 包内部重复\n')
        lines.append('| 标题 | 保留 | 删除 |')
        lines.append('|---|---|---|')
        for title, keep, drops in inner_dup_report:
            lines.append(f'| {title} | `{keep}` | ' + ', '.join(f'`{d}`' for d in drops) + ' |')

    lines.append('\n## 2. domain_path 不规范\n')
    lines.append(f'共 **{len(paths)}** 种取值，规范后应为 **{len(canonical)}** 种（对应 8 个领域）。\n')
    lines.append('| 领域码 | 规范写法 | 需合并的写法 |')
    lines.append('|---|---|---|')
    for code in sorted(canonical):
        bad = [p for p in paths if p[:2] == code and p != canonical[code]]
        lines.append(f'| {code} | {canonical[code]} | ' + (', '.join(bad) if bad else '—') + ' |')

    os.makedirs('docs/refactor', exist_ok=True)
    report_path = 'docs/refactor/内容审查报告.md'
    with open(report_path, 'w', encoding='utf-8') as f:
        f.write('\n'.join(lines) + '\n')

    # 机器可读的修复计划
    plan = {
        'deleteKpIds': sorted(cross_dup_del | inner_dup_del),
        'crossDup': len(cross_dup_report),
        'innerDup': len(inner_dup_report),
        'pathMap': path_map,
        'canonical': canonical,
    }
    with open('.rivet/scratch/wave1-plan.json', 'w', encoding='utf-8') as f:
        json.dump(plan, f, ensure_ascii=False, indent=2)

    print(f'跨包重复 {len(cross_dup_report)} 组 / 内部重复 {len(inner_dup_report)} 组')
    print(f'待删除 KP: {len(plan["deleteKpIds"])}')
    print(f'domain_path 需合并: {path_map}')
    print(f'报告: {report_path}')


if __name__ == '__main__':
    main()
