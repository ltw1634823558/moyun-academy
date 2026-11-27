#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""生成 app/src/main/assets/art_manifest.json（设计方案 21A.3 / 21A.4 要求的元数据清单）。

设计文档要求每张图记录 `prompt / 生成模型 / seed / 生成日期`，便于风格复现与替换。
但现有 19 张图的 AI 生成参数**已不可考**（项目内没有任何记录）。

本脚本因此只记录两类信息：
  1. 客观可核实的事实：文件名、尺寸、色彩模式、字节数、sha256（用于确认换图前后是否真的变了）
  2. 主观归属（手工维护在 OWNERS 里，来自资源命名与代码引用关系）

对缺失的生成参数一律写 null 并在 note 里说明，绝不编造 seed/prompt。

用法：python tools/gen_art_manifest.py
"""
import hashlib
import json
import os

from PIL import Image

ROOT = os.path.normpath(os.path.join(os.path.dirname(__file__), ".."))
ART_DIR = os.path.join(ROOT, "app", "src", "main", "res", "drawable-nodpi")
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "art_manifest.json")

# 资产归属：从资源命名与代码引用关系推导，不是猜测
OWNERS = {
    "portrait_d3_net_urbannet_sr_01":  ("scholar_portrait", "D3", "sch_net"),
    "portrait_d3_os_scheduler_sr_01":  ("scholar_portrait", "D3", "sch_os"),
    "portrait_d3_arch_vonneumann_ur_01": ("scholar_portrait", "D3", "sch_arch"),
    "portrait_d6_llm_attention_ssr_01": ("scholar_portrait", "D6", "sch_llm"),
    "portrait_d6_ml_gradient_r_01":    ("scholar_portrait", "D6", "sch_ml"),
    "portrait_d6_agent_tooluse_ssr_01": ("scholar_portrait", "D6", "sch_agent"),
    "boss_d3_beast":    ("boss_portrait", "D3", "D3 忘忧兽（P9 旧档图复用）"),
    "boss_d3_scribe":   ("boss_portrait", "D3", "D3 迟滞客（P9 旧档图复用）"),
    "boss_d3_monk":     ("boss_portrait", "D3", "D3 紊乱煞（P9 旧档图复用）"),
    "boss_d3_judge":    ("boss_portrait", "D3", "D3 终焉判（P9 旧档图复用）"),
    "boss_d6_bias":     ("boss_portrait", "D6", "D6 偏差鬼（P9 旧档图复用）"),
    "boss_d6_gradient": ("boss_portrait", "D6", "D6 梯度妖（P9 旧档图复用）"),
    "boss_d6_attention": ("boss_portrait", "D6", "D6 注意力魔（P9 旧档图复用）"),
    "boss_d6_singularity": ("boss_portrait", "D6", "D6 奇点尊（P9 旧档图复用）"),
    "bg_battle_daiin":  ("background", None, "battle screen"),
    "bg_gacha_star":    ("background", None, "gacha screen"),
    "bg_light_mist":    ("background", None, "light mist backdrop"),
    "bg_result_dawn":   ("background", None, "result screen"),
    "fx_gold_burst":    ("vfx", None, "hit burst effect"),
    "texture_paper":    ("texture", None, "paper texture overlay"),

    # ---------- P38（2026-11-22）：AI 生成补齐（WorkBuddy ImageGen，水墨书院风格锚点）----------
    # 名士立绘 14 张（透明背景 WebP，768x1152）
    "portrait_d1_theory_turing_ur_01":   ("scholar_portrait", "D1", "sch_turing"),
    "portrait_d1_lang_python_sr_01":     ("scholar_portrait", "D1", "sch_python"),
    "portrait_d2_algo_divide_ssr_01":    ("scholar_portrait", "D2", "sch_algo"),
    "portrait_d2_graph_dijkstra_ur_01":  ("scholar_portrait", "D2", "sch_dijkstra"),
    "portrait_d2_tree_traverse_sr_01":   ("scholar_portrait", "D2", "sch_tree"),
    "portrait_d4_ui_style_sr_01":        ("scholar_portrait", "D4", "sch_weaver"),
    "portrait_d4_browser_render_ssr_01": ("scholar_portrait", "D4", "sch_browser"),
    "portrait_d5_api_contract_ssr_01":   ("scholar_portrait", "D5", "sch_api"),
    "portrait_d5_mq_cache_sr_01":        ("scholar_portrait", "D5", "sch_mq"),
    "portrait_d5_distributed_sr_01":     ("scholar_portrait", "D5", "sch_dist"),
    "portrait_d7_git_flow_r_01":         ("scholar_portrait", "D7", "sch_git"),
    "portrait_d7_ops_docker_sr_01":      ("scholar_portrait", "D7", "sch_ops"),
    "portrait_d8_websec_guard_ssr_01":   ("scholar_portrait", "D8", "sch_sec"),
    "portrait_d8_crypto_seal_sr_01":     ("scholar_portrait", "D8", "sch_crypto"),
    # P40 名士扩容 20→30（先贤 5 + 分支 5）
    "portrait_d8_info_shannon_ur_01":    ("scholar_portrait", "D8", "sch_shannon"),
    "portrait_d2_algoanalysis_knuth_ur_01": ("scholar_portrait", "D2", "sch_knuth"),
    "portrait_d7_unix_ritchie_ssr_01":   ("scholar_portrait", "D7", "sch_ritchie"),
    "portrait_d4_web_lee_ssr_01":        ("scholar_portrait", "D4", "sch_lee"),
    "portrait_d6_ai_mccarthy_ssr_01":    ("scholar_portrait", "D6", "sch_mccarthy"),
    "portrait_d4_comp_master_sr_01":     ("scholar_portrait", "D4", "sch_comp"),
    "portrait_d7_cicd_flow_sr_01":       ("scholar_portrait", "D7", "sch_ci"),
    "portrait_d2_list_beads_r_01":       ("scholar_portrait", "D2", "sch_beads"),
    "portrait_d6_llmeng_forge_sr_01":    ("scholar_portrait", "D6", "sch_forge"),
    "portrait_d8_privacy_guard_r_01":    ("scholar_portrait", "D8", "sch_privacy"),
    # BOSS 立绘 6 张（不透明 WebP，每领域 1 张全章共用）
    "boss_d1_indent_imp":   ("boss_portrait", "D1", "D1 chapter 1（缩进魅）"),
    "boss_d2_stack_imp":    ("boss_portrait", "D2", "D2 all chapters（栈底魅）"),
    "boss_d4_relayout_imp": ("boss_portrait", "D4", "D4 chapter 1（重排魅）"),
    "boss_d5_cache_imp":    ("boss_portrait", "D5", "D5 chapter 1（缓存魅）"),
    "boss_d7_rollback_imp": ("boss_portrait", "D7", "D7 chapter 1（回滚魅）"),
    "boss_d8_inject_imp":   ("boss_portrait", "D8", "D8 chapter 1（注入魅）"),
    # P41：D1/D4/D5/D7/D8 按守关者本名分档（名图一一对应）
    "boss_d1_type_nya":          ("boss_portrait", "D1", "D1 chapter 2（类型魇，P38 归档复用）"),
    "boss_d1_recursion_elder":   ("boss_portrait", "D1", "D1 chapter 3（递归叟，P38 归档复用）"),
    "boss_d1_compile_sha":       ("boss_portrait", "D1", "D1 chapter 4（编译煞）"),
    "boss_d4_stack_nya":         ("boss_portrait", "D4", "D4 chapter 2（叠层魇）"),
    "boss_d4_blank_elder":       ("boss_portrait", "D4", "D4 chapter 3（白屏叟）"),
    "boss_d4_flicker_sha":       ("boss_portrait", "D4", "D4 chapter 4（闪烁煞）"),
    "boss_d5_queue_nya":         ("boss_portrait", "D5", "D5 chapter 2（队列魇）"),
    "boss_d5_splitbrain_elder":  ("boss_portrait", "D5", "D5 chapter 3（脑裂叟）"),
    "boss_d5_storm_sha":         ("boss_portrait", "D5", "D5 chapter 4（风暴煞）"),
    "boss_d7_brokenlink_nya":    ("boss_portrait", "D7", "D7 chapter 2（断链魇）"),
    "boss_d7_leakyboat_elder":   ("boss_portrait", "D7", "D7 chapter 3（漏舟叟）"),
    "boss_d7_redlight_sha":      ("boss_portrait", "D7", "D7 chapter 4（红灯煞）"),
    "boss_d8_forge_nya":         ("boss_portrait", "D8", "D8 chapter 2（伪造魇）"),
    "boss_d8_escalate_elder":    ("boss_portrait", "D8", "D8 chapter 3（越权叟）"),
    "boss_d8_leak_sha":          ("boss_portrait", "D8", "D8 chapter 4（泄露煞）"),
    # P42：D2/D3/D6 按守关者本名一一取图（26 张按名重绘；栈底魅复用 P38、
    # D3/D6 各 4 名复用 P9 旧档图，上面条目已更新绑定描述）
    "boss_d2_ring_beast":        ("boss_portrait", "D2", "D2 chapter 2（环噬兽）"),
    "boss_d2_reverse_sha":       ("boss_portrait", "D2", "D2 chapter 3（逆序煞）"),
    "boss_d2_heap_lord":         ("boss_portrait", "D2", "D2 chapter 4（堆垒君）"),
    "boss_d2_labyrinth_turing":  ("boss_portrait", "D2", "D2 chapter 5（迷途图灵）"),
    "boss_d2_fence_monk":        ("boss_portrait", "D2", "D2 chapter 6（栅栏僧）"),
    "boss_d2_overflow_ghost":    ("boss_portrait", "D2", "D2 chapter 7（溢栈鬼）"),
    "boss_d2_disorder_demon":    ("boss_portrait", "D2", "D2 chapter 8（无序魔）"),
    "boss_d2_recursion_nya":     ("boss_portrait", "D2", "D2 chapter 9（递归魇）"),
    "boss_d2_brokenlink_ronin":  ("boss_portrait", "D2", "D2 chapter 10（断链客）"),
    "boss_d2_collapse_pile":     ("boss_portrait", "D2", "D2 chapter 11（坍缩堆）"),
    "boss_d2_chaos_array":       ("boss_portrait", "D2", "D2 chapter 12（混沌阵）"),
    "boss_d3_mist_official":     ("boss_portrait", "D3", "D3 chapter 2（迷障吏）"),
    "boss_d3_errata_nya":        ("boss_portrait", "D3", "D3 chapter 3（错漏魇）"),
    "boss_d3_confusion_envoy":   ("boss_portrait", "D3", "D3 chapter 5（混淆使）"),
    "boss_d3_oblivion_lord":     ("boss_portrait", "D3", "D3 chapter 6（遗忘君）"),
    "boss_d3_gap_demon":         ("boss_portrait", "D3", "D3 chapter 8（断层魔）"),
    "boss_d3_paradox_monk":      ("boss_portrait", "D3", "D3 chapter 9（悖论僧）"),
    "boss_d3_mirage_phase":      ("boss_portrait", "D3", "D3 chapter 10（虚妄相）"),
    "boss_d6_overfit_imp":       ("boss_portrait", "D6", "D6 chapter 2（过拟合魅）"),
    "boss_d6_dimension_beast":   ("boss_portrait", "D6", "D6 chapter 4（维度怪）"),
    "boss_d6_entropy_spirit":    ("boss_portrait", "D6", "D6 chapter 6（熵增灵）"),
    "boss_d6_mirage_rose":       ("boss_portrait", "D6", "D6 chapter 7（幻觉仙）"),
    "boss_d6_drift_wanderer":    ("boss_portrait", "D6", "D6 chapter 8（漂移客）"),
    "boss_d6_collapse_buddha":   ("boss_portrait", "D6", "D6 chapter 9（坍塌佛）"),
    "boss_d6_emergence_god":     ("boss_portrait", "D6", "D6 chapter 10（涌现神）"),
    "boss_d6_chaos_elder":       ("boss_portrait", "D6", "D6 chapter 11（混沌叟）"),
    # 卡池 Banner 10 张（不透明 WebP，1200x800）
    "banner_standard": ("pool_banner", None, "pool_standard / 专精池无领域回退"),
    "banner_d1": ("pool_banner", "D1", "pool_D1"),
    "banner_d2": ("pool_banner", "D2", "pool_D2"),
    "banner_d3": ("pool_banner", "D3", "pool_D3"),
    "banner_d4": ("pool_banner", "D4", "pool_D4"),
    "banner_d5": ("pool_banner", "D5", "pool_D5"),
    "banner_d6": ("pool_banner", "D6", "pool_D6"),
    "banner_d7": ("pool_banner", "D7", "pool_D7"),
    "banner_d8": ("pool_banner", "D8", "pool_D8"),
    "banner_newbie": ("pool_banner", None, "pool_newbie"),
}

# 尚未提供素材、代码里 artKey 留空走程序化占位的资产（如实记录缺口）。
# P38 已把名士立绘 14/BOSS 6/Banner 10 全部补齐，PENDING 清空；类型魇/递归叟两张
# D1 备选图留在 .tmp/p38_art/ 归档，未入库（未来做分档时可用）。
PENDING = []


def main() -> None:
    items = []
    for name in sorted(os.listdir(ART_DIR)):
        path = os.path.join(ART_DIR, name)
        if not os.path.isfile(path):
            continue
        stem, ext = os.path.splitext(name)
        with Image.open(path) as im:
            w, h = im.size
            mode = im.mode
        digest = hashlib.sha256(open(path, "rb").read()).hexdigest()
        kind, domain, bind = OWNERS.get(stem, ("unknown", None, None))
        items.append({
            "file": name,
            "stem": stem,
            "drawable_id": stem,
            "kind": kind,
            "domain": domain,
            "bound_to": bind,
            "width": w,
            "height": h,
            "mode": mode,
            "has_alpha": mode in ("RGBA", "LA"),
            "format": ext.lstrip(".").lower(),
            "bytes": os.path.getsize(path),
            "sha256": digest,
            # 以下四项设计方案要求记录，但现有素材已无法追溯，故为 null
            "prompt": None,
            "model": None,
            "seed": None,
            "generated_at": None,
        })

    manifest = {
        "schema_version": 1,
        "generated_by": "tools/gen_art_manifest.py",
        "note": (
            "P0~P19 旧素材的 AI 生成参数（prompt/model/seed/日期）已无法追溯，统一记为 null，不做推测。"
            "P38 新增 30 张由 WorkBuddy ImageGen 生成（2026-11-22，水墨书院风格锚点，"
            "完整 prompt 见 docs/P38实施说明.md），P42 新增 26 张同源生成（2026-11-22，"
            "prompt 见 docs/P42实施说明.md），同样不记录具体 seed。"
            "图像尺寸/格式/sha256 为脚本实测。替换素材后重跑本脚本即可刷新。"
        ),
        "spec_deviations": [
            "P0~P19 旧立绘为 JPG（无 Alpha），设计方案 21A.2 建议透明背景；P38 起名士立绘为透明 WebP",
            "P38 名士立绘 768x1152（2:3），设计方案 21A.2 建议 3:4（768x1024），略高以保留生成细节",
            "P38 BOSS 立绘不透明 WebP，与既有 8 张 JPG 风格一致；P42 起全八领域 55 名守关者按本名一一取图，D6 21 关循环 12 名同名共享同图",
            "未提供多密度切图（@2x/@3x），当前统一放 drawable-nodpi",
        ],
        "assets": items,
        "pending": PENDING,
        "summary": {
            "total": len(items),
            "by_kind": {},
            "with_alpha": sum(1 for i in items if i["has_alpha"]),
            "pending_count": len(PENDING),
        },
    }
    for it in items:
        manifest["summary"]["by_kind"][it["kind"]] = \
            manifest["summary"]["by_kind"].get(it["kind"], 0) + 1

    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote %s" % OUT)
    print("资产 %d 张，类型分布 %s" % (len(items), manifest["summary"]["by_kind"]))
    print("带 Alpha: %d 张；待补: %d 项" % (manifest["summary"]["with_alpha"], len(PENDING)))


if __name__ == "__main__":
    main()