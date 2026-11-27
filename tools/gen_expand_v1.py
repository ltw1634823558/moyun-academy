#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P19-C 内容扩量：D3 工程实践 / D6 大模型对齐与推理 两章新增（各 24 KP）。

对齐 ContentValidator 约束：
  - schema_version=1，包内 DAG 自洽（前置只引用本包内 kp_id）
  - 每 KP 1 张 C1 单选，4 选项、恰好 1 个正确项、选项文本互不相同
  - source_ref 全部权威公开 URL，题干全库不重复

用法：python tools/gen_expand_v1.py
输出：app/src/main/assets/content/d3-practice-v1.json, d6-alignment-v1.json
"""
import json
import os

# (标题, 能力描述, 前置序号列表(同章内 1-based), source_url, 题干, 正确项, 三个干扰项, 解析)
D3_PRACTICE = [
    ("Git 分支的本质", "能说明分支只是指向提交对象的可变指针",
     [], "https://git-scm.com/book/en/v2/Git-Branching-Branches-in-a-Nutshell",
     "Git 中一个分支（branch）本质上是什么？",
     "指向某个提交对象的可变指针",
     ["独立复制的完整代码目录", "一个压缩归档文件", "数据库中的一张独立表"],
     "Git 分支只是一个记录提交哈希的引用（ref）。创建分支几乎零成本，因为它不复制任何文件内容。"),
    ("Git merge 与 rebase 的区别", "能说明合并保留分叉历史、变基重写历史",
     [1], "https://git-scm.com/book/en/v2/Git-Branching-Rebasing",
     "相比 merge，rebase 的核心行为与代价是？",
     "把当前分支的提交在目标分支上重放，历史变线性，但提交哈希被重写",
     ["把两个分支的历史原样合并，产生新的合并提交", "只复制文件内容，不改变任何提交记录",
      "删除目标分支的所有旧提交"],
     "merge 保留分叉并生成合并提交；rebase 把提交逐个重放到新基底，得到线性历史，代价是**哈希全变**，已推送的公共分支上变基会影响他人。"),
    ("pull request 的审查价值", "能说明代码评审在协作中的位置",
     [2], "https://docs.github.com/en/pull-requests",
     "代码评审（Pull/Merge Request）最主要的工程价值是？",
     "在合并前由他人检查正确性、可维护性与风险",
     ["自动生成全部单元测试", "替代持续集成流水线", "把代码直接部署到生产环境"],
     "评审是人工质量关口，关注逻辑正确、边界处理、可读性与风险；它不能替代自动化测试，二者是互补关系。"),
    ("单元测试的隔离性", "能说明单元测试不应依赖外部服务与时序",
     [3], "https://en.wikipedia.org/wiki/Unit_testing",
     "好的单元测试最应具备的特征是？",
     "快速、可重复、不依赖外部网络或数据库",
     ["必须覆盖全部集成路径", "必须连接真实生产数据库", "必须在夜间批量运行"],
     "单元测试针对单个逻辑单元，追求毫秒级与确定性；依赖网络/数据库会让它变慢且不稳定，那属于集成测试范畴。"),
    ("测试金字塔", "能说明单元多、集成中、端到端少的比例",
     [4], "https://martinfowler.com/articles/practical-test-pyramid.html",
     "测试金字塔建议的分布是？",
     "大量单元测试、适量集成测试、少量端到端测试",
     ["大量端到端测试、少量单元测试", "全部使用端到端测试覆盖",
      "只写集成测试，不写单元测试"],
     "端到端测试慢且脆弱，成本高；单元测试快而精准。金字塔结构让大多数缺陷在最便宜的那层被发现。"),
    ("CI 的核心目标", "能说明持续集成的价值在于尽早发现集成缺陷",
     [5], "https://en.wikipedia.org/wiki/Continuous_integration",
     "持续集成（CI）最核心的价值是？",
     "让每次提交都自动构建并跑测试，尽早暴露集成问题",
     ["自动编写业务代码", "减少开发人员数量", "替代代码评审"],
     "CI 把「集成」从阶段末的大动作变成每次提交的小动作，缺陷在引入后几分钟内就被发现，修复成本最低。"),
    ("日志与指标的区别", "能区分结构化日志与聚合指标各自的用途",
     [6], "https://en.wikipedia.org/wiki/Observability_(software)",
     "排查「某个具体请求为什么失败」时，最有用的通常是？",
     "带请求标识的结构化日志",
     ["CPU 使用率的分钟级平均值", "一周的构建数量统计", "代码总行数"],
     "指标适合看趋势与告警（如错误率上升），但定位单次失败需要日志里的具体上下文。二者结合才是可观测性。"),
    ("幂等性的工程意义", "能说明重试安全依赖幂等",
     [7], "https://en.wikipedia.org/wiki/Idempotence",
     "接口设计为幂等的主要好处是？",
     "网络超时后可以安全重试，不会产生重复副作用",
     ["可以省略所有参数校验", "不再需要数据库事务", "响应速度必然更快"],
     "分布式环境下超时无法区分「请求没到」与「响应丢了」，幂等让重试成为安全操作，是可靠性的基础。"),
    ("事务的 ACID", "能说出原子性/一致性/隔离性/持久性含义",
     [], "https://en.wikipedia.org/wiki/ACID",
     "ACID 中的「隔离性（Isolation）」指的是？",
     "并发事务之间互不干扰，中间状态对其他事务不可见",
     ["事务要么全做要么全不做", "数据在断电后不会丢失",
      "事务执行前后数据库约束都成立"],
     "原子性=全或无；一致性=约束保持；隔离性=并发不可见中间态；持久性=提交后落盘。四项各管一件事。"),
    ("隔离级别的权衡", "能说明隔离级别越高并发越差",
     [9], "https://en.wikipedia.org/wiki/Isolation_(database_systems)",
     "把数据库隔离级别从读已提交提高到可重复读，主要代价是？",
     "并发性能下降（更多锁或版本检查）",
     ["数据一定会丢失", "事务不再支持回滚", "索引自动失效"],
     "隔离靠锁或 MVCC 实现，级别越高要维护的可见性约束越严，并发冲突与开销上升。这是正确性与吞吐的经典权衡。"),
    ("索引为什么能加速查询", "能说明 B+ 树索引把全表扫描降为对数级查找",
     [9], "https://en.wikipedia.org/wiki/Database_index",
     "为高频查询字段建立 B+ 树索引后，查询变快的主要原因是？",
     "把 O(n) 的全表扫描降为 O(log n) 的树查找",
     ["把数据压缩得更小", "让硬盘转速提高", "自动并行执行所有查询"],
     "B+ 树层级少、节点扇出大，定位一行只需几次磁盘页读取；代价是写入时要维护索引，且占用额外空间。"),
    ("索引失效的常见情形", "能说明对索引列做函数运算会导致无法走索引",
     [11], "https://en.wikipedia.org/wiki/Database_index",
     "下列哪种写法最容易让索引用不上？",
     "在索引列上套函数，如 WHERE YEAR(created_at) = 2024",
     ["WHERE id = 100", "WHERE status = 1 AND id > 50", "ORDER BY id DESC"],
     "索引按列的原始值排序，一旦对列套函数，就无法用索引的有序性定位，退化为逐行计算。改写为范围条件可恢复索引。"),
    ("N+1 查询问题", "能识别循环里查数据库导致的查询放大",
     [12], "https://en.wikipedia.org/wiki/Lazy_loading",
     "「N+1 查询问题」指的是？",
     "查出 N 条主记录后，又对每条记录各发一次查询",
     ["一次查询返回 N+1 行数据", "索引比数据多一层", "事务嵌套了一层"],
     "典型场景是列表页逐条查关联数据：1 次主查询 + N 次子查询。应改为批量查询（IN）或联表一次取回，把 N+1 降到 2 次。"),
    ("缓存穿透与布隆过滤器", "能说明不存在的键反复穿透缓存打到数据库",
     [13], "https://en.wikipedia.org/wiki/Bloom_filter",
     "大量请求查询「根本不存在的 key」导致缓存形同虚设，这个现象叫？",
     "缓存穿透",
     ["缓存雪崩", "缓存击穿", "缓存预热"],
     "穿透=查不存在的数据，缓存永远不命中；雪崩=大量 key 同时过期；击穿=单个热点 key 过期瞬间涌入。布隆过滤器可快速判定「一定不存在」。"),
    ("缓存雪崩的成因", "能说明大量 key 同时失效会压垮后端",
     [14], "https://en.wikipedia.org/wiki/Cache_stampede",
     "大量缓存 key 在同一时刻集中过期，最直接的后果是？",
     "请求同时涌向数据库，可能压垮后端",
     ["缓存服务器磁盘写满", "所有数据立即损坏", "索引自动重建"],
     "集中过期会让缓存层瞬间失去拦截作用。常见缓解：过期时间加随机抖动、多级缓存、互斥重建热点 key。"),
    ("消息队列削峰", "能说明队列把瞬时高峰摊平为可控速率",
     [6], "https://en.wikipedia.org/wiki/Message_queue",
     "用消息队列「削峰」的本质是？",
     "把瞬时高并发请求排队，让消费端按自身能力处理",
     ["永久丢弃超出的请求", "让生产端等待消费者完成", "把同步调用改成广播"],
     "生产者快速写入队列即返回，消费者按固定速率消费，峰值被摊平成平缓曲线；代价是引入延迟与最终一致性。"),
    ("幂等消费与重复消息", "能说明至少一次投递需要消费端去重",
     [16], "https://en.wikipedia.org/wiki/Idempotence",
     "消息队列保证「至少投递一次」时，消费端必须做什么？",
     "实现幂等或去重，避免同一条消息被重复处理",
     ["假设消息绝不会重复", "关闭所有重试", "让生产者只发一次"],
     "至少一次语义下重复不可避免（超时重发），因此消费逻辑要么天然幂等，要么用去重表/消息 ID 判重。"),
    ("容器与虚拟机的隔离层次", "能说明容器共享内核、虚拟机隔离内核",
     [], "https://en.wikipedia.org/wiki/OS-level_virtualization",
     "容器与虚拟机在隔离方式上最本质的区别是？",
     "容器共享宿主内核，虚拟机各自运行独立内核",
     ["容器必须运行在虚拟机里", "虚拟机的启动速度更快",
      "容器无法做资源限制"],
     "容器用命名空间与 cgroups 在进程级隔离，启动快、开销小；虚拟机通过 Hypervisor 虚拟出完整硬件与内核，隔离更强但更重。"),
    ("Docker 镜像的分层复用", "能说明镜像分层让相同层被缓存与共享",
     [18], "https://docs.docker.com/storage/storagedriver/",
     "Dockerfile 里把「安装依赖」放在「复制源码」之前，主要收益是？",
     "改源码时依赖层仍命中缓存，构建更快",
     ["镜像体积一定更小", "容器运行速度更快", "自动完成单元测试"],
     "镜像按层缓存，某层变化会让其后所有层失效。把变化频率低的依赖前置，能让高频变化（源码）只重建最后一层。"),
    ("环境变量管理配置", "能说明配置与代码分离、密钥不入库",
     [19], "https://12factor.net/config",
     "把数据库密码写进代码仓库的主要风险是？",
     "密钥随代码扩散到所有副本与历史提交，泄露面极大",
     ["程序启动会变慢", "数据库无法建立连接", "编译器会报错"],
     "配置应与代码分离，密钥通过环境变量或密钥管理服务注入。一旦进仓库，即使删除文件，历史提交里依然可被检出。"),
    ("代码评审中的小步提交", "能说明小而聚焦的改动用好审查、易回滚",
     [3], "https://google.github.io/eng-practices/review/",
     "把一个大改动拆成多个小提交，最实在的收益是？",
     "易于审查、便于定位问题与单独回滚",
     ["可以让测试自动通过", "能减少代码总行数", "不需要写提交说明"],
     "小改动上下文少，评审者能真正读懂；出问题时能精确定位并单独回退，而不是整块回滚。"),
    ("可观测性的三大支柱", "能说出日志/指标/链路追踪各自作用",
     [7], "https://en.wikipedia.org/wiki/Observability_(software)",
     "分布式系统中「链路追踪（tracing）」主要解决什么问题？",
     "还原一次请求跨多个服务的完整调用路径与耗时",
     ["统计代码覆盖率", "压缩日志体积", "替代单元测试"],
     "日志看单点细节、指标看整体趋势、追踪看请求在服务间的流转。微服务下缺了追踪，很难定位是哪一跳变慢或报错。"),
    ("回归测试的取舍", "能说明回归测试覆盖历史缺陷防止复发",
     [5], "https://en.wikipedia.org/wiki/Regression_testing",
     "修完一个缺陷后补一条针对性测试，主要防的是？",
     "同一个缺陷在后续改动中悄悄复发",
     ["让测试数量看起来更多", "提高编译速度", "减少代码行数"],
     "缺陷修复若无测试固化，重构或后续改动很容易重新引入。回归测试把「曾经错过」变成「以后不会再错」。"),
    ("技术债的显性与隐性", "能说明欠债要记入待办而非口头遗忘",
     [22], "https://en.wikipedia.org/wiki/Technical_debt",
     "对技术债最务实的管理方式是？",
     "显式记录、评估影响，并在计划中安排偿还",
     ["完全不承认存在技术债", "等系统彻底不可维护再重构",
      "用更多新功能覆盖旧问题"],
     "技术债本身不一定错（有时是合理取舍），危险的是**不可见**。记录并评估能让取舍保持可控，避免积累到无法偿还。"),
]


def build(package_id, domain_label, rows, start_chapter, out_name):
    kps = []
    ids = {}
    for i, (title, stmt, prereq_idx, src, q, right, wrongs, expl) in enumerate(rows):
        seq = i + 1
        kp_id = "%d.%d.001" % (0, 0)  # placeholder, replaced below
        kp_id = "{ch}.{seq}.001".format(ch=start_chapter, seq=seq)
        ids[seq] = kp_id
        prereqs = [ids[p] for p in prereq_idx]
        options = [{"id": chr(ord('A') + j), "text": t} for j, t in enumerate([right] + wrongs)]
        pos = (seq * 3 + 1) % 4
        opts = options[:]
        opts[pos], opts[0] = opts[0], opts[pos]
        kps.append({
            "kp_id": kp_id,
            "domain_path": domain_label,
            "title": title,
            "statement": stmt,
            "target_level": 3,
            "difficulty": 3,
            "prerequisites": prereqs,
            "source_ref": src,
            "sort_order": 200 + i,
            "cards": [{
                "type": "C1",
                "question": q,
                "answer": right,
                "explanation": expl,
                "difficulty": 3,
                "extra": {"options": opts, "correct_ids": [opts[pos]["id"]]},
            }],
        })
    pkg = {"schema_version": 1, "package_id": package_id, "knowledge_points": kps}
    out = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                        "app", "src", "main", "assets", "content", out_name))
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote %s : %d KP" % (out_name, len(kps)))
    return kps


def main() -> None:
    build("D3-practice-v1", "D3 计算机基础", D3_PRACTICE, "D3.12", "d3-practice-v1.json")


if __name__ == "__main__":
    main()