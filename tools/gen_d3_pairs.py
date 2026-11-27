# -*- coding: utf-8 -*-
"""生成 C5 匹配 / C6 排序内容包（P3 卡型闭环）。

约定：
- C5：options 前半为左项、后半为右项；`extra.pairs` 用选项 id 表达 [[左,右],...]，不允许重复占用；
- C6：`extra.correct_order` 是全部选项 id 的一个排列。
"""
import json, io, os

WIKI = "https://en.wikipedia.org/wiki/"
MDN = "https://developer.mozilla.org/zh-CN/docs/Web/HTTP/Status"
GIT = "https://git-scm.com/docs"

KPS = [
    ("D3.8.1.001", "协议与默认端口对应", "能把 HTTP/HTTPS/SSH 与其默认端口配对",
     WIKI + "List_of_TCP_and_UDP_port_numbers", 1, [
         ("C5", "请把下列协议与其默认端口配对。",
          "HTTP→80；HTTPS→443；SSH→22",
          ["HTTP", "HTTPS", "SSH", "443", "80", "22"],
          ["A", "E"], ["B", "D"], ["C", "F"],
          "HTTP 默认 80、HTTPS 默认 443、SSH 默认 22；端口可改，但默认值决定了不带端口时的行为。", 1, None),
     ]),
    ("D3.8.2.001", "HTTP 状态码与含义", "能把常见状态码与语义配对",
     MDN, 2, [
         ("C5", "请把下列状态码与其含义配对。",
          "301→永久重定向；404→资源不存在；503→服务不可用",
          ["301", "404", "503", "资源不存在", "永久重定向", "服务不可用"],
          ["A", "E"], ["B", "D"], ["C", "F"],
          "301 是永久重定向（会被缓存），302 是临时；404 资源不存在；503 表示服务端暂时不可用，通常可重试。", 2, None),
     ]),
    ("D3.8.3.001", "Git 命令与作用", "能区分 rebase/revert/cherry-pick 的用途",
     GIT, 3, [
         ("C5", "请把下列 Git 命令与其主要作用配对。",
          "rebase→变基改写历史；revert→生成反向提交；cherry-pick→摘取指定提交",
          ["git rebase", "git revert", "git cherry-pick", "生成一条反向提交", "变基改写提交历史", "把指定提交摘到当前分支"],
          ["A", "E"], ["B", "D"], ["C", "F"],
          "rebase 重写历史（协作分支慎用）；revert 用新提交抵消旧提交，安全；cherry-pick 复制单个提交到当前分支。", 3, None),
     ]),
    ("D3.8.4.001", "TCP 三次握手的报文顺序", "能排出 SYN / SYN-ACK / ACK 的顺序",
     WIKI + "Transmission_Control_Protocol", 2, [
         ("C6", "请把 TCP 建立连接的报文按正确顺序排列。",
          "SYN → SYN-ACK → ACK",
          ["SYN", "ACK", "SYN-ACK"], [],
          "客户端先发 SYN（带初始序列号），服务端回 SYN-ACK（确认并带自己的序列号），客户端再发 ACK 确认。", 2,
          ["A", "C", "B"]),
     ]),
    ("D3.8.5.001", "SQL 逻辑执行顺序", "能排出 SELECT 查询的逻辑执行顺序",
     "https://dev.mysql.com/doc/refman/8.0/en/select.html", 4, [
         ("C6", "请把下列 SQL 子句按其逻辑执行顺序排列（从先到后）。",
          "FROM → WHERE → GROUP BY → SELECT → ORDER BY",
          ["SELECT", "FROM", "WHERE", "GROUP BY", "ORDER BY"], [],
          "逻辑顺序：FROM 取表 → WHERE 过滤行 → GROUP BY 分组 → SELECT 投影（含聚合）→ ORDER BY 排序。"
          "这也解释了为什么 WHERE 里不能用 SELECT 的别名，而 ORDER BY 可以。", 4,
          ["B", "C", "D", "A", "E"]),
     ]),
    ("D3.8.6.001", "线上故障处理顺序", "能按「定位→复现→变更→修复→验证」排序",
     WIKI + "Incident_management", 3, [
         ("C6", "线上接口大面积超时，请把处理步骤按合理顺序排列。",
          "定位变慢环节 → 复现问题 → 对比最近变更 → 上线修复 → 验证效果",
          ["验证修复效果", "定位变慢环节", "对比最近变更", "复现问题", "上线修复"], [],
          "先量化定位（监控/链路追踪）再复现，随后对比变更缩小范围，修复后必须验证；切忌未定位就重启或改代码。", 3,
          ["B", "D", "C", "E", "A"]),
     ]),
]


def build():
    kps = []
    total = 0
    for order, (kp_id, title, statement, source, diff, cards) in enumerate(KPS, start=1):
        cs = []
        for c in cards:
            ctype, q, answer, options = c[0], c[1], c[2], c[3]
            total += 1
            extra = {
                "options": [{"id": chr(65 + i), "text": t} for i, t in enumerate(options)],
                "correct_ids": [],
            }
            if ctype == "C5":
                exp, cd = c[7], c[8]
                extra["pairs"] = [list(p) for p in c[4:7]]
            else:
                exp, cd, order_ids = c[5], c[6], c[7]
                extra["correct_order"] = order_ids
            cs.append({
                "type": ctype, "question": q, "answer": answer,
                "explanation": exp, "difficulty": cd, "extra": extra,
            })
        kps.append({
            "kp_id": kp_id, "domain_path": "D3 计算机基础", "title": title,
            "statement": statement, "target_level": 3, "difficulty": diff,
            "prerequisites": [], "source_ref": source,
            "sort_order": 500 + order, "cards": cs,
        })
    pkg = {"schema_version": 1, "package_id": "D3-pairs-v1", "knowledge_points": kps}
    out = os.path.join("app/src/main/assets/content/d3-pairs-v1.json")
    io.open(out, "w", encoding="utf-8").write(json.dumps(pkg, ensure_ascii=False, indent=2))
    from collections import Counter
    types = Counter(c[0] for k in KPS for c in k[5])
    print(f"{out}: KP={len(kps)} cards={total} types={dict(types)}")


if __name__ == "__main__":
    build()
