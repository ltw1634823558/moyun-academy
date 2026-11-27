#!/usr/bin/env python3
"""抓取公开中文教程站的正文，补进 assets/config/kp_content.json 的 sections 字段。

背景（为什么需要这个脚本）
--------------------------
`kp_content.json` 原本只有 concept（一句能力目标）+ keyPoints（1~2 条要点），
讲解页因此只能当"摘要卡"用，不构成"教程"。题库有 1246 个知识点，
逐个人工写正文不现实，所以走抓取管线：从教程站的页标题里匹配知识点，
抓成「分节 + 段落 + 示例代码」的结构。

诚实性原则（这个脚本的设计底线）
--------------------------------
1. **不编造**：匹配分低于阈值就放弃该 KP，宁可保留原摘要，也不生成看似教程的空话。
2. **幂等**：重复运行只更新 sections，不碰 concept/keyPoints（那两个字段是内容包
   生成器与人工校订的产物，抓取器无权改写）。
3. **可核对**：结束时打印真实覆盖率与未匹配清单的分布，报告里的数字必须来自这里。

用法
----
    python tools/fetch_tutorials.py              # 抓取并写入
    python tools/fetch_tutorials.py --dry-run    # 只统计覆盖率，不写文件
    python tools/fetch_tutorials.py --limit 50   # 只处理前 N 个 KP（调试用）
"""

from __future__ import annotations

import argparse
import html as html_mod
import json
import re
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KP_CONTENT = ROOT / "app" / "src" / "main" / "assets" / "config" / "kp_content.json"
CONTENT_DIR = ROOT / "app" / "src" / "main" / "assets" / "content"

BASE = "https://www.runoob.com"
UA = "Mozilla/5.0 (compatible; MoyunTutorialFetcher/1.0)"

# 教程目录首页，**按教程领域分组**。
#
# 分组不是洁癖：第一版按全局索引匹配，把「事件循环」匹到了 runoob 的「C 循环」页、
# 「var/let/const」匹到「C 函数」页——共享两个字就算命中，教的是错的知识。
# 现在先定领域再在域内找页，跨领域误配在结构上就不可能发生。
TUTORIAL_AREAS: dict[str, list[str]] = {
    "js": ["/js/js-tutorial.html", "/js/js-let-const.html"],
    "typescript": ["/typescript/ts-tutorial.html"],
    "python": ["/python3/python3-tutorial.html"],
    "java": ["/java/java-tutorial.html"],
    "cpp": ["/cpp/cpp-tutorial.html"],
    "c": ["/cprogramming/c-tutorial.html"],
    "go": ["/go/go-tutorial.html"],
    "rust": ["/rust/rust-tutorial.html"],
    "php": ["/php/php-tutorial.html"],
    "html": ["/html/html-tutorial.html"],
    "css": ["/css/css-tutorial.html", "/css3/css3-tutorial.html"],
    "mysql": ["/mysql/mysql-tutorial.html"],
    "sql": ["/sql/sql-tutorial.html"],
    "linux": ["/linux/linux-tutorial.html"],
    "docker": ["/docker/docker-tutorial.html"],
    "git": ["/git/git-tutorial.html"],
    "nodejs": ["/nodejs/nodejs-tutorial.html"],
    "vue": ["/vue3/vue3-tutorial.html"],
    "spring": [],  # runoob 无独立 Spring 目录（探测 404）
    "ds": ["/data-structures/"],
    "sqlite": ["/sqlite/sqlite-tutorial.html"],
    "redis": ["/redis/redis-tutorial.html"],
    "nginx": [],  # runoob 无独立 Nginx 目录（探测 404）
    "regexp": ["/regexp/regexp-tutorial.html"],
    "http": ["/http/http-tutorial.html"],
    "design-pattern": ["/design-pattern/design-pattern-tutorial.html"],
}

# 第一优先：标题里点名的语言/产品（"Java 泛型"必须归 Java，不是 TypeScript）。
# 泛型、类型、模块、接口这些词在多个语言域都成立，只有明确点名的语言名才分得清。
EXPLICIT_LANGUAGE: list[tuple[str, tuple[str, ...]]] = [
    ("typescript", ("typescript",)),
    ("nodejs", ("node.js", "nodejs")),
    ("spring", ("spring",)),
    ("vue", ("vue",)),
    ("mysql", ("mysql",)),
    ("sqlite", ("sqlite",)),
    ("redis", ("redis",)),
    ("nginx", ("nginx",)),
    ("docker", ("docker",)),
    ("linux", ("linux",)),
    ("git", ("git",)),
    ("rust", ("rust",)),
    ("golang", ("golang", "go 语言", "goroutine")),
    ("php", ("php",)),
    ("python", ("python",)),
    ("java", ("java",)),
    ("cpp", ("c++", "cpp")),
]

