#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""生成 D2 数据结构与算法 · C10 代码实现题包（P19-B2）。

设计要求（对齐 ContentValidator + tools/verify-code-cards.mjs）：
  - type=C10，必须有 code_template / code_entry / 至少 2 条 test_cases / 参考解 answer
  - 参考解必须真实实现入口函数（不是写死返回值）
  - 空模板必须过不了第一条用例（verify-code-cards.mjs 会反向校验）
  - 用例 args 是 JSON 数组，expect 是合法 JSON
  - kp_id 用 D2.{章}.{序}.001，章节段供 DomainQuest 聚合关卡

用法：python tools/gen_d2_code.py
输出：app/src/main/assets/content/d2-code-v1.json
"""
import json
import os
import re

# (章, KP 标题, 能力描述, 前置, source, 题面, 入口名, 模板函数签名, 模板注释, 参考解)
PROBLEMS = [
    (7, "两数之和", "能用哈希表在 O(n) 内找出和为目标的两个下标",
     [], "https://en.wikipedia.org/wiki/Hash_table",
     "实现 twoSum(nums, target)：返回数组中两个数之和等于 target 的下标（下标小者在前）。保证恰有一组解。",
     "twoSum", "function twoSum(nums, target) {\n  // TODO：用一次遍历 + 哈希表记录已见过的值\n}",
     """function twoSum(nums, target) {
  const seen = new Map();
  for (let i = 0; i < nums.length; i++) {
    const need = target - nums[i];
    if (seen.has(need)) return [seen.get(need), i];
    seen.set(nums[i], i);
  }
  return [];
}""",
     [[[2, 7, 11, 15], 9, [0, 1]],
      [[3, 2, 4], 6, [1, 2]],
      [[3, 3], 6, [0, 1]]]),

    (7, "二分查找下标", "能在有序数组上用二分查找返回目标下标，找不到返回 -1",
     ["D2.7.1.001"], "https://en.wikipedia.org/wiki/Binary_search_algorithm",
     "实现 binarySearch(arr, target)：在升序数组中返回 target 的下标，不存在返回 -1。",
     "binarySearch", "function binarySearch(arr, target) {\n  // TODO：维护左右闭区间，每次折半\n}",
     """function binarySearch(arr, target) {
  let lo = 0, hi = arr.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (arr[mid] === target) return mid;
    if (arr[mid] < target) lo = mid + 1;
    else hi = mid - 1;
  }
  return -1;
}""",
     [[[1, 3, 5, 7, 9], 7, 3],
      [[1, 3, 5, 7, 9], 1, 0],
      [[1, 3, 5, 7, 9], 4, -1],
      [[], 1, -1]]),

    (8, "斐波那契（迭代）", "能用迭代避免递归的重复计算，返回第 n 项",
     ["D2.7.2.001"], "https://en.wikipedia.org/wiki/Dynamic_programming",
     "实现 fib(n)：返回斐波那契数列第 n 项（fib(0)=0, fib(1)=1），要求 O(n) 时间、O(1) 空间。",
     "fib", "function fib(n) {\n  // TODO：用两个变量滚动，避免递归重复计算\n}",
     """function fib(n) {
  let a = 0, b = 1;
  for (let i = 0; i < n; i++) {
    const t = a + b;
    a = b;
    b = t;
  }
  return a;
}""",
     [[0, 0], [1, 1], [10, 55], [20, 6765]]),

    (8, "爬楼梯方案数", "能把「每步 1 或 2 阶」建模为斐波那契型递推",
     ["D2.8.1.001"], "https://en.wikipedia.org/wiki/Dynamic_programming",
     "实现 climbStairs(n)：每次可爬 1 或 2 阶，返回到达第 n 阶的不同方法数。",
     "climbStairs", "function climbStairs(n) {\n  // TODO：f(n) = f(n-1) + f(n-2)，用滚动变量\n}",
     """function climbStairs(n) {
  if (n <= 2) return n;
  let a = 1, b = 2;
  for (let i = 3; i <= n; i++) {
    const t = a + b;
    a = b;
    b = t;
  }
  return b;
}""",
     [[1, 1], [2, 2], [3, 3], [5, 8]]),

    (7, "合并两个有序数组", "能用双指针合并两个升序数组为一个升序数组",
     ["D2.7.2.001"], "https://en.wikipedia.org/wiki/Merge_algorithm",
     "实现 mergeSorted(a, b)：把两个升序数组合并成一个升序数组（不修改入参）。",
     "mergeSorted", "function mergeSorted(a, b) {\n  // TODO：双指针各指一个数组，每次取较小者\n}",
     """function mergeSorted(a, b) {
  const out = [];
  let i = 0, j = 0;
  while (i < a.length && j < b.length) {
    if (a[i] <= b[j]) out.push(a[i++]);
    else out.push(b[j++]);
  }
  while (i < a.length) out.push(a[i++]);
  while (j < b.length) out.push(b[j++]);
  return out;
}""",
     [[[1, 3, 5], [2, 4, 6], [1, 2, 3, 4, 5, 6]],
      [[], [1, 2], [1, 2]],
      [[1, 1], [1], [1, 1, 1]]]),

    (7, "有效的括号", "能用栈判断括号序列是否合法配对",
     ["D2.7.3.001"], "https://en.wikipedia.org/wiki/Stack_(abstract_data_type)",
     "实现 isValid(s)：判断由 ()[]{} 组成的字符串是否括号完全合法配对。",
     "isValid", "function isValid(s) {\n  // TODO：遇左括号入栈，遇右括号检查栈顶是否配对\n}",
     """function isValid(s) {
  const pairs = { ')': '(', ']': '[', '}': '{' };
  const st = [];
  for (const ch of s) {
    if (ch === '(' || ch === '[' || ch === '{') st.push(ch);
    else {
      if (st.pop() !== pairs[ch]) return false;
    }
  }
  return st.length === 0;
}""",
     [["()[]{}", True], ["(]", False], ["([{}])", True], ["(", False]]),

    (9, "最大子数组和", "能用 Kadane 算法在 O(n) 内求连续子数组最大和",
     ["D2.8.1.001"], "https://en.wikipedia.org/wiki/Maximum_subarray_problem",
     "实现 maxSubArray(nums)：返回非空连续子数组的最大和。",
     "maxSubArray", "function maxSubArray(nums) {\n  // TODO：Kadane——维护以当前元素结尾的最大和\n}",
     """function maxSubArray(nums) {
  let best = nums[0], cur = nums[0];
  for (let i = 1; i < nums.length; i++) {
    cur = Math.max(nums[i], cur + nums[i]);
    best = Math.max(best, cur);
  }
  return best;
}""",
     [[[-2, 1, -3, 4, -1, 2, 1, -5, 4], 6],
      [[1], 1],
      [[-3, -1, -2], -1]]),

    (9, "无重复最长子串", "能用滑动窗口 + 哈希求无重复字符的最长子串长度",
     ["D2.7.1.001"], "https://en.wikipedia.org/wiki/Longest_substring_without_repeating_characters",
     "实现 lengthOfLongestSubstring(s)：返回不含重复字符的最长子串长度。",
     "lengthOfLongestSubstring", "function lengthOfLongestSubstring(s) {\n  // TODO：滑动窗口，用 Map 记录字符最近下标\n}",
     """function lengthOfLongestSubstring(s) {
  const last = new Map();
  let left = 0, best = 0;
  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    if (last.has(ch) && last.get(ch) >= left) left = last.get(ch) + 1;
    last.set(ch, i);
    best = Math.max(best, i - left + 1);
  }
  return best;
}""",
     [["abcabcbb", 3], ["bbbbb", 1], ["pwwkew", 3], ["", 0]]),
]


def main() -> None:
    kps = []
    counters = {}
    for idx, (ch, title, stmt, prereqs, src, prompt, entry, template, answer, cases) in enumerate(PROBLEMS):
        counters[ch] = counters.get(ch, 0) + 1
        kp_id = "D2.%d.%d.001" % (ch, counters[ch])
        # 每项形如 [arg1, arg2, ..., expect]：前面是调用实参，最后一个是期望值。
        # 解包成 args 数组（单参数时 args 长度为 1，保持「一个参数」语义不摊平）。
        tests = [
            {"name": "用例 %d" % (i + 1), "args": c[:-1], "expect": c[-1]}
            for i, c in enumerate(cases)
        ]
        kps.append({
            "kp_id": kp_id,
            "domain_path": "D2 数据结构与算法",
            "title": title,
            "statement": stmt,
            "target_level": 4,
            "difficulty": 3,
            "prerequisites": prereqs,
            "source_ref": src,
            "sort_order": 100 + idx,
            "cards": [{
                "type": "C10",
                "question": prompt,
                "answer": answer,
                "explanation": "参考解已通过全部用例。判题时会真实运行你的实现，逐条比对返回值的 JSON。",
                "difficulty": 3,
                "extra": {
                    "code_template": template,
                    "code_entry": entry,
                    "test_cases": tests,
                },
            }],
        })

    pkg = {
        "schema_version": 1,
        "package_id": "D2-code-v1",
        "knowledge_points": kps,
    }
    out = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                        "app", "src", "main", "assets", "content", "d2-code-v1.json"))
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote %s : %d KP / %d cards" % (out, len(kps), sum(len(k["cards"]) for k in kps)))


if __name__ == "__main__":
    main()