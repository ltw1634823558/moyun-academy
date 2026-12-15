#!/usr/bin/env python3
"""逐篇核验讲义源文件：结构闸门 + 语言标记 + 可实跑语言的代码实跑。

用法：
    python tools/verify_all.py D1.8.            # 只验 D1.8 开头的
    python tools/verify_all.py D1.8.001.001     # 单篇
    python tools/verify_all.py --all

判据（与 tools/merge_lessons.py 的闸门一致，另加两项本仓库约定）：
  1. sections >= 3、单节 body >= 200、body 合计 >= 900
  2. 有 code 就必须有 codeLang，且 codeLang 在渲染器支持的集合内
  3. 无运行器语言（go/rust/c/cpp/php/kotlin）的每个 code 块首行必须标注"未经实跑"
  4. python / java / javascript / typescript 的 code 块必须实跑，exit 必须为 0
     （C 类"故意演示的错误"用 --allow-fail <kp_id> 放行）

退出码：0 全通过；1 有问题。
"""
from __future__ import annotations

import json
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import os
import re
import subprocess
import sys
import tempfile
import shutil
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")

ROOT = Path(__file__).resolve().parents[1]
LESSON_DIR = ROOT / "tools" / "lessons"
TIMEOUT = int(os.environ.get("LESSON_CODE_TIMEOUT", "120"))


def runner_group(kid):
    # Linux Docker daemon and Compose. Run serially within each isolated VM.
    if kid.startswith("D7.5.") or kid in {"D7.2.5.001", "D7.4.009.001"}:
        return "docker"
    # File-backed SQLite benchmarks and POSIX Git editor scripts.
    if kid in {"D3.12.16.001", "D3.12.9.001", "D3.4.7.001", "D6.23.20.001",
               "D6.23.3.001", "D7.1.2.001", "D7.2.4.004",
               "D7.4.006.001", "D7.4.021.001", "D8.1.5.003", "D8.3.1.003",
               "D7.4.023.001", "D8.3.2.003", "D8.4.012.001", "D8.4.023.001"}:
        return "linux"
    return "windows"


def partition(files, group, index, count):
    selected = [p for p in files if not group or runner_group(p.stem) == group]
    return selected[index::count]


JAVA = shutil.which("java", path=str(Path(os.environ["JAVA_HOME"]) / "bin")) if os.getenv("JAVA_HOME") else None
JAVA = JAVA or shutil.which("java")

RENDER_LANGS = {
    "python", "py", "java", "kotlin", "kt", "javascript", "js", "typescript", "ts",
    "go", "rust", "c", "cpp", "c++", "php", "sql", "mysql", "bash", "shell", "text",
    # toml/yaml/json/ini 没有专门的高亮分支，渲染器会退化成通用着色，属正常降级
    "toml", "yaml", "yml", "json", "ini", "powershell",
    "html", "vue", "css", "xml",
}
# 模板/SFC 片段无法在本机编译，但必须声明"未经实跑"，避免读者以为被验证过
SFC_LANGS = {"html", "vue"}
NO_RUNNER = {"go", "rust", "c", "cpp", "c++", "php", "kotlin", "kt"}
# SQL 用 sqlite3 实跑（本机无 MySQL）；首行必须声明依据，见 check_one()
SQL_LANGS = {"sql", "mysql", "sqlite"}
RUNNER = {"python": "py", "javascript": "node", "js": "node", "typescript": "node", "java": "java"}
POSIX = {"bash", "shell", "text", "sql", "mysql"}


def run_sql(code: str) -> tuple[bool, str]:
    """用 sqlite3 内存库逐语句实跑 SQL（本机无 MySQL；方言差异需在正文标注）。

    允许「故意演示的错误」：某条语句失败时，若紧邻的注释里写了 => ERROR，
    就算作预期失败（仓库约定的教学写法）。非预期失败一律判不合格。
    """
    import sqlite3
    lines = code.splitlines()
    con = sqlite3.connect(":memory:")
    buf: list[str] = []
    stmt_no = ok = expected = 0
    try:
        for i, line in enumerate(lines):
            buf.append(line)
            joined = "\n".join(buf)
            if not sqlite3.complete_statement(joined):
                continue
            stmt = joined.strip()
            if stmt and not all(l.strip().startswith("--") or not l.strip() for l in stmt.splitlines()):
                stmt_no += 1
                around = " ".join(buf[-3:])
                tail = " ".join(lines[i + 1 : i + 3])
                declared = "ERROR" in around or "ERROR" in tail
                try:
                    con.executescript(stmt)
                    ok += 1
                except Exception as e:
                    if declared:
                        expected += 1
                    else:
                        return False, f"第 {stmt_no} 条语句非预期失败：{type(e).__name__}: {e}"
            buf = []
        if any(line.strip() and not line.lstrip().startswith("--") for line in buf):
            return False, "SQL 末尾有未执行的语句"
        if not stmt_no:
            return True, "无完整语句，跳过"
        return True, f"sqlite3 逐语句通过（成功 {ok}，预期报错 {expected}）"
    finally:
        con.close()


