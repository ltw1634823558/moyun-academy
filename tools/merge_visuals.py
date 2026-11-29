#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""把 tools/visuals/*.json 片段合并进 app/src/main/assets/config/kp_visual.json。

合并前先跑校验器：有不合格的片段整批不写，避免半成品进资源包。
已存在的知识点默认不覆盖（--overwrite 才覆盖），这样多人并行写不同知识点不会互相踩。
"""
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8", errors="replace")
FRAG_DIR = ROOT / "tools/visuals"
VISUAL = ROOT / "app/src/main/assets/config/kp_visual.json"


def main(argv):
    overwrite = "--overwrite" in argv
    frags = sorted(FRAG_DIR.glob("*.json"))
    if not frags:
        print("没有片段文件（tools/visuals/*.json）")
        return 1

    # 先校验
    rc = subprocess.run(
        [sys.executable, str(ROOT / "tools/verify_visuals.py")] + [str(f) for f in frags],
        cwd=str(ROOT),
    ).returncode
    if rc != 0:
        print("\n校验未通过，拒绝合并（修好再跑）")
        return 1

    target = json.loads(VISUAL.read_text(encoding="utf-8"))
    added, kept = [], []
    for f in frags:
        data = json.loads(f.read_text(encoding="utf-8"))
        for kp_id, spec in data.items():
            if kp_id in target and not overwrite:
                kept.append(kp_id)
                continue
            target[kp_id] = spec
            added.append(kp_id)

    # 稳定排序写回：按键名排序，diff 才看得清
    ordered = {k: target[k] for k in sorted(target)}
    VISUAL.write_text(
        json.dumps(ordered, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"新增 {len(added)} 条：{added}")
    if kept:
        print(f"跳过已存在 {len(kept)} 条：{kept}")
    print(f"kp_visual.json 现在共 {len(ordered)} 条")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
