"""Wave 1 修复（第二步）：清理删除 KP 后遗留的悬空前置依赖。

根因：删除重复 KP 后，包内其他 KP 的 prerequisites 仍指向被删的 id，
ContentValidator 的 DAG 校验会以「非法引用」拒绝整包。

做法：
  - 收集全库现存 kp_id 集合；
  - 逐包把 prerequisites 里不在集合中的 id 剔除；
  - 若某 KP 因剔除前置而变成「没有任何前置」，保持为空（即根节点），不臆造新依赖。
"""
import json
import os
import glob

CONTENT = 'app/src/main/assets/content'


def main():
    files = sorted(glob.glob(os.path.join(CONTENT, '*.json')))
    packages = []
    for path in files:
        with open(path, encoding='utf-8') as f:
            packages.append((path, json.load(f)))

    all_ids = set()
    for _, d in packages:
        for kp in d.get('knowledge_points', []):
            all_ids.add(kp['kp_id'])

    fixed_total = 0
    for path, d in packages:
        changed = 0
        for kp in d.get('knowledge_points', []):
            before = kp.get('prerequisites', [])
            after = [p for p in before if p in all_ids]
            if len(after) != len(before):
                dropped = [p for p in before if p not in all_ids]
                print(f'  {os.path.basename(path)} {kp["kp_id"]}: 删除悬空前置 {dropped}')
                kp['prerequisites'] = after
                changed += 1
        if changed:
            with open(path, 'w', encoding='utf-8') as f:
                json.dump(d, f, ensure_ascii=False, indent=2)
                f.write('\n')
            fixed_total += changed

    print(f'\n共修复 {fixed_total} 个 KP 的悬空前置')


if __name__ == '__main__':
    main()
