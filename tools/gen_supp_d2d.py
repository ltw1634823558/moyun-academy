#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P27 检定解锁·D2 批次 D：d2-scenario（D2.19）10 个 KP + d2-code（D2.7~D2.9，C10）8 个 KP 的第二张卡。

C9/C10 原卡偏实战，补卡收拢到「背后的概念与结构选择」，便于检定交叉验证。
用法：python tools/gen_supp_d2d.py
"""
import json
import os

C3 = [
    ("D2.19.2.001", "从 N 个数中找最大的 K 个（K 远小于 N），用大小为 K 的最小堆比全局排序更省。", "T",
     "全局排序 O(N log N)，小顶堆只需 O(N log K)，K 很小时优势明显。"),
    ("D2.19.4.001", "缓存中淘汰「最久未被使用」数据的策略叫 LRU。", "T",
     "Least Recently Used；与之相对的 LFU 淘汰使用次数最少的。"),
    ("D2.19.6.001", "求连续子数组最大和可用 Kadane 算法，时间复杂度 O(n)。", "T",
     "维护「以 i 结尾的最大和」：dp[i] = max(a[i], dp[i-1] + a[i])，一遍扫描取最大。"),
    ("D2.19.8.001", "判断单链表是否有环且要求额外空间为常数，可以用快慢指针。", "T",
     "慢指针走一步、快指针走两步，有环必相遇；空间 O(1) 优于哈希记录法的 O(n)。"),
    ("D2.19.10.001", "在含重复元素的有序数组中找目标值的第一个位置，二分要收缩到左边界（lower bound）。", "T",
     "命中时不立即返回，继续向左收缩区间，最终停在第一个等于目标的位置。"),
    ("D2.7.1.001", "两数之和问题用哈希表辅助可以在 O(n) 时间内求解。", "T",
     "一遍扫描查「补数」是否已出现；暴力两重循环是 O(n²)。"),
    ("D2.8.1.001", "用两个变量滚动迭代求斐波那契数列，空间复杂度是 O(1)。", "T",
     "只保留最近两项即可递推；朴素递归既慢又费栈，带缓存递归空间 O(n)。"),
    ("D2.7.3.001", "合并两个有序数组用双指针从头取小，总时间复杂度是 O(m + n)。", "T",
     "每个元素被取出一次；这正是归并排序合并步骤的线性代价来源。"),
    ("D2.9.1.001", "Kadane 求最大子数组和的核心是维护「以当前位置结尾的最大子数组和」。", "T",
     "前缀为负就丢弃重新起段，一遍扫描即可，不需要枚举所有子数组。"),
]

C1 = [
    ("D2.19.1.001", "数据已按序存在数组中且不便搬移，需要频繁点查某个值，应优先用什么？",
     "A", ["二分查找", "线性查找", "冒泡排序", "深度优先搜索"],
     "有序数组上二分 O(log n)；线性 O(n) 会被高频查询放大成瓶颈。"),
    ("D2.19.3.001", "需要频繁判断两个元素是否属于同一集合，应选什么数据结构？",
     "A", ["并查集", "红黑树", "栈", "布隆过滤器"],
     "并查集的合并与查询近似 O(1)，是连通性/等价类问题的标准工具。"),
    ("D2.19.5.001", "要求「绝不漏判存在、但允许少量误报」的存在性判断结构是什么？",
     "A", ["布隆过滤器", "哈希表", "二叉堆", "有序数组"],
     "布隆过滤器无假阴性、有假阳性；常用于缓存穿透预筛、黑名单粗判。"),
    ("D2.19.7.001", "需要按依赖关系给任务排序（如编译顺序），应使用什么算法？",
     "A", ["拓扑排序", "二分查找", "归并排序", "并查集"],
     "依赖关系构成 DAG，拓扑序保证每个任务排在其依赖之后。"),
    ("D2.19.9.001", "用栈检查括号是否合法配对，遇到右括号时应该与什么比较？",
     "A", ["栈顶元素", "栈底元素", "队首元素", "第一个左括号"],
     "最近未匹配的左括号一定在栈顶；不匹配或栈空即非法。"),
    ("D2.7.2.001", "二分查找闭区间写法中，中点下标一般怎么算？",
     "A", ["left + (right - left) / 2", "left + right", "(left - right) / 2", "right - left"],
     "这样写可避免 left + right 溢出；语义与 (left+right)/2 相同。"),
    ("D2.8.2.001", "爬楼梯（每次可走 1 或 2 阶）的方案数递推式是什么？",
     "A", ["f(n) = f(n-1) + f(n-2)", "f(n) = 2 × f(n-1)", "f(n) = n", "f(n) = f(n-2)"],
     "最后一步来自 n-1 或 n-2，两类方案不重不漏，因此相加；本质是斐波那契。"),
    ("D2.7.4.001", "判断括号串是否合法配对，最适合用哪种数据结构？",
     "A", ["栈", "队列", "二叉堆", "并查集"],
     "括号匹配天然「后开先关」，LIFO 正好对上最近未闭合的左括号。"),
    ("D2.9.2.001", "求「无重复字符的最长子串」的 O(n) 经典解法是什么？",
     "A", ["滑动窗口 + 哈希记录字符上次出现位置", "枚举全部子串再判重", "先排序再线性扫描", "二分答案"],
     "窗口右界推进、遇重复收缩左界，每个字符进出各一次，总 O(n)。"),
]


def _opts(texts):
    return [{"id": chr(ord("A") + i), "text": t} for i, t in enumerate(texts)]


def build():
    supp = []
    for kp, q, t, e in C3:
        supp.append({"kp_id": kp, "cards": [{
            "type": "C3", "question": q,
            "answer": "正确" if t == "T" else "错误",
            "explanation": e, "difficulty": 3,
            "extra": {"options": _opts(["正确", "错误"]),
                      "correct_ids": ["A" if t == "T" else "B"]},
        }]})
    for kp, q, letter, texts, e in C1:
        supp.append({"kp_id": kp, "cards": [{
            "type": "C1", "question": q, "answer": letter,
            "explanation": e, "difficulty": 3,
            "extra": {"options": _opts(texts), "correct_ids": [letter]},
        }]})
    return supp


def main():
    supp = build()
    pkg = {"schema_version": 1, "package_id": "D2-supp-d-v1",
           "knowledge_points": [], "card_supplements": supp}
    p = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                      "app", "src", "main", "assets", "content",
                                      "d2-supp-d-v1.json"))
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote d2-supp-d-v1.json  %d KP / %d cards"
          % (len(supp), sum(len(s["cards"]) for s in supp)))


if __name__ == "__main__":
    main()
