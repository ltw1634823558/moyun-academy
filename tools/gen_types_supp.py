"""题型补齐（已停用）：原用于给 D1/D4/D5/D7/D8 的 KP 批量补 C2/C4/C5 题。

停用原因
--------
本脚本产出的 1779 张卡（D1/D4/D5/D7/D8-TYPES-SUPP-V1）全部是模板套壳：

- C2：正确项就是 KP 的 statement 原文，三个干扰项是「X 在所有场景下都是最优选择」
  「X 不需要考虑边界情况」「X 与其他技术完全互斥」这类同构废话——不看题也能选对；
- C4：「{标题}的核心能力是____」，要填的是一整句能力目标，题干本身不构成问题；
- C5：配对题的干扰项直接叫「无关概念 X / Y」。

真机走查坐实：这类题在答题页一眼可辨，且解析恒为「正确项即关键结论」。
已从 assets 移除，BootstrapUseCase.SHIPPED_PACKAGES 同步删除登记。

保留脚本是作为「反面样本 + 闸门来源」：下方的 `looks_templated()` 用于识别同族
模板题，供 tools/audit_content.py 之类的内容体检复用。**不要重新运行生成逻辑**。

若将来确需补题，只能逐题人工编写或走 AI 出题质检链路（七题型结构闸门 +
来源锚点 + 人工抽检），不得再用模板批量套壳。
"""
import sys

sys.stdout.reconfigure(encoding='utf-8')

# 模板题特征：命中任一即视为套壳，不应该进入 assets。
TEMPLATE_MARKERS = (
    "在所有场景下都是最优选择",
    "不需要考虑边界情况",
    "与其他技术完全互斥",
    "无关概念 X",
    "无关概念 Y",
    "的核心能力是____",
)


def looks_templated(question: str, options: list[str]) -> bool:
    """判断一道题是否为同族模板套壳（供内容体检脚本复用）。"""
    if any(m in question for m in TEMPLATE_MARKERS):
        return True
    return any(any(m in opt for m in TEMPLATE_MARKERS) for opt in options)


if __name__ == "__main__":
    print(__doc__)
    print("本脚本已停用：不再生成内容。仅提供 looks_templated() 供体检脚本调用。")