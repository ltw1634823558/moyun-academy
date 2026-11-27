#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P27 检定解锁·D3 批次 D：d3-mixed（D3.6）+ d3-subjective（D3.7）+ d3-pairs（D3.8）
+ d3-pairs2（D3.15）+ d3-codefill2（D3.16）共 36 个 KP 的第二张卡。
用法：python tools/gen_supp_d3d.py
"""
import json
import os

C3 = [
    ("D3.6.4.001", "「不可重复读」指同一事务内两次读同一行得到不同结果（其间被其他事务修改）。", "T",
     "可重复读级别专门防它；幻读是「同条件两次查询行数不同」，是另一个异常。"),
    ("D3.7.2.001", "Dockerfile 的 FROM 指令指定基础镜像，RUN 在构建阶段执行命令并生成新层。", "T",
     "RUN 与 CMD 的区别：RUN 是构建时执行，CMD 是容器启动时的默认命令。"),
    ("D3.7.3.001", "数组方法 map 对每个元素执行回调并返回新数组，不修改原数组。", "T",
     "forEach 无返回值、filter 按条件过滤、map 一一映射；三个方法都不改原数组。"),
    ("D3.7.6.001", "联合索引 (a, b, c) 在查询条件只给出 b 时通常无法命中该索引。", "T",
     "最左前缀原则：必须从最左列开始连续匹配；跳过 a 只查 b，索引用不上。"),
    ("D3.8.2.001", "HTTP 状态码 301 表示资源永久重定向。", "T",
     "302 是临时重定向；301 会被浏览器/搜索引擎缓存，换域名常用。"),
    ("D3.8.4.001", "TCP 四次挥手中，被动关闭方可能把 ACK 与 FIN 分两次发送（半关闭状态）。", "T",
     "被动方可能还有数据要发，先 ACK 再 FIN；这就是挥手要四次而握手只要三次的原因。"),
    ("D3.8.6.001", "线上故障处理应先止血（回滚/降级/限流），再定位根因，最后复盘。", "T",
     "先保业务再查案；带着故障现场的观测数据查，比事后猜有效得多。"),
    ("D3.15.1.001", "快速排序的平均时间复杂度是 O(n log n)，最坏是 O(n²)。", "T",
     "随机化枢轴可把最坏概率压到极低；归并/堆排序最坏仍 O(n log n)。"),
    ("D3.15.3.001", "OPT（最佳置换）算法缺页最少，但需要预知未来访问序列，只能作为对比基准。", "T",
     "实际系统用 LRU/CLOCK 等近似；OPT 给出理论下界。"),
    ("D3.15.5.001", "临界区是同一时刻只允许一个线程进入的代码段。", "T",
     "互斥锁、信号量、CAS 都是为了让临界区安全；临界区越短并发越好。"),
    ("D3.15.6.001", "TCP 关闭连接时，主动关闭方发完 FIN 后仍可接收对方数据，进入半关闭。", "T",
     "shutdown(WR) 就是半关闭：写方向关闭、读方向仍通；FIN 只表示「我没话说了」。"),
    ("D3.15.8.001", "当 n 充分大时，复杂度满足 O(log n) < O(n) < O(n log n) < O(n²)。", "T",
     "增长量级排序是选型直觉的底座：能 O(n) 就别 O(n²)，先看量级再抠常数。"),
    ("D3.15.10.001", "系统调用通过陷入（trap）指令从用户态切换到内核态执行。", "T",
     "陷入前参数放入约定寄存器/栈，内核校验参数合法性再代为执行。"),
    ("D3.16.2.001", "JavaScript 的 let 声明具有块级作用域，var 只有函数作用域。", "T",
     "let/const 不存在变量提升到可用的问题（TDZ），for 循环计数用 let 才能正确闭包。"),
    ("D3.16.4.001", "CSS 中 text-align: center 让元素内的行内内容水平居中。", "T",
     "块级元素自身居中要用 margin: 0 auto 或 flex；text-align 只管内容。"),
    ("D3.16.6.001", "git switch -c 新分支名 可以创建并切换到新分支（git checkout -b 亦可）。", "T",
     "switch/restore 是新命令，语义比 checkout 专一；checkout 同时管分支与工作区恢复。"),
    ("D3.16.9.001", "HTTP 状态码 500 表示服务器内部错误。", "T",
     "5xx 全是服务端侧问题；500 是兜底「服务端炸了」，502/503/504 有更具体语义。"),
    ("D3.16.11.001", "Python 内置函数 len() 返回列表、字符串、字典等的长度。", "T",
     "对自定义对象需实现 __len__ 魔法方法才能被 len() 作用。"),
]

C1 = [
    ("D3.6.2.001", "HTTP 5xx 状态码表示什么？",
     "A", ["服务器端错误", "客户端错误", "重定向", "请求成功"],
     "5xx 是服务端炸了；4xx 是客户端请求的问题（404/403 等）。"),
    ("D3.6.10.001", "下列哪一项不是死锁的必要条件？",
     "A", ["可抢占", "互斥", "循环等待", "占有并等待"],
     "四个必要条件是互斥、占有并等待、不可剥夺、循环等待；「可抢占」反而破坏死锁。"),
    ("D3.7.1.001", "Spring 中把类声明为组件（交给容器管理）的常用注解是？",
     "A", ["@Component", "@Override", "@SuppressWarnings", "@FunctionalInterface"],
     "@Service/@Repository/@Controller 是 @Component 的特化；@Override 是 Java 语法注解。"),
    ("D3.7.5.001", "线上接口突然变慢，排查的第一步通常是什么？",
     "A", ["看监控定位瓶颈维度（CPU/IO/依赖耗时）", "先重启服务", "直接扩容机器", "立即回滚代码"],
     "先定位维度再动手；盲目重启/扩容会破坏现场，回滚也要以证据为前提。"),
    ("D3.8.1.001", "HTTPS 的默认端口是多少？",
     "A", ["443", "80", "22", "3306"],
     "80 是 HTTP、22 是 SSH、3306 是 MySQL；端口号是协议的常规约定。"),
    ("D3.8.3.001", "git clone 的作用是什么？",
     "A", ["把远程仓库完整复制一份到本地", "提交本地修改", "创建新分支", "查看工作区状态"],
     "clone 自带远程关联；后续 fetch/pull/push 都基于这个远程。"),
    ("D3.8.5.001", "SQL 的逻辑执行顺序是下列哪一个？",
     "A", ["FROM → WHERE → GROUP BY → HAVING → SELECT → ORDER BY", "SELECT → FROM → WHERE", "WHERE → FROM → SELECT", "ORDER BY → SELECT → WHERE"],
     "先定数据源再过滤分组，最后才是投影与排序——理解它才能解释「为什么 SELECT 里的别名 WHERE 不能用」。"),
    ("D3.15.2.001", "只在队尾追加、队首取出的数据结构是什么？",
     "A", ["队列", "栈", "二叉堆", "并查集"],
     "FIFO 是队列的定义；栈是同一端进出（LIFO）。"),
    ("D3.15.4.001", "把文件名映射到 inode 的文件系统结构是什么？",
     "B", ["超级块", "目录项（dentry）", "位图", "日志块"],
     "目录项存「名字 → inode 号」；超级块存文件系统全局元数据。"),
    ("D3.15.7.001", "浏览器输入 URL 并回车后，最先发生的是什么？",
     "A", ["DNS 把域名解析为 IP 地址", "TCP 四次挥手", "渲染 DOM 树", "执行页面 JavaScript"],
     "拿到 IP 才能建 TCP 连接、发 HTTP 请求，之后才解析渲染。"),
    ("D3.15.9.001", "进程从就绪态转为运行态的原因是什么？",
     "A", ["被调度器选中", "正在等待 I/O", "时间片用完", "收到终止信号"],
     "就绪队列排队 → 调度上 CPU；等 I/O 是转阻塞，时间片用完是回就绪。"),
    ("D3.16.1.001", "Python 中定义函数使用哪个关键字？",
     "A", ["def", "function", "func", "define"],
     "def 是 Python 的函数定义关键字，缩进体，支持默认参数与类型标注。"),
    ("D3.16.3.001", "Java 中所有类的直接或间接父类是什么？",
     "A", ["Object", "Class", "String", "Main"],
     "Object 是继承树根，equals/hashCode/toString 等定义在它上面。"),
    ("D3.16.5.001", "SQL 中给查询结果去重使用哪个关键字？",
     "A", ["DISTINCT", "UNIQUE", "DEDUP", "REMOVE"],
     "SELECT DISTINCT col 作用于结果行；UNIQUE 是约束，建唯一索引。"),
    ("D3.16.8.001", "Docker 构建镜像的清单文件默认名称是什么？",
     "A", ["Dockerfile", "docker.json", "image.yml", "Makefile"],
     "docker build 读取上下文里的 Dockerfile；-f 可显式指定别的文件名。"),
    ("D3.16.10.001", "Redis 中查询某个 key 剩余过期时间的命令是什么？",
     "A", ["TTL", "TIME", "LEN", "GET"],
     "TTL 返回剩余秒数（-1 永不过期、-2 不存在）；PTTL 毫秒精度。"),
    ("D3.16.12.001", "JavaScript 中表示严格相等（不做类型转换）的运算符是哪个？",
     "A", ["===", "==", "=", "!=="],
     "== 会做隐式类型转换（'1' == 1 为真）；=== 要求类型与值都相等。"),
]

C4 = [
    ("D3.16.7.001", "Linux 中让 tail 持续输出文件新增内容（追加模式）的选项是短横线加字母____。", "f",
     "tail -f file 常用于实时看日志；Ctrl+C 退出，轮转日志要用 -F。"),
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
    for kp, q, a, e in C4:
        supp.append({"kp_id": kp, "cards": [{
            "type": "C4", "question": q, "answer": a,
            "explanation": e, "difficulty": 2,
            "extra": {"options": [], "correct_ids": []},
        }]})
    return supp


def main():
    supp = build()
    pkg = {"schema_version": 1, "package_id": "D3-supp-d-v1",
           "knowledge_points": [], "card_supplements": supp}
    p = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                      "app", "src", "main", "assets", "content",
                                      "d3-supp-d-v1.json"))
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote d3-supp-d-v1.json  %d KP / %d cards"
          % (len(supp), sum(len(s["cards"]) for s in supp)))


if __name__ == "__main__":
    main()
