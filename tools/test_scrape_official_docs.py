#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""P2-11 半自动抓取脚本单测（标准库 unittest，离线、零第三方依赖）。

运行：python -m unittest discover -s tools -p 'test_scrape_official_docs.py' -v
"""
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import scrape_official_docs as s  # noqa: E402

FIXTURES = Path(__file__).resolve().parent / "fixtures"
MD = FIXTURES / "official_sample.md"
HTML = FIXTURES / "official_sample.html"
URL = "https://example.org/docs"


def c1(question, correct_idx, texts, explanation="测试解析：正确项与来源段落中的表述一致。"):
    return {
        "type": "C1",
        "question": question,
        "answer": texts[correct_idx],
        "explanation": explanation,
        "difficulty": 3,
        "extra": {
            "options": [{"id": chr(65 + i), "text": t} for i, t in enumerate(texts)],
            "correct_ids": [chr(65 + correct_idx)],
        },
    }


def approve(draft, cards=2):
    for kp in draft["knowledge_points"]:
        rev = kp["review"]
        rev["approved"] = True
        rev["reviewer"] = "测试用例"
        rev["note"] = "人工核对来源与题目"
        rev["cards"] = [
            c1(f"{kp['title']}：单选第 {i + 1} 题？", i % 2, ["甲项", "乙项", "丙项", "丁项"])
            for i in range(cards)
        ]
    return draft


class ScrapeTestBase(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.src = self.root / "official.md"
        self.src.write_text(MD.read_text(encoding="utf-8"), encoding="utf-8")
        self.draft_path = self.root / "draft.json"
        self.content_dir = self.root / "content"
        self.content_dir.mkdir()

    def tearDown(self):
        self.tmp.cleanup()

    def extract(self, src=None, suffix="md"):
        source = src or self.src
        rc = s.main([
            "extract", "--input", str(source), "--source-url", URL,
            "--domain", "D3", "--out", str(self.draft_path),
        ])
        self.assertEqual(0, rc)
        return json.loads(self.draft_path.read_text(encoding="utf-8"))

    def check(self, draft):
        return s.check_draft(draft, self.content_dir)


class ExtractTests(ScrapeTestBase):
    def test_markdown_extract_with_source_anchor(self):
        d = self.extract()
        self.assertEqual("D3", d["package_id"][:2])
        self.assertEqual(3, len(d["knowledge_points"]))  # 重复标题与短段落被排除
        kp = d["knowledge_points"][0]
        self.assertEqual("D3.SCRAPE.001", kp["kp_id"])
        self.assertTrue(kp["statement"].startswith("本文件仅为半自动抓取脚本"))
        self.assertEqual([], kp["review"]["cards"])
        self.assertFalse(kp["review"]["approved"])
        self.assertEqual(s.sha256_of(self.src), d["source"]["sha256"])
        lines = self.src.read_text(encoding="utf-8").splitlines()
        self.assertIn(kp["evidence"]["quote"][:20], lines[kp["evidence"]["line"] - 1])
        self.assertTrue(kp["source_ref"].startswith(URL))

    def test_html_extract_with_source_anchor(self):
        html = self.root / "official.html"
        shutil.copy(HTML, html)
        d = self.extract(html)
        self.assertEqual(2, len(d["knowledge_points"]))
        kp = d["knowledge_points"][1]
        self.assertIn("事务把一组数据库操作", kp["statement"])
        lines = html.read_text(encoding="utf-8").splitlines()
        self.assertIn(kp["evidence"]["quote"][:20], lines[kp["evidence"]["line"] - 1])
        self.assertEqual("html", d["source"]["format"])

    def test_duplicate_heading_kept_once(self):
        d = self.extract()
        titles = [k["title"] for k in d["knowledge_points"]]
        self.assertEqual(1, titles.count("进程与线程的差别"))

    def test_extract_refuses_url_less_source_at_check(self):
        # extract 接受 URL 字符串，但闸门必须拒绝非 http 来源（避免无来源内容入库）
        d = self.extract()
        d["source"]["url"] = "docs.md"
        _, problems = self.check(d)
        self.assertTrue(any("http" in p for p in problems))


class GateTests(ScrapeTestBase):
    def test_approved_draft_passes(self):
        d = approve(self.extract())
        self.draft_path.write_text(json.dumps(d, ensure_ascii=False), encoding="utf-8")
        report, problems = self.check(d)
        self.assertEqual([], problems)
        self.assertEqual(3, len(report))
        self.assertTrue(all("审核=通过" in r for r in report))
        self.assertEqual(0, s.cmd_check(type("A", (), {"draft": self.draft_path, "content_dir": str(self.content_dir)})()))

    def test_tampered_source_rejected(self):
        d = approve(self.extract())
        self.src.write_text(self.src.read_text(encoding="utf-8") + "\n新增一段。\n", encoding="utf-8")
        _, problems = self.check(d)
        self.assertTrue(any("源文件已变更" in p for p in problems))

    def test_forged_quote_rejected(self):
        d = approve(self.extract())
        d["knowledge_points"][0]["evidence"]["quote"] = "这段引文其实并不存在于源文档任何位置，用于测试闸门。"
        _, problems = self.check(d)
        self.assertTrue(any("引文在源文件中不存在" in p for p in problems))

    def test_wrong_line_number_rejected(self):
        d = approve(self.extract())
        d["knowledge_points"][0]["evidence"]["line"] = 1
        _, problems = self.check(d)
        self.assertTrue(any("位置不符" in p for p in problems))

    def test_existing_kp_conflict_rejected(self):
        d = approve(self.extract())
        (self.content_dir / "existing.json").write_text(json.dumps({
            "schema_version": 1, "package_id": "existing-v1",
            "knowledge_points": [{"kp_id": "D3.SCRAPE.001"}],
        }, ensure_ascii=False), encoding="utf-8")
        _, problems = self.check(d)
        self.assertTrue(any("与现存内容包冲突" in p for p in problems))

    def test_unapproved_draft_blocked_by_check(self):
        d = self.extract()
        rc = s.cmd_check(type("A", (), {"draft": self.draft_path, "content_dir": str(self.content_dir)})())
        self.assertEqual(1, rc)


class PromoteTests(ScrapeTestBase):
    def promote_args(self, out):
        return type("A", (), {
            "draft": self.draft_path, "out": out,
            "content_dir": str(self.content_dir), "force": False,
        })()

    def test_promote_requires_approval(self):
        self.extract()
        with self.assertRaises(s.DraftError) as ctx:
            s.cmd_promote(self.promote_args(self.root / "out.json"))
        self.assertIn("未标记 approved", str(ctx.exception))

    def test_promote_requires_min_cards(self):
        d = approve(self.extract(), cards=1)
        self.draft_path.write_text(json.dumps(d, ensure_ascii=False), encoding="utf-8")
        with self.assertRaises(s.DraftError) as ctx:
            s.cmd_promote(self.promote_args(self.root / "out.json"))
        self.assertIn("仅 1 张卡", str(ctx.exception))

    def test_promote_rejects_bad_correct_ids(self):
        d = approve(self.extract())
        d["knowledge_points"][0]["review"]["cards"][0]["extra"]["correct_ids"] = ["Z"]
        self.draft_path.write_text(json.dumps(d, ensure_ascii=False), encoding="utf-8")
        with self.assertRaises(s.DraftError) as ctx:
            s.cmd_promote(self.promote_args(self.root / "out.json"))
        self.assertIn("引用未知选项", str(ctx.exception))

    def test_promote_outputs_clean_schema(self):
        d = approve(self.extract())
        self.draft_path.write_text(json.dumps(d, ensure_ascii=False), encoding="utf-8")
        out = self.root / "d3-scrape-v1.json"
        self.assertEqual(0, s.cmd_promote(self.promote_args(out)))
        pkg = json.loads(out.read_text(encoding="utf-8"))
        self.assertEqual(1, pkg["schema_version"])
        self.assertEqual(1, pkg['content_version'])
        self.assertEqual(6, len({c['card_id'] for k in pkg['knowledge_points'] for c in k['cards']}))
        self.assertEqual(d["package_id"], pkg["package_id"])
        self.assertEqual(3, len(pkg["knowledge_points"]))
        self.assertEqual(6, sum(len(k["cards"]) for k in pkg["knowledge_points"]))
        for kp in pkg["knowledge_points"]:
            self.assertEqual({"kp_id", "domain_path", "title", "statement", "target_level",
                              "difficulty", "prerequisites", "source_ref", "sort_order", "cards"}, set(kp))
            self.assertLessEqual(len(kp["title"]), s.TITLE_MAX)
            self.assertEqual("甲项", kp["cards"][0]["answer"])  # C1 写正确项文本供人工阅读
            self.assertEqual(["A"], kp["cards"][0]["extra"]["correct_ids"])

    def test_promote_refuses_overwrite_without_force(self):
        d = approve(self.extract())
        self.draft_path.write_text(json.dumps(d, ensure_ascii=False), encoding="utf-8")
        out = self.root / "d3-scrape-v1.json"
        s.cmd_promote(self.promote_args(out))
        with self.assertRaises(s.DraftError) as ctx:
            s.cmd_promote(self.promote_args(out))
        self.assertIn("拒绝覆盖", str(ctx.exception))
        args = self.promote_args(out)
        args.force = True
        self.assertEqual(0, s.cmd_promote(args))


if __name__ == "__main__":
    unittest.main(verbosity=2)
