"""Verify a release APK against the repository's pinned public signing certificate."""
import argparse
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
FINGERPRINT = ROOT / "signing" / "release-cert.sha256"


def certificate_sha256(output: str) -> str:
    matches = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest:[ \t]*([0-9a-f:]+)\s*$", output, re.IGNORECASE | re.MULTILINE)
    if len(matches) != 1:
        raise ValueError("APK signature report must contain exactly one certificate")
    result = matches[0].replace(":", "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", result):
        raise ValueError("invalid APK signing certificate fingerprint")
    return result


def verify(apk: Path, apksigner: Path, expected: str) -> str:
    report = subprocess.run([str(apksigner), "verify", "--print-certs", str(apk)],
                            check=True, capture_output=True, text=True).stdout
    actual = certificate_sha256(report)
    if actual != expected.lower():
        raise ValueError(f"unexpected signer certificate SHA-256: {actual}")
    return actual


def sdk_path() -> Path:
    for key in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        if os.environ.get(key):
            return Path(os.environ[key])
    props = ROOT / "local.properties"
    if props.exists():
        for line in props.read_text(encoding="utf-8-sig").splitlines():
            if line.startswith("sdk.dir="):
                raw = line.partition("=")[2].replace(r"\:", ":").replace(r"\\", "\\")
                return Path(raw)
    raise FileNotFoundError("Android SDK path was not found")


def find_apksigner() -> Path:
    sdk = sdk_path()
    found = []
    for directory in (sdk / "build-tools").iterdir():
        candidate = directory / ("apksigner.bat" if os.name == "nt" else "apksigner")
        if candidate.is_file():
            found.append((tuple(int(n) for n in re.findall(r"\d+", directory.name)), candidate))
    if not found:
        raise FileNotFoundError("Android build-tools apksigner was not found")
    return max(found, key=lambda item: item[0])[1]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("--apksigner", type=Path)
    args = parser.parse_args()
    expected = FINGERPRINT.read_text(encoding="ascii").strip()
    signer = verify(args.apk, args.apksigner or find_apksigner(), expected)
    print(f"APK signature valid; certificate SHA-256 {signer}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
