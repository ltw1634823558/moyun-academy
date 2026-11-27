# -*- coding: utf-8 -*-
"""生成混题型内容包（P3 多题型验证用）：C1 单选 / C2 多选 / C3 判断 / C4 填空。

约定：
- C1/C2/C3 用 extra.options + extra.correct_ids；
- C4 只用 answer（参考答案文本），options 为空；多个可接受写法用 / 分隔。
"""
import json, io, os

WIKI = "https://en.wikipedia.org/wiki/"
MDN = "https://developer.mozilla.org/zh-CN/docs/Web/HTTP/Status"

# (kp_id, title, statement, source, difficulty, [ (type, question, answer, options, correct_ids, explanation, difficulty) ])
KPS = [
    ("D3.6.1.001", "进程与线程的共享资源", "能说明线程共享进程的哪些资源、独享哪些", WIKI + "Thread_(computing)", 2, [
        ("C1", "同一进程内的多个线程默认共享下列哪项资源？",
         "堆内存与全局变量",
         ["堆内存与全局变量", "各自的栈空间", "各自的程序计数器", "各自的寄存器组"],
         ["A"], "同进程的线程共享地址空间（代码段、数据段、堆、打开的文件），但各自拥有独立的栈、寄存器和程序计数器。", 2),
        ("C3", "线程拥有自己独立的栈空间，但共享所属进程的地址空间。",
         "正确", ["正确", "错误"], ["A"],
         "每个线程有独立栈用于局部变量与调用链，但代码段、堆、全局变量等属于进程，所有线程共享。", 2),
    ]),
    ("D3.6.2.001", "HTTP 状态码归类", "能按 4xx 与 5xx 区分客户端/服务端错误", MDN, 2, [
        ("C2", "下列状态码中，属于 4xx（客户端错误）的有？",
         "400,401,404",
         ["400 Bad Request", "401 Unauthorized", "404 Not Found", "201 Created"],
         ["A", "B", "C"],
         "4xx 表示请求本身有问题：400 语义错误、401 未认证、404 资源不存在；201 属于 2xx 成功类。", 2),
    ]),
    ("D3.6.3.001", "TCP 与 UDP 的适用场景", "能按可靠性/时延需求选择传输层协议", WIKI + "User_Datagram_Protocol", 3, [
        ("C2", "下列场景中更适合使用 UDP 的有？",
         "实时音视频, DNS 查询, 在线游戏",
         ["实时音视频通话", "DNS 域名查询", "在线射击游戏的操作同步", "大文件可靠下载"],
         ["A", "B", "C"],
         "UDP 无连接、无重传，时延低，适合可容忍少量丢包的实时场景与短查询；大文件下载需要可靠有序传输，应使用 TCP。", 3),
        ("C4", "UDP 报文头固定长度为多少字节？",
         "8", [], [],
         "UDP 头固定 8 字节：源端口、目的端口、长度、校验和各 2 字节，因此开销极小。", 2),
    ]),
    ("D3.6.4.001", "隔离级别与并发异常", "能把脏读/不可重复读/幻读对应到隔离级别", WIKI + "Isolation_(database_systems)", 3, [
        ("C1", "「读已提交（Read Committed）」能够避免下列哪种异常？",
         "脏读",
         ["脏读", "不可重复读", "幻读", "死锁"],
         ["A"],
         "读已提交保证只能读到已提交数据，因此不会脏读；但同一事务内两次读可能不同（不可重复读），也可能出现幻读。", 3),
    ]),
    ("D3.6.5.001", "索引失效的常见场景", "能识别导致索引无法使用的写法", WIKI + "Database_index", 3, [
        ("C2", "下列写法中，可能导致索引失效的有？",
         "列上使用函数, 前导模糊匹配, 隐式类型转换",
         ["在索引列上使用函数，如 WHERE YEAR(created_at)=2026", "前导模糊匹配 LIKE '%abc'", "索引列与字符串比较时发生隐式类型转换", "对索引列做等值查询 WHERE id=1"],
         ["A", "B", "C"],
         "对列做函数运算、前导模糊匹配、隐式类型转换都会让优化器无法按索引有序性定位；而干净的等值查询正是索引最擅长的情况。", 3),
        ("C3", "对索引列使用 OR 连接一个无索引列，通常会导致该查询难以有效利用索引。",
         "正确", ["正确", "错误"], ["A"],
         "OR 两侧若一侧无法走索引，优化器往往退化为全表扫描；常见改法是拆成 UNION ALL 或为另一列补索引。", 3),
    ]),
    ("D3.6.6.001", "缓存穿透、击穿与雪崩", "能区分三种缓存问题的成因与对策", WIKI + "Cache_stampede", 3, [
        ("C3", "缓存穿透指查询本身不存在的数据，缓存不命中后请求直接落到数据库。",
         "正确", ["正确", "错误"], ["A"],
         "穿透是「数据根本不存在」，可用空值缓存或布隆过滤器拦截；击穿是热点 key 过期瞬间大量请求打库；雪崩是大量 key 同时过期。", 3),
        ("C4", "缓解缓存雪崩的常见做法之一，是给过期时间加上一个______值，避免同时失效。",
         "随机", [], [],
         "在基础 TTL 上加随机抖动，可把过期时刻打散，避免同一秒大量缓存失效形成雪崩。", 3),
    ]),
    ("D3.6.7.001", "常见服务的默认端口", "能记住 HTTP/HTTPS/SSH 的默认端口", WIKI + "List_of_TCP_and_UDP_port_numbers", 1, [
        ("C4", "HTTPS 的默认端口号是多少？",
         "443/HTTPS 端口", [], [],
         "HTTPS 默认 443，HTTP 默认 80，SSH 默认 22，MySQL 默认 3306。", 1),
        ("C1", "SSH 服务的默认端口是？",
         "22",
         ["21", "22", "23", "25"],
         ["B"],
         "SSH 默认 22；21 是 FTP 控制端口，23 是 Telnet，25 是 SMTP。", 1),
    ]),
    ("D3.6.8.001", "复杂度与数据结构操作", "能判断常见操作的时间复杂度", WIKI + "Hash_table", 3, [
        ("C4", "对有序数组做二分查找，其时间复杂度是？（写成 O(...) 形式）",
         "O(log n)/O(logn)/对数级", [], [],
         "二分查找每次把候选范围减半，比较次数约为 log2(n)，因此是 O(log n)。", 2),
        ("C2", "下列操作的平均时间复杂度为 O(1) 的有？",
         "哈希表查找, 数组按下标访问, 链表头插",
         ["哈希表按 key 查找", "数组按下标随机访问", "单链表头部插入", "有序数组二分查找"],
         ["A", "B", "C"],
         "哈希查找平均 O(1)，数组按下标访问 O(1)，链表头插 O(1)；二分查找是 O(log n)。注意哈希最坏情况会退化到 O(n)。", 3),
    ]),
    ("D3.6.9.001", "对称与非对称加密", "能区分两类算法与签名验签流程", WIKI + "Digital_signature", 3, [
        ("C3", "数字签名使用发送方私钥签名、接收方用发送方公钥验签。",
         "正确", ["正确", "错误"], ["A"],
         "私钥签名、公钥验签，既保证完整性也提供身份不可否认性；加密则是用对方公钥加密、对方私钥解密。", 3),
        ("C1", "下列属于对称加密算法的是？",
         "AES",
         ["AES", "RSA", "ECDSA", "Diffie-Hellman"],
         ["A"],
         "AES 是分组对称加密；RSA、ECDSA 是非对称算法，Diffie-Hellman 是密钥交换协议。", 2),
    ]),
    ("D3.6.10.001", "死锁的四个必要条件", "能列举并破坏死锁的必要条件", WIKI + "Deadlock", 3, [
        ("C2", "死锁的四个必要条件包括下列哪些？",
         "互斥, 占有并等待, 循环等待, 不可剥夺",
         ["互斥（资源独占）", "占有并等待", "循环等待", "资源可被抢占（可剥夺）"],
         ["A", "B", "C"],
         "四个条件是互斥、占有并等待、不可剥夺、循环等待；「资源可剥夺」正好与之相反，破坏它即可预防死锁（如允许抢占）。", 3),
    ]),
]


def build():
    kps = []
    cards_total = 0
    for order, (kp_id, title, statement, source, diff, cards) in enumerate(KPS, start=1):
        cs = []
        for (ctype, q, answer, options, correct_ids, exp, cd) in cards:
            cards_total += 1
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
            "sort_order": 300 + order,
            "cards": cs,
        })
    pkg = {"schema_version": 1, "package_id": "D3-mixed-v1", "knowledge_points": kps}
    out = os.path.join("app/src/main/assets/content/d3-mixed-v1.json")
    io.open(out, "w", encoding="utf-8").write(json.dumps(pkg, ensure_ascii=False, indent=2))
    from collections import Counter
    types = Counter(c[0] for k in KPS for c in k[5])
    print(f"{out}: KP={len(kps)} cards={cards_total} types={dict(types)}")


if __name__ == "__main__":
    build()
