"""Check Maven license declarations for the resolved Android runtime graph."""
from pathlib import Path
import os
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path(os.getenv("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches" / "modules-2" / "files-2.1"
OUT = ROOT / "THIRD_PARTY_LICENSES.md"
LICENSE_NAMES = {
    "apache license, version 2.0": ("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    "the apache software license, version 2.0": ("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    "the apache license, version 2.0": ("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    "apache-2.0": ("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    "apache 2.0": ("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    "mit license": ("MIT", "https://opensource.org/license/mit/"),
    "the mit license": ("MIT", "https://opensource.org/license/mit/"),
    "bsd 3-clause license": ("BSD-3-Clause", "https://opensource.org/license/bsd-3-clause/"),
    "bsd 2-clause license": ("BSD-2-Clause", "https://opensource.org/license/bsd-2-clause/"),
    "eclipse public license - v 1.0": ("EPL-1.0", "https://www.eclipse.org/legal/epl-v10.html"),
    "eclipse public license - v 2.0": ("EPL-2.0", "https://www.eclipse.org/legal/epl-2.0/"),
    "mozilla public license version 2.0": ("MPL-2.0", "https://www.mozilla.org/en-US/MPL/2.0/"),
    "isc license": ("ISC", "https://opensource.org/license/isc-license-txt/"),
}
LICENSE_OVERRIDES = {
    "com.google.guava:listenablefuture": ("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
}


def resolved():
    return sorted({tuple(line.split("\t")) for line in
                   (ROOT / "app/build/release-runtime-coordinates.txt").read_text("utf-8").splitlines()})


def inventory():
    rows, unknown = [], []
    for group, artifact, version in resolved():
        poms = list((CACHE / group / artifact / version).glob(f"*/{artifact}-{version}.pom"))
        declared = set()
        if poms:
            root = ET.parse(poms[0]).getroot()
            for item in root.findall("./{*}licenses/{*}license"):
                name = (item.findtext("{*}name") or "").strip().lower()
                if name in LICENSE_NAMES:
                    declared.add(LICENSE_NAMES[name])
        if not declared:
            declared.update(
                (spdx, url) for key, (spdx, url) in LICENSE_OVERRIDES.items()
                if f"{group}:{artifact}" == key
            )
        if not declared:
            unknown.append(f"{group}:{artifact}:{version}")
        else:
            rows.append((group, artifact, version, sorted(declared)))
    if unknown:
        raise RuntimeError("Runtime dependency has missing/unrecognized license metadata:\n" +
                           "\n".join("  " + value for value in unknown))
    return rows


def render(rows):
    lines = [
        "# Packaged Android runtime dependency licenses",
        "",
        'Generated from the resolved "releaseRuntimeClasspath" and each Maven POM license declaration.',
        "CI verifies this inventory against Gradle resolution. Each dependency keeps its upstream license.",
        "",
        "| Maven coordinate | Declared license |",
        "|---|---|",
    ]
    for group, artifact, version, licenses in rows:
        links = ", ".join(f"[{spdx}]({url})" for spdx, url in licenses)
        lines.append(f"| {group}:{artifact}:{version} | {links} |")
    return "\n".join(lines) + "\n"


def main():
    update = "--write" in sys.argv[1:]
    text = render(inventory())
    if update:
        OUT.write_text(text, encoding="utf-8", newline="\n")
        print("Updated THIRD_PARTY_LICENSES.md")
    elif not OUT.exists() or OUT.read_text(encoding="utf-8") != text:
        raise SystemExit("Runtime dependency license inventory is stale")
    else:
        print("OK - resolved runtime licenses match THIRD_PARTY_LICENSES.md")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
