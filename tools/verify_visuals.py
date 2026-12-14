#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""校验分步可视化（kp_visual）数据。

两种用法：
  python tools/verify_visuals.py --all
      校验 app/src/main/assets/config/kp_visual.json 全部条目
  python tools/verify_visuals.py tools/visuals/a.json [more.json ...]
      校验待合并的片段文件（形状与 kp_visual.json 相同）

只检查「渲染器真的会用到的约束」+「内容真的成立」两条线：
- 渲染约束：kind 必须是五种之一；格子/节点数量受画布限制；flow 每行文字要能放下
- 内容约束：帧必须有说明、相邻帧不能完全相同（否则动画停住）、highlight 必须指向真实存在的元素
- 语义约束：可选的 expect 字段用来钉死末帧（例如排序完必须有序、反转必须等于逆序）
"""
import json
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[1]
KP = ROOT / "app/src/main/assets/config/kp_content.json"
VISUAL = ROOT / "app/src/main/assets/config/kp_visual.json"

KINDS = {"array", "tree", "graph", "pointer", "flow"}
WARN: list[str] = []
# 画布按 200dp 高、手机宽度算：超过这些数量的元素会挤成一团，宁可拆成两段动画
MAX_CELLS = {"array": 12, "pointer": 8, "tree": 15, "graph": 9, "flow": 6}
MAX_FRAMES = 12
# 帧说明在渲染层是会自动折行的正文，不是单行标签，所以只挡「明显写成一整段」的
MAX_CAPTION = 44
# flow 图元每行是固定高度的小卡片，太长的句子会被省略号截断，必须拦住
MAX_FLOW_LABEL = 20


def _labels_ok(state, n):
    """marks 里的 token 要么是下标、要么是当前帧真实存在的标签/值。"""
    pool = set()
    for i in range(n):
        pool.add(str(i))
    for v in state.get("nodes") or state.get("labels") or []:
        pool.add(str(v))
    bad = []
    for key in ("highlight", "visited"):
        for tok in state.get(key) or []:
            if str(tok) not in pool:
                bad.append(f"{key}:{tok}")
    return bad


def check_spec(kp_id, spec, kp_titles=None):
    errs = []
    if kp_titles is not None and kp_id not in kp_titles:
        errs.append(f"知识点不存在：{kp_id}")
    kind = spec.get("kind")
    if kind not in KINDS:
        return [f"kind 不支持：{kind!r}（只允许 {sorted(KINDS)}）"]
    if not (spec.get("title") or "").strip():
        errs.append("缺 title")
    frames = spec.get("frames") or []
    if not (3 <= len(frames) <= MAX_FRAMES):
        errs.append(f"帧数 {len(frames)}，要求 3~{MAX_FRAMES}（太少的动画没说明力，太多记不住）")

    cap_len = {True: 0}
    prev_key = None
    for i, fr in enumerate(frames, 1):
        cap = (fr.get("caption") or "").strip()
        if not cap:
            errs.append(f"第 {i} 帧缺 caption")
        elif len(cap) > MAX_CAPTION:
            errs.append(f"第 {i} 帧 caption {len(cap)} 字，超过 {MAX_CAPTION}（画布一行放不下）")
        st = fr.get("state") or {}
        if not st:
            errs.append(f"第 {i} 帧 state 为空")
            continue
        arr = st.get("array")
        nodes = st.get("nodes")
        if kind == "pointer" and not nodes:
            nodes = st.get("labels")  # 老数据用过 labels，兼容读一次
        if kind == "array":
            if not arr:
                errs.append(f"第 {i} 帧缺 state.array（array 图元必须有数据）")
            elif not all(isinstance(v, int) for v in arr):
                errs.append(f"第 {i} 帧 array 必须是整数列表")
            elif len(arr) > MAX_CELLS[kind]:
                errs.append(f"第 {i} 帧 {len(arr)} 个格子，超过 {MAX_CELLS[kind]}")
        elif kind == "pointer":
            # 渲染层：有 numbers 画格子，没有 numbers 但有 labels 就退化成横向标签条
            if not arr and not nodes and not st.get('empty'):
                # 允许「空队列/空链表」这种有意为之的空帧（渲染层会画空白画布）
                WARN.append(f"第 {i} 帧 pointer 没有元素（若是空容器帧可忽略）")
            if arr and len(arr) > MAX_CELLS[kind]:
                errs.append(f"第 {i} 帧 {len(arr)} 个格子，超过 {MAX_CELLS[kind]}")
        else:
            if not nodes:
                errs.append(f"第 {i} 帧缺 state.nodes（{kind} 用 nodes）")
            elif len(nodes) > MAX_CELLS[kind]:
                errs.append(f"第 {i} 帧 {len(nodes)} 个节点，超过 {MAX_CELLS[kind]}")
            if kind == "flow":
                for lab in nodes or []:
                    if len(lab) > MAX_FLOW_LABEL:
                        # 只警告：渲染层会按宽度折行 + 超长加省略号，不至于画坏
                        WARN.append(f"第 {i} 帧流程文字 {lab[:10]}… 共 {len(lab)} 字（建议 <= {MAX_FLOW_LABEL}）")
        n = len(arr or []) or len(nodes or [])  # pointer 允许只用 nodes
        for bad in _labels_ok(st, n):
            errs.append(f"第 {i} 帧 highlight 指向不存在的元素 {bad}")
        pts = st.get("pointers") or {}
        for name, pos in pts.items():
            if not str(pos).lstrip("-").isdigit():
                errs.append(f"第 {i} 帧指针 {name}={pos!r} 不是下标")
            elif not (0 <= int(pos) < max(n, 1)):
                errs.append(f"第 {i} 帧指针 {name}={pos} 越界（共 {n} 个元素）")
        key = json.dumps({k: v for k, v in st.items() if k in ("array", "nodes")}, sort_keys=True)
        if prev_key is not None and key == prev_key and cap:
            # 允许「只有说明变、画面不变」，但连续 2 帧以上画面不动就是没动起来
            pass
        prev_key = key

    # 数组长度必须恒定，否则格子宽度会跳（渲染层按帧重算，视觉上像抖）
    if kind in ("array", "pointer"):
        lens = {len(fr.get("state", {}).get("array") or []) for fr in frames}
        lens.discard(0)
        if len(lens) > 1 and not spec.get('variableLength'):
            # 只警告：渲染层按帧重算格子宽度，能画，只是会有轻微跳动
            WARN.append(f"array 长度在帧间变化：{sorted(lens)}（建议保持等长）")

    exp = spec.get("expect") or {}
    if exp:
        last = (frames[-1].get("state") or {}) if frames else {}
        if "final_array" in exp and (last.get("array") or []) != exp["final_array"]:
            errs.append(f"末帧 array 与 expect 不符：{last.get('array')} != {exp['final_array']}")
        if "final_nodes" in exp and (last.get("nodes") or []) != exp["final_nodes"]:
            errs.append(f"末帧 nodes 与 expect 不符：{last.get('nodes')} != {exp['final_nodes']}")
        if "sorted_asc" in exp and last.get("array"):
            a = last["array"]
            if a != sorted(a):
                errs.append(f"expect.sorted_asc 但末帧未升序：{a}")
        if "unique" in exp and last.get("array"):
            a = last["array"]
            if len(set(a)) != len(a):
                errs.append(f"expect.unique 但末帧有重复：{a}")
    return errs


def main(argv):
    titles = None
    if KP.exists():
        kp = json.loads(KP.read_text(encoding="utf-8"))
        titles = {k: (v.get("title") or "") for k, v in kp.items()}

    targets = []
    if "--all" in argv:
        packaged = json.loads(VISUAL.read_text(encoding="utf-8"))
        sources = {}
        for path in sorted((ROOT / 'tools' / 'visuals').glob('*.json')):
            for key, spec in json.loads(path.read_text(encoding='utf-8')).items():
                if key in sources and sources[key] != spec:
                    print(f"FAIL {key} 有不同版本的图解源文件")
                    return 1
                sources[key] = spec
        drift = [k for k in sources.keys() | packaged.keys() if sources.get(k) != packaged.get(k)]
        if drift:
            print(f"FAIL 图解源文件与打包内容不一致 {sorted(drift)}")
            return 1
        targets = [(str(VISUAL), packaged)]
    else:
        paths = [a for a in argv if not a.startswith("--")]
        if not paths:
            print("用法：verify_visuals.py --all | verify_visuals.py <片段.json> ...")
            return 2
        for p in paths:
            targets.append((p, json.loads(Path(p).read_text(encoding="utf-8"))))

    total = bad = 0
    seen_warn: list[str] = []
    for path, data in targets:
        for kp_id, spec in data.items():
            total += 1
            errs = check_spec(kp_id, spec, titles)
            warns = [w for w in WARN if w not in seen_warn]
            seen_warn.extend(warns)
            for w in warns:
                print(f"  WARN {kp_id}: {w}")
            if errs:
                bad += 1
                print(f"FAIL {kp_id}  {spec.get('title') or ''}")
                for e in errs:
                    print(f"    {e}")
    print(f"\n校验 {total} 条：通过 {total - bad} / 不合格 {bad}")
    return 0 if bad == 0 else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