def run_code(lang: str, code: str, allow_fail: bool = False) -> tuple[bool, str]:
    """返回 (是否通过, 说明)。"""
    if lang in ('sql', 'mysql', 'sqlite'):
        return run_sql(code)
    kind = RUNNER.get(lang)
    if not kind:
        return True, "跳过"
    tmp = tempfile.mkdtemp(prefix="lverify_")
    try:
        for item in ("tools/merge_lessons.py", "app/src/main/assets/config/kp_content.json"):
            if item in code and (ROOT / item).is_file():
                dest = Path(tmp) / item
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(ROOT / item, dest)
        if "tools/lessons" in code:
            shutil.copytree(LESSON_DIR, Path(tmp) / "tools/lessons")
        child_env = {**os.environ, "TMPDIR": tmp, "TMP": tmp, "TEMP": tmp,
                     "HOME": tmp, "PYTHONIOENCODING": "utf-8"}
        if kind == "py":
            p = os.path.join(tmp, "s.py")
            Path(p).write_text(code, encoding="utf-8")
            # 用 UTF-8 的 stdout 跑：中文 Windows 把输出重定向到管道时默认 cp936，
            # 会把 "✓" "↔" 这类字符判成 UnicodeEncodeError——那是终端编码问题，
            # 不是讲义代码本身跑不起来（真控制台上 Python 走 WriteConsoleW 不受影响）。
            cp = subprocess.run([sys.executable, p], capture_output=True, text=True,
                                encoding="utf-8", errors="replace", timeout=TIMEOUT, cwd=tmp,
                                env=child_env)
        elif kind == "node":
            if not shutil.which('node'):
                return False, '未找到 Node.js，请检查 PATH'
            p = os.path.join(tmp, "s.js")
            Path(p).write_text(code, encoding="utf-8")
            cp = subprocess.run(["node", p], capture_output=True, text=True,
                                encoding="utf-8", errors="replace", timeout=TIMEOUT, cwd=tmp, env=child_env)
        elif kind == "java":
            if not JAVA:
                return False, '未找到 Java，请设置 JAVA_HOME 或 PATH'
            src = os.path.join(tmp, "X.java")
            body = code
            m = re.search(r"public\s+(?:final\s+)?class\s+(\w+)", body)
            if not m:
                return True, "非完整类，跳过"
            Path(src).write_text(body, encoding="utf-8")
            cp = subprocess.run(
                [JAVA, "-Dstdout.encoding=UTF-8", "-Dfile.encoding=UTF-8", src],
                capture_output=True, text=True, encoding="utf-8", errors="replace",
                timeout=180, cwd=tmp, env=child_env)
        else:
            return True, "跳过"
        ok = cp.returncode == 0
        if ok or allow_fail:
            return True, f"exit={cp.returncode}" + ("（C 类放行）" if not ok else "")
        tail = (cp.stderr or cp.stdout or "").strip().splitlines()
        return False, f"exit={cp.returncode} | " + ' '.join(tail[:8])[:600]
    except OSError as exc:
        return False, f'运行器错误 {exc}'
    except subprocess.TimeoutExpired:
        return False, "超时（脚本可能挂起或需要交互输入）"
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def check_one(path: Path, allow_fail: bool, counts: Counter, run: bool = True) -> list[str]:
    probs: list[str] = []
    try:
        d = json.loads(path.read_text(encoding="utf-8"))
    except Exception as e:
        return [f"JSON 解析失败：{e}"]
    kid = d.get("kp_id") or path.stem
    if kid != path.stem:
        probs.append(f"kp_id({kid}) 与文件名不符")
    secs = d.get("sections") or []
    if len(secs) < 3:
        probs.append(f"只有 {len(secs)} 节，至少要 3 节")
    total = 0
    for i, s in enumerate(secs, 1):
        body = s.get("body") or ""
        total += len(body)
        if len(body) < 200:
            probs.append(f"第 {i} 节 body 只有 {len(body)} 字符")
        if not (s.get("title") or "").strip():
            probs.append(f"第 {i} 节没有标题")
        code = s.get("code") or ""
        lang = (s.get("codeLang") or "").strip()
        if code.strip():
            if not lang:
                probs.append(f"第 {i} 节有代码但缺 codeLang")
            elif lang not in RENDER_LANGS:
                probs.append(f"第 {i} 节 codeLang={lang} 不在渲染器支持集合内")
            # 声明可以出现在开头几行（PHP 必须首行 <?php，注释只能在第 2 行）
            head = "\n".join(code.strip().splitlines()[:3])
            if lang in SQL_LANGS:
                first = code.splitlines()[0] if code.strip() else ""
                if not ("sqlite" in first or "未经实跑" in first):
                    probs.append(f"第 {i} 节 lang={lang} 首行未声明执行依据（需含 sqlite 或未经实跑）")
            if lang in SFC_LANGS:
                if "未经实跑" not in head:
                    probs.append(f"第 {i} 节 lang={lang} 首行未标注「未经实跑」")
            if lang in NO_RUNNER:
                if "未经实跑" not in head:
                    probs.append(f"第 {i} 节 lang={lang} 首行未标注「未经实跑」")
                if "实跑输出" in code:
                    probs.append(f"第 {i} 节出现「实跑输出」字样（无运行器不得编造）")
            # 教学演示的「故意报错」：块内声明 => ERROR 时按预期失败放行
            # （与 SQL 的约定一致，2026-11-30 扩展到 python / js / java）
            declared_err = ("=> ERROR" in code) or ("=>ERROR" in code) or ("=> 报错" in code)
            if not run:
                counts["结构检查"] += 1
                continue
            ok, msg = run_code(lang, code, allow_fail or declared_err)
            if not ok:
                counts["失败"] += 1
            elif "跳过" in msg:
                counts["跳过 " + lang] += 1
            elif msg.startswith("exit=") and not msg.startswith("exit=0"):
                counts["教学报错或手动放行"] += 1
            else:
                counts["执行成功 " + lang] += 1
            if not ok:
                probs.append(f"第 {i} 节实跑失败：{msg}")
    if total < 900:
        probs.append(f"body 合计只有 {total} 字符，至少要 900")
    return probs


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument('--all', action='store_true')
    parser.add_argument('--allow-fail', action='store_true')
    parser.add_argument('--structure-only', action='store_true')
    parser.add_argument('--group', choices=('windows', 'linux', 'docker'))
    parser.add_argument('--shard', nargs=2, type=int, metavar=('INDEX', 'COUNT'), default=(0, 1))
    parser.add_argument('--jobs', type=int, default=1, choices=range(1, 9))
    parser.add_argument('prefix', nargs='*')
    args = parser.parse_args()
    if not 0 <= args.shard[0] < args.shard[1]:
        parser.error("Expected 0 <= INDEX < COUNT")
    if args.allow_fail and (args.all or not args.prefix):
        parser.error("仅允许对指定篇目放行")
    if not args.structure_only:
        missing = [name for name, ok in [('java', JAVA), ('node', shutil.which('node'))] if not ok]
        if missing:
            parser.error("缺少运行器 " + ", ".join(missing))
    files = [f for f in sorted(LESSON_DIR.glob("*.json"))
             if args.all or not args.prefix or f.stem.startswith(tuple(args.prefix))]
    files = partition(files, args.group, *args.shard)
    if not files:
        print("没有匹配的讲义文件")
        return 1

    def check(f):
        counts = Counter()
        return f.stem, check_one(f, args.allow_fail, counts, not args.structure_only), counts

    total = Counter()
    bad = 0
    with ThreadPoolExecutor(max_workers=args.jobs) as pool:
        for index, (name, probs, counts) in enumerate(pool.map(check, files), 1):
            total.update(counts)
            if probs:
                bad += 1
                print(f"✗ {name} " + " / ".join(probs), flush=True)
            if index % 100 == 0:
                print(f"已核验 {index}/{len(files)}", flush=True)
    print(f"核验 {len(files)} 篇，通过 {len(files) - bad}，不合格 {bad}")
    print(json.dumps(total, ensure_ascii=False, sort_keys=True))
    return int(bad > 0)


if __name__ == "__main__":
    raise SystemExit(main())
