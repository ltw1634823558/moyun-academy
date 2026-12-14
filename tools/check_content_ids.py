"""Verify the permanent card registry and content revisions against a git baseline."""
import argparse
import io
import json
from pathlib import Path
import subprocess
import tarfile

ROOT = Path(__file__).resolve().parents[1]
DIR = 'app/src/main/assets/content'


def read_versions(reference):
    if reference:
        data = subprocess.check_output(['git', 'archive', reference, DIR], cwd=ROOT)
        with tarfile.open(fileobj=io.BytesIO(data)) as files:
            return [json.load(files.extractfile(f)) for f in files if f.name.endswith('.json')]
    return [json.loads(f.read_text('utf-8')) for f in (ROOT / DIR).glob('*.json')]


def registry(packages, historical=False):
    cards, versions = {}, {}
    for data in packages:
        package = data['package_id']
        if package in versions:
            raise ValueError(f'Duplicate package {package}')
        version = data.get('content_version', 0)
        if not historical and version <= 0:
            raise ValueError(f'Missing content_version in {package}')
        versions[package] = data
        for group, tag in [('knowledge_points', 'C'), ('card_supplements', 'S')]:
            seq = 0
            for kp in data.get(group, []):
                for card in kp['cards']:
                    seq += 1
                    fallback = f'{package}-{tag}{seq}' if historical and version == 0 else None
                    card_id = card.get('card_id', fallback)
                    if (not card_id or not card_id.startswith(package + '-') or card_id in cards
                            or not card_id.removeprefix(package + '-') or '-' in card_id.removeprefix(package + '-')):
                        raise ValueError(f'Invalid or duplicate card_id {card_id} in {package}')
                    cards[card_id] = kp['kp_id']
    return cards, versions


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--base', default='v0.1.0')
    base = parser.parse_args().base
    current, packages = registry(read_versions(None))
    old, versions = registry(read_versions(base), historical=True)
    for card, owner in old.items():
        if card not in current or current[card] != owner:
            raise ValueError(f'ID removed or reassigned without a migration: {card} ({owner})')
    for name, previous in versions.items():
        new = packages[name]
        if previous != new and new['content_version'] <= previous.get('content_version', 0):
            raise ValueError(f'Increment content_version for {name}')
    print(f'OK - {len(packages)} packages, {len(current)} cards, baseline {base}')


if __name__ == '__main__':
    main()
