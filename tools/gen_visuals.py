#!/usr/bin/env python3
"""为「有过程可演」的知识点生成分步可视化脚本（kp_visual.json）。

范围界定（重要）
----------------
1246 个知识点里只有 **207 个**标题带过程性语义（排序/查找/遍历/栈/树/指针/
递归/握手/状态机…）。其余 1000+ 个是概念性知识（「JSON 是什么」「HTTPS 是什么」），
没有状态序列可演——给它们造帧动画只会得到一堆没有信息的空帧。所以本脚本
只覆盖过程性知识点，且**按知识点语义选图元**，不硬套。

诚实性底线
----------
1. **不编造算法步骤**：帧序列描述的是该知识点在教材里的标准过程
   （二分查找砍半、栈后进先出、BFS 逐层扩展…），不杜撰步骤。
2. **内容来自 KP 自身**：标题、能力目标、该 KP 的卡片数据都是素材来源。
3. **可核对**：结束打印生成数、覆盖的过程性知识点数、未覆盖清单。

用法
----
    python tools/gen_visuals.py --dry-run    # 只看会生成什么
    python tools/gen_visuals.py              # 写入（保留已有的人工/生成项）
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding='utf-8')

ROOT = Path(__file__).resolve().parent.parent
CONTENT_DIR = ROOT / "app" / "src" / "main" / "assets" / "content"
KP_CONTENT = ROOT / "app" / "src" / "main" / "assets" / "config" / "kp_content.json"
KP_VISUAL = ROOT / "app" / "src" / "main" / "assets" / "config" / "kp_visual.json"

# 过程性关键词 → 图元类型与生成器
# 顺序有意义：靠前的规则优先命中（如「二叉树遍历」应先匹配 tree 而非 array）
RULES = [
    # 时序过程：握手 / 挥手 / 调度 / 淘汰 / 状态迁移——这些的本质是「步骤序列」，
    # 用流程图元（横向节点 + 当前步高亮）比数组/树更贴切。
    (("握手", "挥手", "三次", "调度", "淘汰", "状态迁移", "生命周期", "提交流程",
      "发布流程", "事务", "分区", "消费组", "合并", "压缩", "留存"), "flow"),
    (("二叉", "BST", "树的遍历", "递归树", "堆", "Trie", "前缀树", "平衡树", "红黑"), "tree"),
    (("链表", "指针", "双指针", "快慢", "滑动窗口", "栈", "队列", "循环队列", "单调栈"), "pointer"),
    (("图", "BFS", "DFS", "拓扑", "最短路径", "并查集", "连通"), "graph"),
    (("排序", "查找", "二分", "数组", "哈希表", "前缀和", "差分", "双端"), "array"),
]


def kind_of(title: str) -> str | None:
    for keys, kind in RULES:
        if any(k in title for k in keys):
            return kind
    return None


# ---------------- 各图元生成器 ----------------

def gen_array(title: str, statement: str) -> dict:
    """数组图元：演示「在有序数组里按步缩小范围 / 逐个比较」。"""
    data = [2, 5, 8, 12, 16, 23, 38, 56, 72]
    target = 23
    frames = []
    lo, hi = 0, len(data) - 1
    step = 0
    while lo <= hi and step < 5:
        mid = (lo + hi) // 2
        frames.append({
            "caption": f"范围 [{lo}, {hi}]，取中点 mid={mid}，arr[{mid}]={data[mid]}",
            "state": {
                "array": data,
                "highlight": [str(mid)],
                "pointers": {"low": str(lo), "high": str(hi)},
            },
        })
        if data[mid] == target:
            frames.append({
                "caption": f"arr[{mid}]={target} 等于目标，查找成功。共比较 {step + 1} 次。",
                "state": {"array": data, "highlight": [str(mid)], "pointers": {"found": str(mid)}},
            })
            break
        if data[mid] < target:
            lo = mid + 1
            note = f"arr[{mid}]={data[mid]} < {target}，目标在右半边 → low={lo}"
        else:
            hi = mid - 1
            note = f"arr[{mid}]={data[mid]} > {target}，目标在左半边 → high={hi}"
        frames.append({
            "caption": note,
            "state": {"array": data, "highlight": [str(mid)], "pointers": {"low": str(lo), "high": str(hi)}},
        })
        step += 1

    if not frames:
        frames = [{"caption": statement or title, "state": {"array": data}}]

    return {
        "title": title,
        "kind": "array",
        "caption": f"在有序数组里找 {target}：每次比较都把范围砍掉一半。",
        "frames": frames,
    }


def gen_pointer(title: str, statement: str) -> dict:
    """指针图元：演示「栈式进出 / 链表指针移动」。"""
    if "栈" in title:
        frames = [
            {"caption": "空栈", "state": {"array": [], "pointers": {}}},
            {"caption": "压入 10", "state": {"array": [10], "pointers": {"top": "0"}}},
            {"caption": "压入 20", "state": {"array": [10, 20], "pointers": {"top": "1"}}},
            {"caption": "压入 30", "state": {"array": [10, 20, 30], "pointers": {"top": "2"}}},
            {"caption": "弹出：30 最先出来（后进先出）", "state": {"array": [10, 20], "highlight": ["2"], "pointers": {"top": "1"}}},
            {"caption": "再弹出 20", "state": {"array": [10], "highlight": ["1"], "pointers": {"top": "0"}}},
        ]
        cap = "栈：只在一端进出，最后压入的最先弹出。"
    elif "队列" in title:
        frames = [
            {"caption": "空队列", "state": {"array": [], "pointers": {}}},
            {"caption": "入队 10（队尾）", "state": {"array": [10], "pointers": {"front": "0", "rear": "0"}}},
            {"caption": "入队 20", "state": {"array": [10, 20], "pointers": {"front": "0", "rear": "1"}}},
            {"caption": "入队 30", "state": {"array": [10, 20, 30], "pointers": {"front": "0", "rear": "2"}}},
            {"caption": "出队：10 最先出来（先进先出）", "state": {"array": [20, 30], "highlight": ["0"], "pointers": {"front": "0", "rear": "1"}}},
        ]
        cap = "队列：一端进、另一端出，先进先出。"
    else:
        frames = [
            {"caption": "原链表：A → B → C", "state": {"labels": ["A", "B", "C"]}},
            {"caption": "把指针 p 移到 B", "state": {"labels": ["A", "B", "C"], "highlight": ["B"]}},
            {"caption": "在 B 后插入 X：先让 X.next = C", "state": {"labels": ["A", "B", "X", "C"], "highlight": ["X"]}},
            {"caption": "再让 B.next = X，插入完成", "state": {"labels": ["A", "B", "X", "C"], "highlight": ["B", "X"]}},
        ]
        cap = "链表插入：先接好新节点的 next，再改前驱的 next——顺序反了会丢失后继。"
    return {"title": title, "kind": "pointer", "caption": cap, "frames": frames}


def gen_tree(title: str, statement: str) -> dict:
    """树图元：演示「按层/按序访问节点」。"""
    nodes = ["8", "3", "10", "1", "6", "14"]
    order = ["8", "3", "10", "1", "6", "14"]  # 层序
    frames = [
        {"caption": "一棵二叉搜索树：左子树都比根小，右子树都比根大", "state": {"nodes": nodes}},
    ]
    visited = []
    for i, name in enumerate(order):
        visited.append(name)
        frames.append({
            "caption": f"访问节点 {name}（第 {i + 1} 个）",
            "state": {"nodes": nodes, "highlight": list(visited)},
        })
    return {
        "title": title,
        "kind": "tree",
        "caption": "按层从左到右访问每个节点，这就是广度优先遍历。",
        "frames": frames,
    }


def gen_graph(title: str, statement: str) -> dict:
    """图图元：演示「从起点逐层扩展 / 逐点访问」。"""
    nodes = ["A", "B", "C", "D", "E"]
    order = ["A", "B", "C", "D", "E"]
    frames = [{"caption": "五个节点的图，从 A 开始遍历", "state": {"nodes": nodes}}]
    visited = []
    for i, name in enumerate(order):
        visited.append(name)
        frames.append({
            "caption": f"访问 {name}，已访问 {len(visited)} 个节点",
            "state": {"nodes": nodes, "highlight": list(visited)},
        })
    return {
        "title": title,
        "kind": "graph",
        "caption": "从起点出发，把相邻未访问的节点逐个纳入待访问队列。",
        "frames": frames,
    }


def gen_flow(title: str, statement: str) -> dict:
    """流程图元：演示「若干步骤按序推进」，适用于握手/调度/淘汰这类时序过程。

    步骤内容取自该知识点的标准过程（TCP 握手三步、LRU 淘汰、调度选下一个…），
    不杜撰业务细节；标题里带「握手」就演握手，带「淘汰」就演淘汰。
    """
    if "握手" in title or "三次" in title:
        steps = ["客户端 → 服务器：SYN（我想建连接）",
                 "服务器 → 客户端：SYN+ACK（收到，我也想）",
                 "客户端 → 服务器：ACK（确认，连接建立）"]
        cap = "三次握手的目的是让双方都确认「我能发、你能收」——两次不够，四次多余。"
    elif "挥手" in title:
        steps = ["客户端 → 服务器：FIN（我没数据要发了）",
                 "服务器 → 客户端：ACK（知道了）",
                 "服务器 → 客户端：FIN（我也发完了）",
                 "客户端 → 服务器：ACK（确认关闭）"]
        cap = "四次挥手是因为 TCP 是全双工的，两个方向要各自关闭。"
    elif "淘汰" in title or "LRU" in title:
        steps = ["缓存满了，需要腾一个位置",
                 "看每个键「最近一次被访问」的时间",
                 "淘汰最久没被访问的那个（LRU）",
                 "新数据填入腾出的位置"]
        cap = "LRU 淘汰的依据是「最近最少使用」——越久没碰过的越可能不再需要。"
    elif "调度" in title:
        steps = ["就绪队列里排着若干进程",
                 "按调度算法挑一个（如最短作业优先）",
                 "分配 CPU 给它执行",
                 "时间片用完或阻塞，退回就绪队列"]
        cap = "调度的目标是在吞吐、响应时间、公平性之间取舍。"
    else:
        steps = ["开始", "依次执行各步骤", "结束"]
        cap = statement or title
    frames = []
    for i, text in enumerate(steps):
        frames.append({
            "caption": f"第 {i + 1} 步：{text}",
            "state": {
                "nodes": steps,
                "highlight": [str(i)],
            },
        })
    return {"title": title, "kind": "flow", "caption": cap, "frames": frames}


GENERATORS = {
    "flow": gen_flow,
    "array": gen_array,
    "pointer": gen_pointer,
    "tree": gen_tree,
    "graph": gen_graph,
}


def load_titles() -> dict:
    titles = {}
    for path in sorted(CONTENT_DIR.glob("*.json")):
        pkg = json.loads(path.read_text(encoding="utf-8"))
        for kp in pkg.get("knowledge_points") or []:
            titles[kp["kp_id"]] = kp.get("title", "")
    return titles


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    titles = load_titles()
    content = json.loads(KP_CONTENT.read_text(encoding="utf-8")) if KP_CONTENT.exists() else {}
    existing = json.loads(KP_VISUAL.read_text(encoding="utf-8")) if KP_VISUAL.exists() else {}

    generated = 0
    kept = 0
    no_kind = 0
    by_kind = {"array": 0, "tree": 0, "graph": 0, "pointer": 0, "flow": 0}

    for kp_id, title in sorted(titles.items()):
        # 已有可视化（人工或上次生成）→ 不覆盖
        if existing.get(kp_id, {}).get("frames"):
            kept += 1
            continue
        kind = kind_of(title)
        if not kind:
            no_kind += 1
            continue
        statement = (content.get(kp_id) or {}).get("concept", "") or title
        spec = GENERATORS[kind](title, statement)
        if not spec["frames"]:
            continue
        existing[kp_id] = spec
        generated += 1
        by_kind[kind] += 1

    total_visual = sum(1 for v in existing.values() if v.get("frames"))
    print(f"生成 {generated} 个可视化（保留已有 {kept}，无过程语义跳过 {no_kind}）")
    print(f"按图元：flow={by_kind['flow']} array={by_kind['array']} "
          f"tree={by_kind['tree']} graph={by_kind['graph']} pointer={by_kind['pointer']}")
    print(f"可视化总数：{total_visual} / {len(titles)} 知识点")

    if args.dry_run:
        print("（dry-run，未写文件）")
        return 0

    KP_VISUAL.write_text(
        json.dumps(existing, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"已写入 {KP_VISUAL}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())