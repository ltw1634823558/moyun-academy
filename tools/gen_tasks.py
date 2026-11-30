#!/usr/bin/env python3
"""按 tools/worker_brief.md + tools/d3_chapters.json 生成每篇的派发任务书。"""
import json, glob, os, re, sys, collections
sys.stdout.reconfigure(encoding='utf-8')
kp = json.load(open('app/src/main/assets/config/kp_content.json', encoding='utf-8'))
done = {os.path.basename(p)[:-5] for p in glob.glob('tools/lessons/*.json')}
chapters = json.load(open('tools/d3_chapters.json', encoding='utf-8'))
brief = open('tools/worker_brief.md', encoding='utf-8').read()
os.makedirs('tools/tasks', exist_ok=True)

def lang_of(title):
    tl = title.lower()
    if 'javascript' in tl or 'console.log' in tl: return 'javascript'
    if 'vue' in tl or 'typescript' in tl: return 'javascript'
    if 'python' in tl or 'numpy' in tl: return 'python'
    if 'java' in tl and 'javascript' not in tl: return 'java'
    if 'rust' in tl or 'cargo' in tl: return 'rust'
    if re.search(r'\bgo\b', tl) or tl.startswith('go'): return 'go'
    if 'sql' in tl or 'mysql' in tl: return 'sql'
    return None

RULE = {
 'python': '标题无语言关键词 → 代码块 codeLang 默认用 "python"（真 Python，必须实跑 exit=0）；SQL 内容可另用 "sql"（首行写 sqlite3 版本声明）；纯命令/配置可用 "bash"/"text"（中性，不参与错配判定）。',
 'javascript': '标题判定语言是 JavaScript → 所有代码块 codeLang 必须用 "javascript"（真 JS，node 实跑 exit=0）。',
 'java': '标题判定语言是 Java → 代码块 codeLang 用 "java"（真 Java，jbr-21 单文件跑）；不完整片段会被核验跳过，但仍要能编译。',
 'sql': '标题判定语言是 SQL → 代码块 codeLang 用 "sql"，首行必须写 sqlite3 版本声明（本机无 MySQL，方言差异在正文说明）。',
 'rust': '标题判定语言是 Rust → codeLang 用 "rust"，代码块首行必须标注「未经实跑」（本机无运行器）。',
 'go': '标题判定语言是 Go → codeLang 用 "go"，代码块首行必须标注「未经实跑」（本机无运行器）。',
}

pending = sorted(k for k in kp if k.startswith('D3.') and k not in done)
made = []
for k in pending:
    ch = '.'.join(k.split('.')[:2])
    meta = chapters[ch]
    ex = next((p for p in meta['examples'] if os.path.exists(p)), 'tools/lessons/D2.1.1.001.json')
    lang = meta.get('lang') or lang_of(kp[k]['title']) or 'python'
    angles = '\n'.join('- ' + a for a in meta['angles'])
    text = (brief.replace('{{KP_ID}}', k)
                 .replace('{{TITLE}}', kp[k]['title'])
                 .replace('{{EXAMPLE}}', ex)
                 .replace('{{LANG_RULE}}', RULE[lang])
                 .replace('{{ANGLES}}', angles))
    text = '# 任务书\n\n**章节主题：' + ch + ' ' + meta['theme'] + '**\n\n' + text
    open(os.path.join('tools', 'tasks', k + '.md'), 'w', encoding='utf-8').write(text)
    made.append((k, ch, lang))
print('generated', len(made))
print(dict(collections.Counter(m[2] for m in made)))
print(dict(collections.Counter(m[1] for m in made)))