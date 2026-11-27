#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P19-C 第三批（D2 部分）：树与图进阶 24 KP。新开 D2.11 章。

与既有 D2.3/D2.4 基础章互补（那边讲性质与遍历，这边讲变体与应用）。
用法：python tools/gen_expand_d2c.py
输出：app/src/main/assets/content/d2-trees-graphs-v1.json
"""
import json
import os

ROWS = [
    ("完全二叉树与数组存储", "能说明完全二叉树可用数组紧凑存储", [],
     "https://en.wikipedia.org/wiki/Binary_tree",
     "用数组存储完全二叉树时，下标为 i 的节点（从 0 开始）的左孩子下标是？",
     "2i + 1",
     ["2i", "i + 1", "i / 2"],
     "完全二叉树没有空洞，可按层序连续存进数组：左孩子 2i+1、右孩子 2i+2、父节点 (i-1)/2。这是堆能用数组实现的根本原因。"),
    ("满二叉树与完全二叉树的区别", "能区分「每层都满」与「只有最后一层可不满」", [1],
     "https://en.wikipedia.org/wiki/Binary_tree",
     "完全二叉树的定义要求是？",
     "除最后一层外每层都是满的，且最后一层节点靠左连续排列",
     ["每一层都必须填满", "所有节点都必须有两个孩子",
      "左子树高度必须大于右子树"],
     "满二叉树（perfect）每层都满，是特例；完全二叉树允许最后一层不满，但节点必须从左到右连续，这个性质使它适用于数组存储。"),
    ("二叉搜索树的删除", "能说出三种删除情形及后继替换", [1],
     "https://en.wikipedia.org/wiki/Binary_search_tree",
     "从二叉搜索树中删除一个「有两个孩子」的节点，通常用什么替换它的位置？",
     "左子树最大值或右子树最小值（中序前驱或后继）",
     ["随机选一个叶子节点", "根节点", "任意一个子孙节点"],
     "用中序前驱/后继替换能保持 BST 有序性：它恰好是「比该节点小（或大）且最接近」的值，替换后两侧仍满足左小右大。"),
    ("AVL 树的平衡因子", "能说明平衡因子绝对值不得超过 1", [1],
     "https://en.wikipedia.org/wiki/AVL_tree",
     "AVL 树要求每个节点的平衡因子（左右子树高度差）的绝对值不超过？",
     "1",
     ["2", "树的高度", "节点数的一半"],
     "平衡因子超 1 就必须旋转修复。严格的平衡带来最坏 O(log n) 的查找，但插入删除时旋转次数也更多，比红黑树更「紧张」。"),
    ("红黑树与 AVL 的取舍", "能说明红黑树放宽平衡换取更快更新", [4],
     "https://en.wikipedia.org/wiki/Red%E2%80%93black_tree",
     "红黑树相比 AVL 树的主要取舍是？",
     "平衡条件更宽松，查询略慢但插入删除所需的旋转更少",
     ["查询与更新都更快", "完全不需保持平衡", "只能存储整数键"],
     "红黑树用颜色约束把树高控制在 2log(n+1) 内，更新时旋转次数少，因此适合写多的场景（如 Java TreeMap、C++ std::map）。"),
    ("Trie 的结构与用途", "能说明前缀树按字符分层共享公共前缀", [],
     "https://en.wikipedia.org/wiki/Trie",
     "Trie（前缀树）相比哈希表存储字符串的优势是？",
     "按前缀组织，天然支持前缀查询与公共前缀共享",
     ["占用的内存总是更少", "插入时间复杂度是 O(1)", "支持任意二进制键"],
     "Trie 沿字符逐层向下，查「以 abc 开头」的所有词只需走到 abc 节点再遍历子树；哈希表做不到前缀匹配（除非全表扫描）。"),
    ("线段树的区间操作", "能说明线段树支持区间查询与区间更新", [1],
     "https://en.wikipedia.org/wiki/Segment_tree",
     "线段树相对朴素数组的优势是？",
     "区间查询与区间修改都能做到 O(log n)",
     ["单点查询为 O(1)", "不需要额外空间", "只能处理整数数组"],
     "线段树把区间递归二分成树节点，查询与更新沿树下降；配合懒标记（lazy propagation）可把区间修改也控制在 O(log n)。"),
    ("树状数组的适用场景", "能说明树状数组适合前缀和类操作", [7],
     "https://en.wikipedia.org/wiki/Fenwick_tree",
     "树状数组（Fenwick tree）最擅长的是？",
     "前缀和查询与单点更新，均在 O(log n)",
     ["任意区间的最小值查询", "范围赋值与范围求和", "图的连通性判断"],
     "树状数组用 lowbit 技巧把前缀和拆成 O(log n) 段，代码短、常数小；但不如线段树通用（不支持任意区间合并操作）。"),
    ("Top-K 问题的最小堆解法", "能用大小为 K 的最小堆维护前 K 大", [1],
     "https://en.wikipedia.org/wiki/Heap_(data_structure)",
     "从 N 个数中找最大的 K 个，用大小为 K 的最小堆的复杂度是？",
     "O(N log K)",
     ["O(N log N)", "O(NK)", "O(K log K)"],
     "堆里留当前最大的 K 个，堆顶是其中最小的：新元素比堆顶大就替换。每次操作 O(log K)，总体 O(N log K)；K 远小于 N 时远优于全排序。"),
    ("快慢指针判断环", "能用快慢指针检测链表是否有环", [],
     "https://en.wikipedia.org/wiki/Cycle_detection",
     "用快慢指针判断链表是否有环，两者相遇说明？",
     "有环（快指针最终会追上慢指针）",
     ["链表长度是偶数", "链表没有环", "链表已排序"],
     "快指针每步走 2、慢指针走 1，若有环则相对速度 1 必然相遇且在环内循环；若快指针走到 null 说明无环。空间 O(1)。"),
    ("链表反转的原地做法", "能用三个指针迭代反转", [10],
     "https://en.wikipedia.org/wiki/Linked_list",
     "原地反转单链表通常需要维护几个指针？",
     "三个：前驱、当前、后继（保存下一节点）",
     ["一个", "两个", "不需要指针"],
     "遍历时先存 next，再把 cur.next 指回 prev，然后 prev/cur 各前移一步。只改指针指向，空间 O(1)（递归版有栈开销）。"),
    ("LRU 缓存的双结构", "能说明哈希表 + 双向链表实现 O(1) 淘汰", [],
     "https://en.wikipedia.org/wiki/Cache_replacement_policies",
     "实现 O(1) 的 LRU 缓存通常组合哪两种结构？",
     "哈希表（定位）+ 双向链表（维护访问顺序）",
     ["两个哈希表", "数组 + 栈", "二叉堆 + 队列"],
     "哈希表 O(1) 找到节点，双向链表 O(1) 摘除与移到头部（需要前驱指针所以用双向）。淘汰时删尾部节点即可。"),
    ("布隆过滤器的误判方向", "能说明只会误判存在不会误判不存在", [],
     "https://en.wikipedia.org/wiki/Bloom_filter",
     "布隆过滤器判断「不存在」时？",
     "一定准确（不会漏判），判断「存在」则可能有误判",
     ["一定误判", "与「存在」一样可能误判", "完全不可靠"],
     "多个哈希位全为 1 才判「可能存在」；若有任一位为 0 则一定没插入过。因此它适合做「快速否定」的前置过滤，不能作为精确集合。"),
    ("单调栈的典型应用", "能说明单调栈求下一个更大元素", [],
     "https://en.wikipedia.org/wiki/Stack_(abstract_data_type)",
     "「求数组中每个元素右边第一个更大元素」，用单调栈的复杂度是？",
     "O(n)（每个元素最多入栈出栈各一次）",
     ["O(n²)", "O(n log n)", "O(1)"],
     "维护一个递减栈存下标，遇到比栈顶大的元素就弹出并记录答案。每个下标只进出各一次，因此线性时间。"),
    ("堆的建堆复杂度", "能说明自底向上建堆是 O(n) 而非 O(n log n)", [1],
     "https://en.wikipedia.org/wiki/Binary_heap",
     "用 bottom-up 方式（从最后一个非叶节点向前下滤）建堆的时间复杂度是？",
     "O(n)",
     ["O(n log n)", "O(log n)", "O(n²)"],
     "直觉上 n 次下滤各 O(log n)，但大部分节点在底层、下滤距离很短。求和可得上界为 O(n)——这是常见的复杂度分析陷阱。"),
    ("拓扑排序的两种实现", "能对比 Kahn 与 DFS 后序", [],
     "https://en.wikipedia.org/wiki/Topological_sorting",
     "Kahn 算法（BFS 式拓扑排序）依赖的核心数据结构是？",
     "入度为 0 的节点队列",
     ["最小堆", "并查集", "哈希表"],
     "先收集入度 0 的节点入队，出队时把其邻居入度减 1，减到 0 就入队。DFS 法则按「完成时间倒序」输出，两者都 O(V+E)。"),
    ("最小生成树的两个经典算法", "能区分 Prim 与 Kruskal", [],
     "https://en.wikipedia.org/wiki/Minimum_spanning_tree",
     "Kruskal 算法求最小生成树的核心步骤是？",
     "把所有边按权值排序，用并查集逐条判断是否成环，不成环就加入",
     ["从起点开始逐步扩展最近顶点", "对每个顶点做一次 DFS",
      "把所有边权取反后求最短路"],
     "Kruskal 是「加边」视角，靠并查集判环，适合稀疏图；Prim 是「加点」视角，从一点逐步吞并最近顶点，适合稠密图。"),
    ("最短路算法选择", "能根据权值性质选择 Dijkstra/Bellman-Ford/Floyd", [17],
     "https://en.wikipedia.org/wiki/Shortest_path_problem",
     "图中存在负权边时，求单源最短路应选？",
     "Bellman-Ford（还能顺带检测负权环）",
     ["Dijkstra", "BFS", "Kruskal"],
     "Dijkstra 的贪心假设被负权破坏；Bellman-Ford 通过对所有边做 V-1 轮松弛得到正确结果，若第 V 轮还能松弛则存在负权环。Floyd 求全源，O(V³)。"),
    ("分治求数组逆序对", "能说明归并过程中统计逆序对", [1],
     "https://en.wikipedia.org/wiki/Merge_sort",
     "用归并排序统计逆序对，逆序对在合并阶段的什么时候被计数？",
     "右半元素先于左半元素被取出时，左半剩余个数即为该元素的逆序贡献",
     ["排序完成后逐个比较", "只在左半部分递归时统计",
      "需要额外一次全表扫描"],
     "合并时两边各自有序：若右半的 x 比左半剩余的第一个还小，则 x 与左半所有剩余元素都构成逆序对。总复杂度仍是 O(n log n)。"),
    ("二叉树的序列化与反序列化", "能说明前序 + 空标记可唯一还原", [1],
     "https://en.wikipedia.org/wiki/Binary_tree",
     "只保留二叉树的「前序遍历结果」，通常不足以还原树形，原因是？",
     "缺少空节点的位置信息，无法区分左右子树的边界",
     ["前序遍历会丢失数值", "前序遍历顺序不确定", "前序遍历不能表示叶子"],
     "补上空标记（如 null）后，前序序列即可唯一确定一棵树。只给前序+中序也可以还原，但需要额外一遍查找、实现更复杂。"),
    ("Trie 的空间代价", "能说明 Trie 以空间换前缀效率", [6],
     "https://en.wikipedia.org/wiki/Trie",
     "Trie 的主要缺点是？",
     "节点数量多、内存占用大（每个字符可能对应一个节点）",
     ["无法处理大小写", "查询复杂度是指数级", "不支持删除"],
     "公共前缀共享能省掉一部分，但字符集大时每个节点要存很宽的转移表。可用哈希表/双数组压缩来缓解空间问题。"),
    ("图的邻接表遍历复杂度", "能说明遍历复杂度是 O(V+E)", [],
     "https://en.wikipedia.org/wiki/Graph_traversal",
     "用邻接表存储的图，BFS/DFS 遍历的时间复杂度是？",
     "O(V + E)",
     ["O(V²)", "O(E²)", "O(V log V)"],
     "每个顶点访问一次，每条边在不连通时也要检查（无向图)，因此是顶点数加边数。邻接矩阵版本才是 O(V²)，因为每次都要扫整行。"),
    ("双向 BFS 的加速原理", "能说明从两端同时搜索减少搜索空间", [23],
     "https://en.wikipedia.org/wiki/Bidirectional_search",
     "在无权图上用双向 BFS 相比单向 BFS 的主要收益是？",
     "搜索空间从 O(b^d) 降到约 O(b^(d/2))",
     ["保证找到更短的路径", "不再需要队列", "可以处理负权"],
     "分支因子 b、深度 d 时，单向要扩展 b^d 个节点；从两端各走 d/2 层，总量约 2·b^(d/2)，指数级减少。前提是知道目标状态。"),
    ("并查集的路径压缩", "能说明 find 时把节点直接挂到根上", [17],
     "https://en.wikipedia.org/wiki/Disjoint-set_data_structure",
     "并查集中「路径压缩」的做法是？",
     "find 时把路径上所有节点直接指向根节点",
     ["每次 union 时随机选根", "把集合按大小排序", "删除多余节点"],
     "压缩后下次查同一节点只需一步，配合按秩合并可使均摊复杂度降到近 O(1)（反阿克曼函数）。"),
]


def main() -> None:
    kps, ids = [], {}
    chapter = "D2.11"
    for i, (title, stmt, prereq_idx, src, q, right, wrongs, expl) in enumerate(ROWS):
        seq = i + 1
        kp_id = "%s.%d.001" % (chapter, seq)
        ids[seq] = kp_id
        # 前置必须指向本包内更早的序号，禁止自引用
        prereqs = [ids[p] for p in prereq_idx if p < seq]
        assert all(p != kp_id for p in prereqs), kp_id
        options = [{"id": chr(ord('A') + j), "text": t} for j, t in enumerate([right] + wrongs)]
        pos = (seq * 17 + 9) % 4
        opts = options[:]
        opts[pos], opts[0] = opts[0], opts[pos]
        kps.append({
            "kp_id": kp_id,
            "domain_path": "D2 数据结构与算法",
            "title": title, "statement": stmt, "target_level": 3, "difficulty": 3,
            "prerequisites": prereqs, "source_ref": src, "sort_order": 700 + i,
            "cards": [{
                "type": "C1", "question": q, "answer": right, "explanation": expl, "difficulty": 3,
                "extra": {"options": opts, "correct_ids": [opts[pos]["id"]]},
            }],
        })
    pkg = {"schema_version": 1, "package_id": "D2-trees-graphs-v1", "knowledge_points": kps}
    out = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                        "app", "src", "main", "assets", "content", "d2-trees-graphs-v1.json"))
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote d2-trees-graphs-v1.json : %d KP" % len(kps))


if __name__ == "__main__":
    main()