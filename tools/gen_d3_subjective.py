# -*- coding: utf-8 -*-
"""生成主观/代码题型内容包（P3）：C7 代码填空、C8 代码输出、C9 情景简答，附 2 张 C4 填空。

说明：
- 这些题型没有选项，参考答案写在 `answer`，多个可接受写法用 / 分隔；
- C9 情景题参考答案是「要点式」，本地比对通常判不了等价表达，正是 AI 判定 / 自评降级的用武之地。
"""
import json, io, os

WIKI = "https://en.wikipedia.org/wiki/"
SPRING = "https://docs.spring.io/spring-framework/reference/web/webmvc.html"
MDN = "https://developer.mozilla.org/zh-CN/docs/Web/JavaScript/Reference/Global_Objects/Array/map"

KPS = [
    ("D3.7.1.001", "Spring 常用注解", "能写出声明 REST 控制器与基础镜像指令的注解/指令",
     SPRING, 2, [
         ("C7", "在 Spring Boot 中，用于声明一个 REST 控制器的注解是 @______。",
          "RestController/RestController()", [], [],
          "@RestController 等价于 @Controller + @ResponseBody，方法返回值直接序列化为响应体。", 2),
     ]),
    ("D3.7.2.001", "Dockerfile 基础指令", "能说出指定基础镜像与暴露端口的指令",
     WIKI + "Dockerfile", 2, [
         ("C7", "Dockerfile 中用于指定基础镜像的指令是 ______。",
          "FROM", [], [],
          "FROM 必须是 Dockerfile（多阶段构建的每个 stage 除外）的第一条有效指令，例如 FROM eclipse-temurin:21-jre。", 2),
     ]),
    ("D3.7.3.001", "JavaScript 数组 map", "能推断 map 的结果与原数组关系",
     MDN, 2, [
         ("C8", "console.log([1, 2, 3].map(x => x * 2)) 的输出是？",
          "[2,4,6]", [], [],
          "map 对每个元素应用回调并返回新数组，原数组不变，结果是 [2, 4, 6]。", 2),
     ]),
    ("D3.7.4.001", "SQL 聚合与 NULL", "能判断 COUNT 过滤结果与 NULL 的比较写法",
     WIKI + "Null_(SQL)", 3, [
         ("C8", "表 users 共 5 行，其中 status = 1 的有 3 行。SELECT COUNT(*) FROM users WHERE status = 1; 返回什么？",
          "3", [], [],
          "COUNT(*) 统计满足条件的行数，即 status=1 的 3 行；注意 COUNT(col) 会忽略该列为 NULL 的行，二者语义不同。", 2),
         ("C4", "SQL 中判断某列是否为空值，应使用 IS ______。",
          "NULL", [], [],
          "NULL 不能用 = 比较（NULL = NULL 结果为 UNKNOWN），必须用 IS NULL / IS NOT NULL。", 2),
     ]),
    ("D3.7.5.001", "线上接口变慢的排查顺序", "能按「监控→依赖→发布时间」定位性能回退",
     WIKI + "Performance_engineering", 4, [
         ("C9", "线上接口 P99 从 120ms 涨到 2s，你会按什么顺序排查？请写出前两步。",
          "先看监控定位是哪个环节变慢（应用/数据库/下游）/先确认最近是否有发布或配置变更", [], [],
          "要点：① 先量化定位（APM 火焰图/慢查询/线程池指标）判断是应用、数据库还是下游依赖；② 再对比发布时间与变更，回滚可疑改动。切忌凭猜测改代码。", 4),
     ]),
    ("D3.7.6.001", "联合索引与排序", "能按过滤列+排序列设计索引顺序",
     "https://dev.mysql.com/doc/refman/8.0/en/multiple-column-indexes.html", 4, [
         ("C9", "查询 WHERE user_id = ? ORDER BY created_at DESC LIMIT 20 很慢，你会怎么建索引？为什么？",
          "(user_id,created_at)/联合索引/user_id,created_at", [], [],
          "建联合索引 (user_id, created_at)：等值列在前、排序列在后，MySQL 可沿索引有序扫描直接取前 20 条，避免额外排序（Using filesort）。", 4),
     ]),
]


def build():
    kps = []
    total = 0
    for order, (kp_id, title, statement, source, diff, cards) in enumerate(KPS, start=1):
        cs = []
        for (ctype, q, answer, options, correct_ids, exp, cd) in cards:
            total += 1
            cs.append({
                "type": ctype,
                "question": q,
                "answer": answer,
                "explanation": exp,
                "difficulty": cd,
                "extra": {
                    "options": [{"id": chr(65 + i), "text": t} for i, t in enumerate(options)],
                    "correct_ids": correct_ids,
                },
            })
        kps.append({
            "kp_id": kp_id,
            "domain_path": "D3 计算机基础",
            "title": title,
            "statement": statement,
            "target_level": 3,
            "difficulty": diff,
            "prerequisites": [],
            "source_ref": source,
            "sort_order": 400 + order,
            "cards": cs,
        })
    pkg = {"schema_version": 1, "package_id": "D3-subjective-v1", "knowledge_points": kps}
    out = os.path.join("app/src/main/assets/content/d3-subjective-v1.json")
    io.open(out, "w", encoding="utf-8").write(json.dumps(pkg, ensure_ascii=False, indent=2))
    from collections import Counter
    types = Counter(c[0] for k in KPS for c in k[5])
    print(f"{out}: KP={len(kps)} cards={total} types={dict(types)}")


if __name__ == "__main__":
    build()
