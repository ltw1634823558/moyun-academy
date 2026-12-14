#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""P2-11 半自动内容抓取管线（设计 12.3）：官方 Markdown/HTML -> KP 草稿 -> 人工审核 -> 正式内容包。

三个子命令（全部离线、仅标准库，不联网、不编造题目）：

  extract  读取本地已下载的官方文档，抽出「标题 + 其下第一段实质文字」作为 KP 骨架，
           同时记录源文件 sha256 / 标题行号 / 引文原文作为可核验来源锚点。
           cards 一律留空 —— 题目不得由抓取器臆造。
  check    重读源文件核验 sha256 与引文真实性，检查 kp_id 与现存内容包冲突、
           字段长度、来源 URL，并逐条报告人工审核状态；任一闸门不过即非零退出。
  promote  仅当全部 KP 已审核（reviewer 非空、cards >= 2 且卡片合法）时，
           输出只含 schema 字段的正式内容包，交回既有 ContentImporter 闸门导入。

用法：
  python tools/scrape_official_docs.py extract --input docs.md --source-url https://example.org/docs --domain D3 --out draft.json
  python tools/scrape_official_docs.py check   --draft draft.json
  python tools/scrape_official_docs.py promote --draft draft.json --out app/src/main/assets/content/d3-scrape-v1.json

