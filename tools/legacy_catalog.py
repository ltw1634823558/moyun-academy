"""Recreate pre-stable-ID mappings from the tracked content revisions through v0.1.0."""
from collections import defaultdict
import hashlib
import io
import json
from pathlib import Path
import subprocess
import tarfile

ROOT = Path(__file__).resolve().parents[1]
CONTENT = 'app/src/main/assets/content'
TARGET = ROOT / 'app/src/main/assets/config/legacy_catalog.json'


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT)


def cards(ref):
    result = {}
    with tarfile.open(fileobj=io.BytesIO(git('archive', ref, CONTENT))) as tar:
        for item in tar:
            if not item.name.endswith('.json'):
                continue
            pkg = json.load(tar.extractfile(item))
            for tag, key in [('C', 'knowledge_points'), ('S', 'card_supplements')]:
                rows = ((kp["kp_id"], c["question"]) for kp in pkg.get(key, []) for c in kp['cards'])
                for seq, pair in enumerate(rows, 1):
                    result[f"{pkg['package_id']}-{tag}{seq}"] = pair
    return result


def generate():
    current = cards('v0.1.0')
    by_question = {value: key for key, value in current.items()}
    groups = defaultdict(list)
    for ref in git('log', '--reverse', '--format=%H', 'v0.1.0', '--', CONTENT).decode().split():
        catalog = cards(ref)
        fingerprint = hashlib.sha256('\n'.join(sorted(catalog)).encode()).hexdigest()
        groups[fingerprint].append(catalog)
    # Same ID sets cannot distinguish minor revisions. Only remap when every revision agrees.
    maps = {}
    for fingerprint, versions in groups.items():
        changes = {}
        for key in versions[0]:
            if key not in current:
                continue
            candidates = {by_question.get(version[key], '') for version in versions}
            if len(candidates) == 1 and key not in candidates:
                changes[key] = candidates.pop()
            elif len(candidates) > 1 and any(v[key][0] != current[key][0] for v in versions):
                changes[key] = ''
        maps[fingerprint] = changes
    return {'owners': {k: v[0] for k, v in current.items()}, 'mappings': maps}


if __name__ == '__main__':
    TARGET.write_text(json.dumps(generate(), ensure_ascii=False, sort_keys=True, indent=2) + '\n',
                      encoding='utf-8', newline='\n')