# KP → 教程领域的判定词表（按顺序取第一个命中）。
# 只在标题/能力目标里判，**不看题目文本**——题目里随便出现一个 "Java" 就改判领域，
# 正是上一版误配的放大器。
AREA_KEYWORDS: list[tuple[str, tuple[str, ...]]] = [
    ("typescript", ("typescript", "ts ", "类型别名", "泛型", "类型收窄", "类型断言", "声明文件")),
    ("nodejs", ("node.js", "nodejs", "npm", "express")),
    ("vue", ("vue", "响应式", "组件化", "单文件组件")),
    ("spring", ("spring", "springboot", "注入", "切面")),
    ("mysql", ("mysql",)),
    ("sqlite", ("sqlite",)),
    ("sql", ("sql", "结构化查询", "联表", "索引与查询")),
    ("redis", ("redis", "缓存穿透", "缓存击穿")),
    ("nginx", ("nginx", "反向代理", "负载均衡")),
    ("docker", ("docker", "容器", "镜像", "compose")),
    ("linux", ("linux", "shell", "systemd", "文件权限")),
    ("git", ("git", "版本控制", "分支策略", "rebase")),
    ("regexp", ("正则", "regexp")),
    ("http", ("http", "https", "rest", "状态码", "跨域")),
    ("design-pattern", ("设计模式", "单例", "工厂模式", "观察者模式", "策略模式")),
    ("rust", ("rust",)),
    ("go", ("golang", "goroutine", "go 语言", " go ")),
    ("php", ("php",)),
    ("java", ("java", "jvm", "jdk", "垃圾回收", "类加载")),
    ("cpp", ("c++", "cpp", "stl", "模板")),
    ("c", (" c 语言", "指针", "c语言", "内存布局")),
    ("python", ("python", "pip", "gIL", "装饰器", "生成器", "列表推导")),
    ("js", ("javascript", "js ", "es6", "promise", "async", "闭包", "原型链", "事件循环",
            "箭头函数", "作用域", "提升", "var", "let", "const", "this", "解构", "生成器",
            "模块", "定时器", "节流", "防抖", "运算符", "数组", "字符串")),
    ("html", ("html", "语义化标签", "表单元素")),
    ("css", ("css", "flex", "grid", "选择器", "盒模型")),
    ("ds", ("数据结构", "链表", "二叉树", "栈与队列", "堆排序", "图论")),
]

# 侧栏里夹杂的"非知识点"页（广告/工具/专题），匹配到也没有正文价值。
_SKIP_TITLE = re.compile(r"^(菜鸟教程|关于我们|免责声明|赞助|广告|反馈|RSS|站点地图|.*试运行.*)$")

# 分节标题最多接受 24 字：再长的多是一句话导语，不是节名。
_MAX_SECTION_TITLE = 24
# 单节正文上限：手机阅读体验的上限，超了截断（正文本身没有分页机制）。
_MAX_SECTION_BODY = 1500
# 每页最多保留的节数
_MAX_SECTIONS = 8


def http_get(url: str, retries: int = 2) -> str:
    last: Exception | None = None
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=20) as resp:
                raw = resp.read()
            return raw.decode("utf-8", "ignore")
        except (urllib.error.URLError, TimeoutError, OSError) as e:  # noqa: PERF203
            last = e
            time.sleep(0.8 * (attempt + 1))
    raise last if last else RuntimeError("unreachable")


# ---------------------------------------------------------------- 目录索引


def build_index() -> dict[str, dict[str, str]]:
    """抓各目录页的侧栏，得到 {领域: {页面标题: 绝对 URL}}。"""
    index: dict[str, dict[str, str]] = {}
    for area, homes in TUTORIAL_AREAS.items():
        pages: dict[str, str] = {}
        for home in homes:
            url = BASE + home
            try:
                page = http_get(url)
            except Exception as e:  # 单个目录失效不该让整个脚本挂掉
                print(f"  ! 目录抓取失败 {home}: {e}", file=sys.stderr)
                continue
            start_pos = page.find('id="leftcolumn"')
            if start_pos < 0:
                continue
            seg = page[start_pos:]
            end_pos = seg.find('id="content"')
            if end_pos > 0:
                seg = seg[:end_pos]
            for href, text in re.findall(r'href="([^"]+\.html)"[^>]*>([^<]{1,40})<', seg):
                title = html_mod.unescape(text).strip()
                if not title or _SKIP_TITLE.match(title) or len(title) > 32:
                    continue
                full = href if href.startswith("http") else BASE + ("" if href.startswith("/") else "/") + href
                pages.setdefault(title, full)
            time.sleep(0.2)
        if pages:
            index[area] = pages
    return index