不覆盖既有文件（除 --force）；promote 产物不含 draft/review/evidence 字段。
"""
from __future__ import annotations

import argparse
import hashlib
import html as html_mod
import json
import re
import sys
from datetime import date
from html.parser import HTMLParser
from pathlib import Path

DRAFT_VERSION = 1
SCHEMA_VERSION = 1
DEFAULT_CONTENT_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "content"
DOMAIN_PATHS = {
    "D1": "D1 编程语言与语法",
    "D2": "D2 数据结构与算法",
    "D3": "D3 计算机基础",
    "D4": "D4 前端开发",
    "D5": "D5 后端与架构",
    "D6": "D6 人工智能",
    "D7": "D7 工程化与工具链",
    "D8": "D8 安全与合规",
}
TITLE_MAX = 28
MIN_STATEMENT = 20
MAX_STATEMENT = 500
MIN_CARDS = 2
HEADING_RE = re.compile(r"^(#{1,6})\s+(.+?)\s*#*\s*$")
ALLOWED_TYPES = {"C1", "C2", "C3", "C4", "C5", "C6", "C7", "C8", "C9", "C10"}


class DraftError(Exception):
    """闸门拒绝：给出可直接照做的中文原因。"""


def sha256_of(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _is_code_fence(line: str) -> bool:
    return bool(re.match(r"^\s*(```|~~~)", line))


def _clean_text(line: str) -> str:
    """去掉 Markdown 列表/引用/表格修饰，只保留可读正文。"""
    s = line.strip()
    s = re.sub(r"^\s*(?:[-*+>]|\d+[.)])\s+", "", s)
    if s.startswith("|"):
        return ""
    return s.strip()


def parse_markdown(text: str):
    """返回 [(heading, statement, line_no, quote)]；引文就是 statement 原文。"""
    lines = text.splitlines()
    out = []
    in_code = False
    i = 0
    while i < len(lines):
        line = lines[i]
        if _is_code_fence(line):
            in_code = not in_code
            i += 1
            continue
        m = None if in_code else HEADING_RE.match(line)
        if not m:
            i += 1
            continue
        heading = re.sub(r"\s*#+\s*$", "", m.group(2)).strip()
        j = i + 1
        statement = None
        quote_line = i
        buf = []
        while j < len(lines):
            cur = lines[j]
            if _is_code_fence(cur):
                # 代码块整段跳过，不作为 statement
                while j < len(lines) and not _is_code_fence(lines[j]):
                    j += 1
                j += 1
                continue
            if HEADING_RE.match(cur):
                break
            cleaned = _clean_text(cur)
            if not cleaned:
                if buf:
                    break
                j += 1
                continue
            buf.append(cleaned)
            candidate = " ".join(buf)
            if MIN_STATEMENT <= len(candidate) <= MAX_STATEMENT:
                statement = candidate
                quote_line = j
                break
            if len(candidate) > MAX_STATEMENT:
                break
            j += 1
        if statement:
            out.append((heading, statement, quote_line + 1, statement))
        i += 1
    return out


class _HtmlOutlines(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.entries = []
        self._heading = None
        self._para = []
        self._para_line = 0
        self._in_heading = False
        self._in_para = False
        self._taken = False

    def handle_starttag(self, tag, attrs):
        if tag in ("h1", "h2", "h3", "h4"):
            if self._heading and self._para:
                self._flush()
            self._heading = None
            self._taken = False
            self._para = []
            self._in_heading = True
        elif tag == "p":
            self._in_para = True
            if not self._taken:
                self._para = []
                self._para_line = self.getpos()[0]

    def handle_data(self, data):
        if self._in_heading and self._heading is None:
            self._heading = data.strip()
        elif self._in_para and self._para is not None:
            t = html_mod.unescape(data).strip()
            if t:
                self._para.append(t)

    def handle_endtag(self, tag):
        if tag in ("h1", "h2", "h3", "h4"):
            self._in_heading = False
        elif tag == "p":
            self._in_para = False
            if self._heading and not self._taken and self._para:
                candidate = " ".join(self._para)
                if MIN_STATEMENT <= len(candidate) <= MAX_STATEMENT:
                    self.entries.append((self._heading, candidate, self._para_line, candidate))
                    self._taken = True

    def _flush(self):
        candidate = " ".join(self._para)
        if MIN_STATEMENT <= len(candidate) <= MAX_STATEMENT:
            self.entries.append((self._heading, candidate, self._para_line, candidate))
        self._taken = True

    def finish(self):
        if self._heading and not self._taken and self._para:
            self._flush()
        return self.entries


def parse_html(text: str):
    p = _HtmlOutlines()
    p.feed(text)
    return p.finish()


def _read_source(path: Path):
    if not path.is_file():
        raise DraftError(f"源文件不存在: {path}")
    return path.read_text(encoding="utf-8")


def cmd_extract(args) -> int:
    src = Path(args.input).resolve()
    text = _read_source(src)
    pairs = parse_html(text) if src.suffix.lower() in (".html", ".htm") else parse_markdown(text)
    if not pairs:
        raise DraftError("未抽到任何「标题 + 实质段落」条目；请确认文档是 Markdown/HTML 且段落不少于 20 字")

    seen = set()
    kps = []
    for heading, statement, line, quote in pairs:
        if heading in seen:
            continue
        seen.add(heading)
        seq = len(kps) + 1
        if args.max_kp and seq > args.max_kp:
            break
        kps.append({
            "kp_id": f"{args.domain}.SCRAPE.{seq:03d}",
            "domain_path": DOMAIN_PATHS[args.domain],
            "title": heading,
            "statement": statement,
            "target_level": 3,
            "difficulty": 3,
            "prerequisites": [],
            "source_ref": f"{args.source_url.rstrip('/')}#{re.sub(r'[^A-Za-z0-9\u4e00-\u9fff]+', '-', heading)}",
            "sort_order": seq,
            "evidence": {"heading": heading, "line": line, "quote": quote},
            "review": {"approved": False, "reviewer": "", "note": "", "cards": []},
        })

    package_id = args.package_id or f"{args.domain}-scrape-{date.today().isoformat()}-v1"
    draft = {
        "draft_version": DRAFT_VERSION,
        "package_id": package_id,
        "source": {
            "path": str(src),
            "url": args.source_url,
            "sha256": sha256_of(src),
            "format": "html" if src.suffix.lower() in (".html", ".htm") else "markdown",
        },
        "knowledge_points": kps,
    }
    _write_json(args.out, draft, args.force)
    print(f"草稿 {args.out}: {len(kps)} 个 KP（cards 留空，须人工补题并审核）")
    print("下一步：逐条编辑 review.cards/approved/reviewer/note，然后运行 check 与 promote")
    return 0


def _load_draft(path: Path) -> dict:
    path = Path(path)
    if not path.is_file():
        raise DraftError(f"草稿不存在: {path}")
    d = json.loads(path.read_text(encoding="utf-8"))
    if d.get("draft_version") != DRAFT_VERSION:
        raise DraftError(f"draft_version 必须为 {DRAFT_VERSION}，实际 {d.get('draft_version')!r}")
    if not str(d.get("package_id") or "").strip():
        raise DraftError("package_id 不可为空")
    if not isinstance(d.get("knowledge_points"), list) or not d["knowledge_points"]:
        raise DraftError("草稿没有任何知识点")
    return d


def _existing_kp_ids(content_dir: Path) -> set:
    ids = set()
    if not content_dir.is_dir():
        return ids
    for f in sorted(content_dir.glob("*.json")):
        try:
            pkg = json.loads(f.read_text(encoding="utf-8"))
        except (ValueError, OSError):
            continue
        for kp in pkg.get("knowledge_points", []):
            if kp.get("kp_id"):
                ids.add(kp["kp_id"])
    return ids


def check_draft(draft: dict, content_dir: Path = DEFAULT_CONTENT_DIR):
    """返回 (报告行列表, 阻塞原因列表)。审核未通过只阻塞 promote，不阻塞结构核验。"""
    problems = []
    report = []
    src_meta = draft.get("source") or {}
    src_path = Path(src_meta.get("path") or "")
    url = str(src_meta.get("url") or "")
    if not url.startswith("http://") and not url.startswith("https://"):
        problems.append("source.url 必须是 http(s) 官方来源地址")
    if not src_path.is_file():
        problems.append(f"source.path 不存在: {src_path}")
        return report, problems
    text = src_path.read_text(encoding="utf-8")
    actual_hash = hashlib.sha256(src_path.read_bytes()).hexdigest()
    if actual_hash != src_meta.get("sha256"):
        problems.append(f"源文件已变更（草稿 sha256={src_meta.get('sha256')}，实际={actual_hash}），引文可能失效，请重新 extract")
    lines = text.splitlines()

    existing = _existing_kp_ids(content_dir)
    seen = set()
    approved = 0
    for kp in draft["knowledge_points"]:
        kid = kp.get("kp_id", "")
        if not kid:
            problems.append("存在空 kp_id")
            continue
        if kid in seen:
            problems.append(f"草稿内 kp_id 重复: {kid}")
        seen.add(kid)
        if kid in existing:
            problems.append(f"kp_id 与现存内容包冲突: {kid}（改用新序号或先说明为何复用）")
        if len(str(kp.get("title") or "")) > TITLE_MAX:
            problems.append(f"{kid} 标题超过 {TITLE_MAX} 字，请人工精简后再提升")
        if not str(kp.get("statement") or "").strip():
            problems.append(f"{kid} statement 为空")
        if not str(kp.get("source_ref") or "").startswith("http"):
            problems.append(f"{kid} source_ref 必须是官方来源 URL")

        ev = kp.get("evidence") or {}
        quote = str(ev.get("quote") or "")
        if not quote:
            problems.append(f"{kid} 缺 evidence.quote，无法核验来源")
        elif quote not in text:
            problems.append(f"{kid} 引文在源文件中不存在（疑似编造或原文已改）: {quote[:40]}")
        else:
            line = int(ev.get("line") or 0)
            first_line = quote.splitlines()[0][:20]
            if line < 1 or line > len(lines) or first_line not in lines[line - 1]:
                problems.append(f"{kid} evidence.line={line} 与引文位置不符")

        rev = kp.get("review") or {}
        cards = rev.get("cards") or []
        ok = bool(rev.get("approved")) and bool(str(rev.get("reviewer") or "").strip()) and len(cards) >= MIN_CARDS
        if ok:
            approved += 1
        report.append(
            f"{kid} | {kp.get('title', '')[:20]} | 审核={'通过' if ok else '待办'} | "
            f"卡片={len(cards)} | 审核人={rev.get('reviewer') or '—'} | 备注={str(rev.get('note') or '')[:30]}"
        )
    pending = len(draft["knowledge_points"]) - approved
    return report, problems


def cmd_check(args) -> int:
    draft = _load_draft(args.draft)
    report, problems = check_draft(draft, Path(args.content_dir))
    print("== 来源与结构闸门 ==")
    if not problems:
        print("通过：源文件哈希、引文位置、kp_id 唯一/不冲突、字段长度均合格")
    else:
        for p in problems:
            print("FAIL " + p)
    print("== 人工审核逐条状态 ==")
    for line in report:
        print(line)
    if problems or any("待办" in line for line in report):
        print(f"结果：不可提升（结构问题 {len(problems)} 条、待审核 {sum('待办' in x for x in report)} 条）")
        return 1
    print(f"结果：{len(report)} 条全部审核通过，可运行 promote")
    return 0


def _card_problems(card: dict, kid: str) -> list:
    problems = []
    if not isinstance(card, dict):
        return [f"{kid} 卡片不是对象"]
    ctype = str(card.get("type") or "")
    if ctype not in ALLOWED_TYPES:
        problems.append(f"{kid} 题型非法: {ctype}")
    if not str(card.get("question") or "").strip():
        problems.append(f"{kid} 题干为空")
    extra = card.get("extra") or {}
    options = extra.get("options") or []
    ids = [str(o.get("id") or "") for o in options if isinstance(o, dict)]
    if len(ids) != len(set(ids)):
        problems.append(f"{kid} 选项 id 重复")
    correct = [str(x) for x in (extra.get("correct_ids") or [])]
    if any(c not in ids for c in correct):
        problems.append(f"{kid} correct_ids 引用未知选项")
    if ctype == "C1" and len(correct) != 1:
        problems.append(f"{kid} 单选题必须恰好 1 个正确项")
    if ctype == "C2" and len(correct) < 1:
        problems.append(f"{kid} 多选题至少 1 个正确项")
    if ctype in ("C4", "C7", "C8", "C9", "C10") and not str(card.get("answer") or "").strip():
        problems.append(f"{kid} 文本类题缺参考答案")
    if not str(card.get("explanation") or "").strip():
        problems.append(f"{kid} 解析为空")
    return problems


def _schema_kp(kp: dict) -> dict:
    cards = []
    for raw in kp["review"]["cards"]:
        card = {
            "type": raw["type"],
            "question": raw["question"],
            "answer": raw.get("answer") or "",
            "explanation": raw.get("explanation") or "",
            "difficulty": int(raw.get("difficulty") or 3),
            "extra": {
                "options": raw.get("extra", {}).get("options") or [],
                "correct_ids": raw.get("extra", {}).get("correct_ids") or [],
            },
        }
        # 选择题把正确项文本填入 answer 供人工阅读；导入器按 correct_ids 写下标记回。
        if card["type"] in ("C1", "C2"):
            idx = [ord(c) - 65 for c in card["extra"]["correct_ids"] if len(c) == 1 and c.isalpha()]
            texts = [str(o.get("text") or "") for o in card["extra"]["options"]]
            card["answer"] = "、".join(texts[i] for i in idx if 0 <= i < len(texts))
        cards.append(card)
    return {
        "kp_id": kp["kp_id"],
        "domain_path": kp["domain_path"],
        "title": str(kp["title"])[:TITLE_MAX],
        "statement": kp["statement"],
        "target_level": int(kp.get("target_level") or 3),
        "difficulty": int(kp.get("difficulty") or 3),
        "prerequisites": kp.get("prerequisites") or [],
        "source_ref": kp["source_ref"],
        "sort_order": int(kp.get("sort_order") or 0),
        "cards": cards,
    }


def cmd_promote(args) -> int:
    draft = _load_draft(args.draft)
    report, problems = check_draft(draft, Path(args.content_dir))
    if problems:
        raise DraftError("结构闸门未通过，拒绝提升：\n  " + "\n  ".join(problems))
    for kp in draft["knowledge_points"]:
        rev = kp.get("review") or {}
        if not rev.get("approved"):
            raise DraftError(f"{kp['kp_id']} 未标记 approved，拒绝提升")
        if not str(rev.get("reviewer") or "").strip():
            raise DraftError(f"{kp['kp_id']} 缺审核人，拒绝提升")
        cards = rev.get("cards") or []
        if len(cards) < MIN_CARDS:
            raise DraftError(f"{kp['kp_id']} 仅 {len(cards)} 张卡（闸门要求 >= {MIN_CARDS}），拒绝提升")
        for card in cards:
            problems += _card_problems(card, kp["kp_id"])
    if problems:
        raise DraftError("卡片闸门未通过，拒绝提升：\n  " + "\n  ".join(problems))

    pkg = {
        "schema_version": SCHEMA_VERSION,
        "content_version": draft.get("content_version", 1),
        "package_id": draft["package_id"],
        "knowledge_points": [_schema_kp(kp) for kp in draft["knowledge_points"]],
    }
    for source, kp in zip(draft["knowledge_points"], pkg["knowledge_points"]):
        for original, card in zip(source["review"]["cards"], kp["cards"]):
            # 首次提升按知识点和题干生成，之后编辑题干时沿用原 card_id。
            seed = (kp["kp_id"] + "\n" + card["question"]).encode("utf-8")
            suffix = hashlib.sha256(seed).hexdigest()[:20]
            card["card_id"] = original.get("card_id") or f"{pkg['package_id']}-{suffix}"
    _write_json(args.out, pkg, args.force)
    total = sum(len(k["cards"]) for k in pkg["knowledge_points"])
    print(f"正式内容包 {args.out}: {len(pkg['knowledge_points'])} KP / {total} 卡（不含草稿字段，交 ContentImporter 校验后入库）")
    return 0


def _write_json(path, data, force=False):
    p = Path(path)
    if p.exists() and not force:
        raise DraftError(f"目标已存在，拒绝覆盖（如需覆盖请显式加 --force）: {p}")
    p.parent.mkdir(parents=True, exist_ok=True)
    with p.open("w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    e = sub.add_parser("extract", help="从本地官方文档抽取 KP 草稿")
    e.add_argument("--input", required=True, help="本地 Markdown/HTML 文件路径")
    e.add_argument("--source-url", required=True, help="官方文档 URL（写入 source_ref，必须 http(s)）")
    e.add_argument("--domain", required=True, choices=sorted(DOMAIN_PATHS), help="领域编号 D1~D8")
    e.add_argument("--out", required=True, help="草稿 JSON 输出路径")
    e.add_argument("--package-id", help="内容包 ID，默认 <domain>-scrape-日期-v1")
    e.add_argument("--max-kp", type=int, default=100, help="最多抽取条数，默认 100")
    e.add_argument("--force", action="store_true", help="覆盖既有输出文件")
    e.set_defaults(func=cmd_extract)

    c = sub.add_parser("check", help="核验来源与人工审核状态")
    c.add_argument("--draft", required=True)
    c.add_argument("--content-dir", default=str(DEFAULT_CONTENT_DIR), help="现存内容包目录，用于 kp_id 冲突检测")
    c.set_defaults(func=cmd_check)

    m = sub.add_parser("promote", help="审核通过后提升为正式内容包")
    m.add_argument("--draft", required=True)
    m.add_argument("--out", required=True)
    m.add_argument("--content-dir", default=str(DEFAULT_CONTENT_DIR))
    m.add_argument("--force", action="store_true")
    m.set_defaults(func=cmd_promote)
    return p


def main(argv=None) -> int:
    args = build_parser().parse_args(argv)
    try:
        return args.func(args)
    except DraftError as e:
        print("拒绝：" + str(e), file=sys.stderr)
        return 2
    except (ValueError, OSError, json.JSONDecodeError) as e:
        print("输入错误：" + str(e), file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
