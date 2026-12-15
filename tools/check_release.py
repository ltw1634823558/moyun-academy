"""Run the same checks locally and in CI. The hosted release job signs separately."""
import argparse
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--base', default='v0.2.2')
    parser.add_argument('--release', action='store_true')
    parser.add_argument('--content-only', action='store_true')
    args = parser.parse_args()
    base = args.base if args.base.strip('0') else 'v0.2.2'
    checks = [
        ['check_content_ids.py', '--base', base],
        ['merge_lessons.py', '--check'],
        ['verify_all.py', '--all', '--structure-only'],
        ['audit_lessons.py', '--gate'],
        ['verify_visuals.py', '--all'],
        ['test_scrape_official_docs.py'],
        ['test_verify_release_signature.py'],
        ['test_dependency_licenses.py'],
        ['test_license_manifest.py'],
        ['test_lesson_runners.py'],
    ]
    for script, *options in checks:
        subprocess.run([sys.executable, '-B', '-X', 'utf8', 'tools/' + script, *options],
                       cwd=ROOT, check=True)
    subprocess.run(['node', 'tools/verify-code-cards.mjs'], cwd=ROOT, check=True)
    if args.content_only:
        return
    targets = ['testDebugUnitTest', ':app:lintDebug', 'assembleDebug', 'assembleDebugAndroidTest']
    if args.release:
        if not (ROOT / 'keystore.properties').is_file():
            parser.error('Release signing configuration is missing')
        targets.append('distReleaseApk')
    wrapper = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')
    subprocess.run([str(wrapper), *targets, ':app:writeReleaseRuntimeCoordinates'], cwd=ROOT, check=True)
    subprocess.run([sys.executable, '-B', 'tools/check_dependency_licenses.py'], cwd=ROOT, check=True)


if __name__ == '__main__':
    main()