# ---------------------------------------------------------------- 正文解析


def _strip_tags(fragment: str) -> str:
    text = re.sub(r"<[^>]+>", "", fragment)
    return html_mod.unescape(text).strip()


def _clean_code(block: str) -> str:
    """runoob 的代码块是逐 token 的 <span>，去掉标签后靠换行还原。"""
    text = re.sub(r"<br\s*/?>", "\n", block)
    text = _strip_tags(text)
    # 逐行去尾空白；连续空行压成一行
    lines = [ln.rstrip() for ln in text.split("\n")]
    out: list[str] = []
    for ln in lines:
        if ln == "" and (not out or out[-1] == ""):
            continue
        out.append(ln)
    return "\n".join(out).strip()


_SECTION_RE = re.compile(r"<h([123])[^>]*>(.*?)</h\1>", re.S)
_BLOCK_RE = re.compile(
    r'<div class="example_code">(.*?)</div>\s*(?:</div>|<br)'
    r"|<h([123])[^>]*>(.*?)</h\2>"
    r"|<p[^>]*>(.*?)</p>"
    r"|<li[^>]*>(.*?)</li>",
    re.S,
)


def parse_sections(page: str) -> list[dict]:
    """把 content 区解析成 [{title, body, code}]。

    只认 h1/h2/h3 作节界，p/li 作正文，example_code 作示例代码。
    一节都没解析出来就返回空列表——调用方据此判定"这页没有可用正文"。
    """
    start = page.find('id="content"')
    if start < 0:
        return []
    seg = page[start:]
    # 正文到评论区为止
    cut = seg.find('id="comments"')
    if cut > 0:
        seg = seg[:cut]

    sections: list[dict] = []
    current: dict | None = None

    for m in _BLOCK_RE.finditer(seg):
        code_block, h_tag, h_text, p_text, li_text = m.groups()
        if code_block is not None:
            if current is None:
                continue
            code = _clean_code(code_block)
            # 只留第一段示例代码：一页里后续示例多半是同一个知识点的变体，
            # 全塞进去会让手机端滚动条失控
            if code and not current.get("code") and len(code) <= 600:
                current["code"] = code
            continue
        if h_tag is not None:
            title = _strip_tags(h_text)
            if not title or len(title) > _MAX_SECTION_TITLE:
                # 长标题当导语并入当前节，避免内容丢失
                if current is not None and title:
                    current["body"].append(title)
                continue
            if current is not None and (current["body"] or current.get("code")):
                sections.append(current)
                if len(sections) >= _MAX_SECTIONS:
                    return _finalize(sections)
            current = {"title": title, "body": [], "code": None}
            continue
        text = _strip_tags(p_text if p_text is not None else li_text or "")
        if not text or current is None:
            continue
        if len(text) < 6:  # 太短的片段（如单个词）不成句
            continue
        current["body"].append(text)

    if current is not None and (current["body"] or current.get("code")):
        sections.append(current)
    return _finalize(sections)


def _finalize(sections: list[dict]) -> list[dict]:
    out = []
    for s in sections:
        body = "\n\n".join(s["body"]).strip()
        if not body and not s.get("code"):
            continue
        if len(body) > _MAX_SECTION_BODY:
            body = body[:_MAX_SECTION_BODY].rstrip() + "…"
        out.append({"title": s["title"], "body": body, **({"code": s["code"]} if s.get("code") else {})})
    return out


# ---------------------------------------------------------------- 匹配


def tokens(text: str) -> set[str]:
    """把标题/要点切成可比较的词元：中文按 2 字滑窗，英文按单词小写。"""
    out: set[str] = set()
    latin = re.findall(r"[A-Za-z][A-Za-z0-9+#._-]*", text)
    out.update(w.lower() for w in latin if len(w) >= 2)
    for run in re.findall(r"[一-鿿]+", text):
        for i in range(len(run) - 1):
            out.add(run[i : i + 2])
    return out


