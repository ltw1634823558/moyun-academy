#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P19-C 第三批（D6 部分）：大模型系统与推理 24 KP。新开 D6.24 章。

用法：python tools/gen_expand_d6c.py
输出：app/src/main/assets/content/d6-llm-systems-v1.json
"""
import json
import os

ROWS = [
    ("注意力机制的直观含义", "能说明注意力按相关性加权聚合信息", [],
     "https://en.wikipedia.org/wiki/Attention_(machine_learning)",
     "自注意力机制中「注意力权重」的直观含义是？",
     "每个位置对其他位置信息的关注程度，用于加权聚合",
     ["模型参数的数量", "输入 token 的长度", "输出的维度大小"],
     "注意力用 Query 与 Key 的相似度算出权重，再对 Value 加权求和。这让每个位置能直接获取任意距离的相关信息，突破 RNN 的顺序瓶颈。"),
    ("多头注意力的作用", "能说明多头并行关注不同子空间", [1],
     "https://en.wikipedia.org/wiki/Attention_(machine_learning)",
     "多头注意力（Multi-Head Attention）相比单头的主要好处是？",
     "在不同表示子空间并行学习多种关注模式",
     ["显著减少参数量", "让序列变短", "消除位置编码的必要性"],
     "每个头有独立的投影矩阵，可分别关注语法、指代、位置等不同关系，最后拼接。它是「多组视角」而非简单重复计算。"),
    ("位置编码的必要性", "能说明纯注意力本身无序信息", [1],
     "https://en.wikipedia.org/wiki/Transformer_(deep_learning_architecture)",
     "Transformer 为什么需要位置编码？",
     "自注意力对输入顺序不敏感，必须额外注入位置信息",
     ["为了减少显存占用", "为了支持更长序列", "为了让梯度不回传"],
     "注意力是集合式加权，打乱 token 顺序结果不变。位置编码把顺序信息嵌入表示，模型才能区分语序。"),
    ("LayerNorm 与 BatchNorm", "能区分按特征维与按批次维归一化", [1],
     "https://en.wikipedia.org/wiki/LayerNorm",
     "Transformer 通常使用 LayerNorm 而非 BatchNorm，主要原因是？",
     "LayerNorm 在单样本内归一化，不依赖批次统计，适合变长序列与小批量",
     ["LayerNorm 计算量更小", "BatchNorm 无法求导", "LayerNorm 不需要参数"],
     "NLP 中序列长度不一、batch 常较小，BatchNorm 的批次统计不稳定；LayerNorm 在每个样本的特征维上归一化，训练与推理行为一致。"),
    ("残差连接的作用", "能说明残差缓解深层网络梯度消失", [],
     "https://en.wikipedia.org/wiki/Residual_neural_network",
     "深层网络中引入残差连接（skip connection）主要解决？",
     "梯度难以回传导致的退化问题，让深层网络可训练",
     ["减少模型参数量", "加快数据加载", "消除过拟合"],
     "残差让梯度有一条恒等路径直接回传，深层网络不再因连乘而衰减。这也是 Transformer 能堆几十层的前提之一。"),
    ("Encoder 与 Decoder 的分工", "能说明编码器理解、解码器生成", [1],
     "https://en.wikipedia.org/wiki/Transformer_(deep_learning_architecture)",
     "原始 Transformer 中 Decoder 相比 Encoder 额外具备什么？",
     "掩码自注意力（只能看已生成部分）与对编码器输出的交叉注意力",
     ["更多的层数", "更大的词表", "不需要位置编码"],
     "Decoder 生成时必须防止看到未来 token，故用因果掩码；并通过交叉注意力读取 Encoder 的表示，实现「按原文生成译文」。"),
    ("自回归生成的过程", "能说明逐 token 生成并回填", [6],
     "https://en.wikipedia.org/wiki/Autoregressive_model",
     "自回归文本生成的基本循环是？",
     "生成一个 token → 拼接到输入 → 再次前向 → 直到结束符",
     ["一次性输出全部 token", "随机打乱后重排", "只生成第一个 token"],
     "每步都以全部已生成内容为条件预测下一个 token，因此生成 n 个 token 需要 n 次前向。这是推理慢的根源，也是 KV Cache 存在的原因。"),
    ("束搜索与贪心的取舍", "能说明 beam search 更优但更慢", [7],
     "https://en.wikipedia.org/wiki/Beam_search",
     "束搜索（beam search）相比贪心解码的取舍是？",
     "保留多个候选路径，通常质量更好但计算量与内存开销成倍增加",
     ["质量一定更好且更快", "只能用于图像任务", "不需要计算概率"],
     "贪心每步只取最优，容易陷入局部次优；beam 保留 top-k 候选，扩大搜索面。k 越大越可能找到好序列，但成本线性上升。"),
    ("采样策略与多样性", "能说明温度与 top-p 影响多样性", [7],
     "https://en.wikipedia.org/wiki/Large_language_model",
     "想让生成内容更有创意、更少重复，通常应？",
     "适度提高温度或放宽 top-p，增加采样随机性",
     ["把温度设为 0", "把 top-p 设为极小值", "固定随机种子"],
     "温度 0 是确定性贪心，稳定但呆板；提高温度与 top-p 让低概率词有机会被选中，多样性上升但可控性下降。需按场景权衡。"),
    ("上下文长度与注意力复杂度", "能说明标准注意力随长度平方增长", [1],
     "https://en.wikipedia.org/wiki/Attention_(machine_learning)",
     "标准自注意力的计算与内存复杂度随序列长度 n 如何增长？",
     "O(n²)",
     ["O(n)", "O(log n)", "O(n log n)"],
     "每个位置都要与所有位置算相似度，形成 n×n 注意力矩阵。这是长上下文昂贵的原因，也催生了稀疏/线性注意力、FlashAttention 等优化。"),
    ("FlashAttention 的优化点", "能说明分块计算减少显存读写", [10],
     "https://en.wikipedia.org/wiki/FlashAttention",
     "FlashAttention 主要通过什么手段加速注意力计算？",
     "分块（tiling）计算并在片上缓存中完成，减少显存读写次数",
     ["减少了注意力头数", "把精度降到 1 bit", "跳过了 softmax"],
     "它不是近似算法，结果与标准注意力等价，但通过 IO 感知的分块与重计算，把瓶颈从显存带宽转为计算，显著提升长序列速度。"),
    ("混合专家模型 MoE", "能说明每次只激活部分专家", [],
     "https://en.wikipedia.org/wiki/Mixture_of_experts",
     "混合专家模型（MoE）的核心思想是？",
     "每层有多个专家网络，路由器为每个 token 只激活其中少数几个",
     ["所有专家每次都参与计算", "专家数量越多越慢", "只有最后一层是专家"],
     "总参数量可以很大，但单次前向只走 top-k 个专家，因此计算量远小于同参数量的稠密模型。代价是显存占用高、路由与负载均衡复杂。"),
    ("模型并行与数据并行", "能区分切模型与切数据", [],
     "https://en.wikipedia.org/wiki/Distributed_computing",
     "数据并行（data parallel）训练多个 GPU 时，每个 GPU 上放的是？",
     "完整的模型副本，各自处理不同批次数据，再同步梯度",
     ["模型的一部分层", "不同的数据集但相同批次", "只有梯度"],
     "数据并行靠扩大有效 batch 提速，需 AllReduce 同步梯度；模型放不下一张卡时改用张量/流水线并行，把层或算子切开放在不同卡上。"),
    ("梯度累积的用途", "能说明小显存模拟大批次", [14],
     "https://en.wikipedia.org/wiki/Stochastic_gradient_descent",
     "显存装不下大 batch 时，梯度累积（gradient accumulation）的做法是？",
     "多次前向反向累积梯度，凑够等效批次后再更新一次参数",
     ["把 batch 直接减半", "降低模型精度", "跳过反向传播"],
     "累积 k 次小 batch 的梯度再统一更新，效果近似大 batch 训练，适合单卡显存受限的场景。"),
    ("混合精度训练", "能说明 fp16 计算 + fp32 主权重", [],
     "https://en.wikipedia.org/wiki/Mixed-precision_arithmetic",
     "混合精度训练通常的搭配是？",
     "用低精度（fp16/bf16）做前向反向计算，用 fp32 维护主权重并做梯度缩放",
     ["全部用 fp16 包括优化器状态", "全部用 fp64", "只在推理时降精度"],
     "低精度计算快且省显存，但直接更新易丢精度。保留 fp32 主权重 + loss scaling 可避免下溢，是业界标准做法。"),
    ("梯度裁剪的作用", "能说明限制梯度范数防爆炸", [16],
     "https://en.wikipedia.org/wiki/Gradient_clipping",
     "训练时做梯度裁剪（gradient clipping）主要防止？",
     "梯度爆炸导致参数一次更新过大、训练发散",
     ["梯度消失", "过拟合", "数据泄漏"],
     "按范数裁到阈值以内，可显著提升训练稳定性，在 RNN 与长序列任务里几乎是标配。它不解决梯度消失（那是另一类问题）。"),
    ("学习率预热", "能说明训练初期逐步升高学习率", [16],
     "https://en.wikipedia.org/wiki/Learning_rate",
     "训练初期使用学习率预热（warmup）的目的是？",
     "避免初始阶段参数剧烈更新导致训练不稳定",
     ["让模型一开始就收敛", "减少显存占用", "跳过前几层训练"],
     "训练早期梯度估计噪声大、参数离最优点远，直接大学习率易崩。先用小学习率热身再升到目标值，是常规配置。"),
    ("LoRA 推理时的合并", "能说明适配器权重可合并回基座", [1],
     "https://arxiv.org/abs/2106.09685",
     "推理时 LoRA 的适配器权重可以怎么处理？",
     "与基座权重相加合并，推理不再有额外开销",
     ["必须始终保持分离计算", "需要重新训练基座", "只能用于训练阶段"],
     "训练时 W + BA 分两步算；推理时可预先算 W' = W + BA，与原始模型完全同构，因此不影响推理速度。"),
    ("提示词的指令与数据分离", "能说明用分隔符区分指令和待处理内容", [],
     "https://owasp.org/www-project-top-10-for-large-language-model-applications/",
     "处理用户提供的长文本时，降低提示注入风险的做法之一是？",
     "用明确的分隔标记把「指令」与「待处理数据」隔开，并声明数据不具指令效力",
     ["把用户文本直接拼在指令后面", "让用户自己写系统提示", "关闭所有安全过滤"],
     "模型本身难以严格区分数据与指令，但清晰的分隔与显式声明能显著降低误从概率。真正安全还需权限最小化与输出校验。"),
    ("结构化输出的实现", "能说明用 JSON Schema 约束解码", [],
     "https://en.wikipedia.org/wiki/Large_language_model",
     "需要模型稳定输出合法 JSON，最可靠的工程做法是？",
     "使用受约束解码（如 JSON Schema 约束采样）而非仅靠提示词",
     ["在提示里写「请输出 JSON」就够了", "让模型自由发挥后正则修补", "把温度调到最大"],
     "提示词只能「请求」格式，约束解码则在采样阶段直接屏蔽非法 token，从机制上保证结构合法。"),
    ("工具调用的错误处理", "能说明要把执行结果回传形成循环", [21],
     "https://platform.openai.com/docs/guides/function-calling",
     "模型发起函数调用后，宿主程序执行失败，正确做法是？",
     "把错误信息作为工具结果回传给模型，让它决定重试或改变策略",
     ["直接向用户抛出异常", "忽略错误继续下一步", "自动重试无限次"],
     "工具调用的本质是循环：模型提出调用 → 宿主执行 → 结果（含错误）回传 → 模型继续推理。把错误也作为观察结果传回，模型才能自我修正。"),
    ("RAG 中重排序的价值", "能说明召回后精排提升相关性", [3],
     "https://en.wikipedia.org/wiki/Retrieval-augmented_generation",
     "RAG 流水线中在向量召回之后加一层「重排序（rerank）」的作用是？",
     "用更强的模型对候选做精细相关性打分，提升送入上下文的片段质量",
     ["加快召回速度", "减少向量维度", "替代生成模型"],
     "向量召回快但粗，重排序模型能看 query 与文档的交互，精度更高。代价是额外计算，因此只对少量候选做。"),
    ("评估生成质量的方法", "能说明自动指标与人工评估各有局限", [],
     "https://en.wikipedia.org/wiki/Evaluation_of_machine_translation",
     "评估生成式模型输出质量时，只看 BLEU/ROUGE 这类指标的主要问题是？",
     "它们基于词面重叠，与人类判断未必一致，语义等价但措辞不同的好答案会被低评",
     ["计算速度太慢", "只能用于图像", "无法处理中文"],
     "词面指标便宜可复现，但对生成任务常失真。实践中自动指标 + 人工抽检 + 任务级评测组合使用才可靠。"),
]


def main() -> None:
    kps, ids = [], {}
    chapter = "D6.24"
    for i, (title, stmt, prereq_idx, src, q, right, wrongs, expl) in enumerate(ROWS):
        seq = i + 1
        kp_id = "%s.%d.001" % (chapter, seq)
        ids[seq] = kp_id
        prereqs = [ids[p] for p in prereq_idx if p < seq]
        assert all(p != kp_id for p in prereqs), kp_id
        options = [{"id": chr(ord('A') + j), "text": t} for j, t in enumerate([right] + wrongs)]
        pos = (seq * 23 + 13) % 4
        opts = options[:]
        opts[pos], opts[0] = opts[0], opts[pos]
        kps.append({
            "kp_id": kp_id,
            "domain_path": "D6 人工智能",
            "title": title, "statement": stmt, "target_level": 3, "difficulty": 3,
            "prerequisites": prereqs, "source_ref": src, "sort_order": 900 + i,
            "cards": [{
                "type": "C1", "question": q, "answer": right, "explanation": expl, "difficulty": 3,
                "extra": {"options": opts, "correct_ids": [opts[pos]["id"]]},
            }],
        })
    pkg = {"schema_version": 1, "package_id": "D6-llm-systems-v1", "knowledge_points": kps}
    out = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                        "app", "src", "main", "assets", "content", "d6-llm-systems-v1.json"))
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote d6-llm-systems-v1.json : %d KP" % len(kps))


if __name__ == "__main__":
    main()