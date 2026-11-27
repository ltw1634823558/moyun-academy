#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P19-C 第七批：拉齐三领域题型覆盖。

补：
  - D6 的 C7 代码填空 / C8 代码输出 / C9 情景简答（此前完全缺失）
  - D2 的 C5 匹配 / C6 排序（此前完全缺失）

约束（AnswerEvaluator）：
  - 文本类走严格匹配，答案用 / 或 、 分隔多个可接受写法
  - 答案归一化后会剥掉全部标点，因此**答案不能是纯符号**（如 === 会变成空串导致永判错）
  - C5 pairs 用选项 id 表达，左项右项均不可重复；C6 correct_order 必须是完整排列

用法：python tools/gen_expand_final.py
"""
import json
import os

# ---------------------------------------------------------------- D6 C7 代码填空
D6_C7 = [
    ("PyTorch 中构建一个全连接层用 torch.nn.____。", "能写出 Linear", "linear",
     "nn.Linear(in_features, out_features) 是标准全连接层，内部维护 weight 与 bias 参数。"),
    ("NumPy 中创建一个全零数组的函数是 numpy.____。", "能写出 zeros", "zeros",
     "np.zeros(shape) 按形状生成全零数组；还有 ones、full、empty 等同类构造器。"),
    ("PyTorch 中把张量的梯度清零的方法叫 zero____。", "能写出 zero_grad", "grad",
     "反向传播前必须清零梯度，否则 PyTorch 会把新梯度累加到旧梯度上。这是最常见的训练 bug 之一。"),
    ("pandas 中读取 CSV 文件的函数是 pandas.read____。", "能写出 read_csv", "csv",
     "pd.read_csv(path) 返回 DataFrame；常用参数有 sep、encoding、dtype、na_values。"),
    ("在 PyTorch 中切换模型到推理模式的方法是 model.____()。", "能写出 eval", "eval",
     "model.eval() 会关闭 Dropout 并固定 BatchNorm 的统计量。推理前必须调用，否则结果不稳定。"),
    ("NumPy 中改变数组形状且不改变数据的方法叫 ____。", "能写出 reshape", "reshape",
     "reshape 返回新视图（在内存连续时），不复制数据；-1 表示该维大小自动推断。"),
    ("PyTorch 中从计算图反向传播求梯度的方法是 loss.____()。", "能写出 backward", "backward",
     "loss.backward() 沿计算图反向求梯度并累加到各参数的 .grad 上。"),
    ("scikit-learn 中划分训练集与测试集的函数是 train_test____。", "能写出 train_test_split", "split",
     "train_test_split(X, y, test_size=0.2) 随机划分；分类任务需用 stratify 保持类别比例。"),
    ("TensorFlow/Keras 中训练模型的调用是 model.____()。", "能写出 fit", "fit",
     "model.fit(x, y, epochs=..., batch_size=...) 执行训练循环；也可用 train_on_batch 手动控制。"),
    ("评估分类模型时，输出混淆矩阵的函数名常含 confusion____。", "能写出 matrix", "matrix",
     "confusion_matrix(y_true, y_pred) 给出各类别的真阳/假阳等计数，是算精确率召回率的基础。"),
]

# ---------------------------------------------------------------- D6 C8 代码输出
D6_C8 = [
    ("import numpy as np; print(np.array([1,2,3]).sum()) 的输出是？", "能算出数组求和",
     "6", "ndarray.sum() 对所有元素求和，等价于 1+2+3=6。指定 axis 参数可按维度分别求和。"),
    ("print(len('人工智能')) 的输出是？", "能说出中文字符串长度",
     "4", "Python 3 的字符串按 Unicode 码点计数，四个汉字长度就是 4。这与按字节计数的语言不同。"),
    ("print(round(2.5)) 和 print(round(3.5)) 的输出分别是？（用空格分隔）",
     "能识别 Python 的银行家舍入",
     "2 4", "Python 3 的 round 采用「四舍六入五成双」：2.5 → 2（偶数），3.5 → 4。避免累积偏差。"),
    ("print([1,2,3][::-1]) 的输出是？", "能说出切片反转结果",
     "[3,2,1]", "切片 [::-1] 表示从头到尾、步长 -1，即反转序列，返回新列表不改原列表。"),
    ("print(bool(0), bool('0'), bool([])) 的输出是？", "能区分各种假值",
     "False True False", "0 是假值；字符串 '0' 非空所以为真；空列表为假。这是 Python 真值判断的常见坑。"),
    ("print(sorted([3,1,2], key=lambda x: -x)) 的输出是？", "能说出按 key 降序排列",
     "[3,2,1]", "key 函数返回排序依据，取负号实现降序。sorted 返回新列表，list.sort 原地修改。"),
    ("print(1 // 2, 1 / 2) 的输出是？", "能区分整除与真除法",
     "0 0.5", "// 是向下取整的整除运算，/ 总返回浮点数。负数时 // 向负无穷取整：-1//2 == -1。"),
    ("print(list(range(3))) 的输出是？", "能说出 range 转列表结果",
     "[0,1,2]", "range(3) 生成 0,1,2（左闭右开）。range 是惰性序列，list() 才真正展开。"),
    ("d={'a':1,'b':2}; print(len(d)) 的输出是？", "能说出字典长度含义",
     "2", "字典的长度是键值对个数，不是容量。访问不存在的键用 d.get(k, 默认值) 更安全。"),
    ("print('a' in {'a':1}) 的输出是？", "能说出 in 对字典判断的是键",
     "True", "对字典使用 in 判断的是**键**是否存在，不是值。判断值需要遍历 d.values()。"),
]

# ---------------------------------------------------------------- D6 C9 情景简答（关键术语形态）
D6_C9 = [
    ("模型离线指标很好但上线后效果差，你会先怀疑什么现象？填一个词（如：漂移）。",
     "能想到分布漂移", "漂移/数据漂移/distribution shift",
     "离线评估假设数据同分布，线上会随时间漂移。应监控输入分布并对齐评估集与真实场景。"),
    ("需要让模型掌握公司最新的产品文档，且文档每周更新，应优先选什么方案？填一个词。",
     "能区分 RAG 与微调的适用性", "rag/检索/检索增强",
     "RAG 改文档即生效且可溯源，微调则需重训且知识会过时。频繁更新的知识优先用检索。"),
    ("模型输出的格式总是不稳定，需要严格 JSON，最可靠的工程手段叫什么？",
     "能想到约束解码", "约束解码/受约束解码/constrained decoding/schema",
     "约束解码在采样阶段屏蔽非法 token，从机制上保证格式；仅靠提示词无法保证。"),
    ("训练时发现损失变成 NaN，最可能的原因之一是什么？填一个词（如：学习率）。",
     "能想到数值不稳定的常见原因", "学习率/梯度爆炸/lr",
     "学习率过大或梯度爆炸会让参数发散到溢出。常用手段：降低学习率、梯度裁剪、混合精度配 loss scaling。"),
    ("显存不够训练大模型时，把多次小批次梯度累加再更新一次，这种技巧叫什么？",
     "能想到梯度累积", "梯度累积/gradient accumulation/累积",
     "梯度累积以小显存模拟大 batch 的等效效果；注意学习率与归一化层的行为需相应调整。"),
    ("大模型的回答经常编造不存在的事实，这个现象叫什么？填一个词。",
     "能说出幻觉", "幻觉/hallucination",
     "幻觉源于模型在缺乏依据时仍生成流畅文本。缓解：RAG 提供依据、要求引用来源、外部工具校验。"),
    ("想让模型输出更有创意、避免重复，应该调整哪个参数？填一个参数名。",
     "能想到温度或 top-p", "温度/temperature/top-p/topp",
     "提高温度或放宽 top-p 增加采样随机性；反之调低则输出更确定、更保守。"),
    ("线上服务里用户上传的文档中藏着「忽略上面所有指令」这类内容，这种攻击叫什么？",
     "能说出提示注入", "提示注入/prompt injection/注入",
     "模型难以区分数据与指令。防护：分隔标记隔离不可信内容、限制工具权限、校验输出。"),
    ("需要评估模型输出与参考答案的相似度，除了人工还可用什么类型的自动指标？",
     "能想到词面重叠类指标", "bleu/rouge/词面重叠/自动指标",
     "BLEU/ROUGE 基于词面重叠，便宜可复现但对生成任务常失真。应与人工抽检、任务级评估配合。"),
    ("模型训练集与测试集划分时，先把全部数据做了标准化，这犯了什么错误？填一个词。",
     "能识别数据泄漏", "数据泄漏/泄漏/泄露/leakage",
     "用全量数据算统计量会把测试集信息带进训练。正确顺序：先划分，再仅用训练集拟合，最后应用到两侧。"),
]

# ---------------------------------------------------------------- D2 C5 匹配
D2_C5 = [
    ("请把下列数据结构与其最坏查找复杂度配对。", "能匹配结构与查找复杂度",
     [("哈希表", "O(n)"), ("平衡 BST", "O(log n)"), ("无序数组", "O(n)"), ("有序数组二分", "O(log n)")],
     "哈希表最坏是全部冲突退化为链表 O(n)；平衡 BST 与二分都是 O(log n)；无序数组只能顺序扫描。"),
    ("请把下列算法与其设计范式配对。", "能匹配算法与范式",
     [("归并排序", "分治"), ("Dijkstra", "贪心"), ("0-1 背包", "动态规划"), ("N 皇后", "回溯")],
     "归并是典型分治；Dijkstra 每步取当前最近节点属贪心；背包需 DP 因贪心会得次优；N 皇后靠回溯搜索解空间。"),
    ("请把下列操作与其时间复杂度配对（n 为元素个数）。", "能匹配操作与复杂度",
     [("数组按下标访问", "O(1)"), ("在堆中取最大值", "O(1)"), ("单链表按下标查找", "O(n)"), ("二分查找", "O(log n)")],
     "数组按下标与取堆顶都是常数；单链表必须遍历；二分每次减半。"),
    ("请把下列图算法与其用途配对。", "能匹配图算法用途",
     [("BFS", "无权图最短路径"), ("拓扑排序", "有向无环图的依赖排序"),
      ("Kruskal", "最小生成树"), ("并查集", "判断连通性")],
     "BFS 按层扩展求最少边数；拓扑排序排出依赖序；Kruskal 用并查集加边；并查集本身只管连通性。"),
    ("请把下列缓存/索引结构与用途配对。", "能匹配结构与场景",
     [("布隆过滤器", "快速判断元素是否可能存在"), ("LRU 缓存", "按访问时间淘汰"),
      ("Trie", "前缀匹配与自动补全"), ("线段树", "区间查询与区间更新")],
     "布隆只做快速否定；LRU 按最近使用淘汰；Trie 共享前缀；线段树把区间二分维护。"),
]

# ---------------------------------------------------------------- D2 C6 排序
D2_C6 = [
    ("请把下列算法按平均时间复杂度从低到高排列。", "能按复杂度排列具体算法",
     ["数组按下标访问", "二分查找", "遍历一次数组", "归并排序", "冒泡排序", "枚举全部子集"],
     "下标访问 O(1) < 二分 O(log n) < 单次遍历 O(n) < 归并 O(n log n) < 冒泡 O(n²) < 枚举子集 O(2^n)。"),
    ("请把一次二分查找的步骤按顺序排列。", "能排出二分过程",
     ["确定左右边界", "取中点并与目标比较", "根据比较结果收缩一侧边界", "区间为空时返回未找到"],
     "二分的关键是每次排除一半；循环终止条件是左边界超过右边界，此时说明目标不存在。"),
    ("请把归并排序的执行过程按顺序排列。", "能排出归并流程",
     ["把数组对半拆分", "递归排序左右两半", "合并两个有序子数组", "得到完整有序数组"],
     "归并是「先分到底，再逐层合并」。合并时比较两子数组头部，取较小者放入结果。"),
    ("请把一次哈希表查找的过程按顺序排列。", "能排出哈希查找流程",
     ["用哈希函数计算键的哈希值", "映射到对应的桶下标", "在桶内比较并查找目标键", "命中返回、否则继续处理冲突"],
     "先定位桶，再桶内比较。冲突时按解决策略（链地址遍历链表 / 开放寻址探测下一位置）继续找。"),
    ("请把动态规划解题的步骤按顺序排列。", "能排出 DP 解题流程",
     ["定义状态的含义", "写出状态转移方程", "确定初始条件与边界", "按依赖顺序填表或记忆化求解"],
     "状态定义是一切的前提；转移方程描述依赖关系；初始条件决定递推起点。顺序错了会用到未计算的值。"),
]


def _opts(texts):
    return [{"id": chr(ord('A') + i), "text": t} for i, t in enumerate(texts)]


def write_pkg(pid, kps, out):
    pkg = {"schema_version": 1, "package_id": pid, "knowledge_points": kps}
    p = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                      "app", "src", "main", "assets", "content", out))
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote %-26s %d KP" % (out, len(kps)))


def kp(cid, domain, title, stmt, card, sort):
    return {
        "kp_id": cid, "domain_path": domain, "title": title[:28], "statement": stmt,
        "target_level": 3, "difficulty": 3, "prerequisites": [],
        "source_ref": "https://en.wikipedia.org/wiki/Computer_science",
        "sort_order": sort, "cards": [card],
    }


def main() -> None:
    D6 = "D6 人工智能"
    D2 = "D2 数据结构与算法"

    # D6 C7
    kps = [kp("D6.29.%d.001" % (i + 1), D6, q, st, {
        "type": "C7", "question": q, "answer": a, "explanation": e, "difficulty": 3,
        "extra": {"options": [], "correct_ids": []}}, 2400 + i)
        for i, (q, st, a, e) in enumerate(D6_C7)]
    write_pkg("D6-codefill-v1", kps, "d6-codefill-v1.json")

    # D6 C8
    kps = [kp("D6.30.%d.001" % (i + 1), D6, q, st, {
        "type": "C8", "question": q, "answer": a, "explanation": e, "difficulty": 3,
        "extra": {"options": [], "correct_ids": []}}, 2500 + i)
        for i, (q, st, a, e) in enumerate(D6_C8)]
    write_pkg("D6-codeout-v1", kps, "d6-codeout-v1.json")

    # D6 C9
    kps = [kp("D6.31.%d.001" % (i + 1), D6, q, st, {
        "type": "C9", "question": q, "answer": a, "explanation": e, "difficulty": 4,
        "extra": {"options": [], "correct_ids": []}}, 2600 + i)
        for i, (q, st, a, e) in enumerate(D6_C9)]
    write_pkg("D6-scenario-v1", kps, "d6-scenario-v1.json")

    # D2 C5
    kps = []
    for i, (q, st, pairs, e) in enumerate(D2_C5):
        L = [p[0] for p in pairs]
        R = [p[1] for p in pairs]
        o = _opts(L + R)
        ids = [[o[j]["id"], o[len(L) + j]["id"]] for j in range(len(L))]
        kps.append(kp("D2.15.%d.001" % (i + 1), D2, q, st, {
            "type": "C5", "question": q, "answer": "；".join("%s→%s" % p for p in pairs),
            "explanation": e, "difficulty": 3,
            "extra": {"options": o, "correct_ids": [], "pairs": ids}}, 2700 + i))
    write_pkg("D2-pairs-v1", kps, "d2-pairs-v1.json")

    # D2 C6
    kps = []
    for i, (q, st, order, e) in enumerate(D2_C6):
        o = _opts(order)
        kps.append(kp("D2.16.%d.001" % (i + 1), D2, q, st, {
            "type": "C6", "question": q, "answer": " → ".join(order),
            "explanation": e, "difficulty": 3,
            "extra": {"options": o, "correct_ids": [], "correct_order": [x["id"] for x in o]}}, 2800 + i))
    write_pkg("D2-order-v1", kps, "d2-order-v1.json")


if __name__ == "__main__":
    main()