def detect_area(kp: dict) -> str | None:
    """判定 KP 属于哪个教程领域。

    只看标题与能力目标（statement）。第一版把题目文本也算进来，结果一道题里
    提到 "Java" 就把一个 JS 知识点判到 Java 域，这是误配的主要放大器。
    """
    title = kp.get("title", "").lower()
    # 先看明确点名的语言：这一步必须在关键词表之前，
    # 否则「Java 泛型」会被 "泛型" 判给 typescript（真实翻过的车）。
    for area, names in EXPLICIT_LANGUAGE:
        if any(n in title for n in names):
            return area

    probe = f" {kp.get('title', '')} {kp.get('statement', '')} ".lower()
    for area, keywords in AREA_KEYWORDS:
        for kw in keywords:
            if kw in probe:
                return area
    return None


# 页面标题里的站点/语言前缀：在域内对所有页面都一样，先剥掉才能比"这一页讲什么"。
_AREA_PREFIX = re.compile(
    r"^(javascript|js|typescript|ts|python3?|java|cpp|c\+\+|c语言|c|golang|go|rust|php|"
    r"html5?|css3?|mysql|sqlite|sql|linux|unix|docker|git|node\.js|nodejs|vue3?|spring(?:boot)?|"
    r"redis|nginx|正则表达式|regexp|http|设计模式|数据结构)\s*",
    re.I,
)


def _page_concept(page_title: str) -> str:
    """页面标题剥掉语言/站点前缀后的"这一页讲什么"。"""
    out = _AREA_PREFIX.sub("", page_title.strip())
    return out or page_title.strip()


def match_score(kp_title: str, page_title: str) -> float:
    """KP 标题与页面标题的匹配分：**页面的主概念是否落在 KP 标题里**。

    前两版都错在比较方向上：
      - v1 用「页面词元有多少落在 KP 词汇里」，于是「C 函数」对「var/let/const」
        也能靠凑词元过阈值（教错内容）；
      - v2 用双向包含，对复合中文标题过于苛刻（「作用域与闭包」匹配不上
        「JavaScript 闭包」），覆盖率掉到 1.7%。
    跨语言误配的根治手段是 [detect_area] 的领域限定，不是匹配方向。域内要回答的
    问题是"这一页讲的东西，是不是这个知识点标题里的东西"，所以：
      1. 剥掉语言前缀得到页面主概念；
      2. 主概念的中文词元 / 英文主体在 KP 标题里出现的比例，即分数。
    """
    kp_norm = re.sub(r"\s+", "", kp_title).lower()
    concept = _page_concept(page_title)
    concept_norm = re.sub(r"\s+", "", concept).lower()
    if not kp_norm or not concept_norm:
        return 0.0
    # 页面主概念整体出现在 KP 标题里 → 就是这一页
    if concept_norm in kp_norm:
        return 1.0

    # 复合标题（「作用域与闭包」「解构与展开」）：任一侧在 KP 标题里都算命中。
    # 这些 KP 本来就是"两件事一起讲"，对应页面讲其中一件也教得对。
    parts = [p.strip() for p in re.split(r"[与和、/]", concept_norm) if len(p.strip()) >= 2]
    if len(parts) > 1:
        for part in parts:
            if part in kp_norm:
                return 1.0

    # 英文主体（如 Promise / Docker）：≥3 字符且出现在 KP 标题里
    latin = re.findall(r"[A-Za-z][A-Za-z0-9+#._-]*", concept)
    if latin:
        main = max(latin, key=len).lower()
        if len(main) >= 3:
            return 0.9 if main in kp_norm else 0.0

    # 中文：页面主概念的 2 字词元有多少落在 KP 标题里
    concept_tokens = tokens(concept)
    kp_tokens = tokens(kp_title)
    if not concept_tokens:
        return 0.0
    hit = len(concept_tokens & kp_tokens)
    return hit / len(concept_tokens)


# 阈值提高：宁可少教，不可教错。0.6 ≈ 中文标题至少 60% 的词元出现在页面标题里。
MIN_SCORE = 0.6
# 与次优分数的差距要求：两个候选分数接近说明判定不可靠，直接放弃。
MIN_MARGIN = 0.2


def load_kps() -> list[dict]:
    kps: list[dict] = []
    for f in sorted(CONTENT_DIR.glob("*.json")):
        data = json.loads(f.read_text(encoding="utf-8"))
        kps.extend(data.get("knowledge_points", []))
    return kps


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true", help="只统计覆盖率，不写文件")
    ap.add_argument("--limit", type=int, default=0, help="只处理前 N 个 KP")
    args = ap.parse_args()

    if not KP_CONTENT.exists():
        print(f"找不到 {KP_CONTENT}", file=sys.stderr)
        return 1

    store: dict[str, dict] = json.loads(KP_CONTENT.read_text(encoding="utf-8"))
    # 每轮重建 sections：上一版的匹配可能整体作废（第一版把 C 教程塞进 JS 知识点），
    # 增量保留会把错内容留在库里。
    for v in store.values():
        v.pop("sections", None)
    kps = load_kps()
    if args.limit:
        kps = kps[: args.limit]

    area_pages = build_index()
    print(f"  索引覆盖领域：{len(area_pages)}，页面合计：{sum(len(v) for v in area_pages.values())}")

    # 匹配：先定领域，再在域内按标题严格匹配；跨领域不会误配（结构性保证）
    plan: dict[str, str] = {}
    unmatched: list[str] = []
    no_area: list[str] = []
    ambiguous = 0
    for kp in kps:
        kid = kp["kp_id"]
        if kid not in store:
            continue
        area = detect_area(kp)
        if area is None or area not in area_pages:
            no_area.append(kp.get("title", kid))
            continue
        kp_title = kp.get("title", "")
        scored = sorted(
            ((match_score(kp_title, page_title), page_title) for page_title in area_pages[area]),
            key=lambda t: t[0],
            reverse=True,
        )
        if not scored or scored[0][0] < MIN_SCORE:
            unmatched.append(kp_title)
            continue
        # 只在与次优"都没满分的接近分数"时才放弃。
        # 两个页面都是 1.0（如「作用域与闭包」同时对上「JavaScript 闭包」和
        # 「JavaScript 作用域」）不是歧义：它们都是这个 KP 的子概念页，
        # 取任一都教得对。真正危险的是 0.62 vs 0.60 这种"都很勉强"的情况。
        if (
            len(scored) > 1
            and scored[0][0] < 1.0
            and scored[0][0] - scored[1][0] < MIN_MARGIN
        ):
            ambiguous += 1
            unmatched.append(kp_title)
            continue
        plan[kid] = scored[0][1]

    print(f"待抓取 KP：{len(plan)} / {len(kps)}（其余保留原摘要）")

    # 页面去重抓取：url 由 title → (area) 反查
    title_to_url: dict[str, str] = {}
    for pages_in_area in area_pages.values():
        for t, u in pages_in_area.items():
            title_to_url.setdefault(t, u)
    pages: dict[str, str] = {}
    for t in plan.values():
        if t in title_to_url:
            pages.setdefault(t, title_to_url[t])
    print(f"去重后需抓取页面：{len(pages)}")

    fetched: dict[str, list[dict]] = {}
    for i, (title, url) in enumerate(pages.items(), 1):
        if i % 25 == 0:
            print(f"  已抓 {i}/{len(pages)} …")
        try:
            html_text = http_get(url)
        except Exception as e:
            print(f"  ! {title} 抓取失败：{e}", file=sys.stderr)
            continue
        secs = parse_sections(html_text)
        if secs:
            fetched[title] = secs
        time.sleep(0.15)

    filled = 0
    for kid, title in plan.items():
        secs: list[dict] = list(fetched.get(title, [])[:_MAX_SECTIONS])
        if secs:
            store[kid]["sections"] = secs
            filled += 1

    total = len(store)
    have = sum(1 for v in store.values() if v.get("sections"))
    print("\n覆盖结果：")
    print(f"  kp_content 总条目：{total}")
    print(f"  有分节正文：{have}（本轮新增 {filled}）")
    print(f"  仍然只有摘要：{total - have}")
    if no_area:
        print(f"  没有对应教程领域（不抓正文）：{len(no_area)}，例如：{'、'.join(no_area[:6])}")
    if unmatched:
        print(f"  域内未严格匹配（宁缺勿错）：{len(unmatched)}，例如：{'、'.join(unmatched[:6])}")
    if ambiguous:
        print(f"  其中因候选分差过小而放弃：{ambiguous}")

    if args.dry_run:
        print("\n--dry-run：未写入文件")
        return 0

    KP_CONTENT.write_text(
        json.dumps(store, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
    )
    print(f"\n已写入 {KP_CONTENT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())