"""Offline checks for the documented direct dependency license families."""
from pathlib import Path
import tomllib
import unittest

ROOT = Path(__file__).resolve().parents[1]


class DependencyCatalogTest(unittest.TestCase):
    def test_generated_runtime_license_inventory_is_tracked(self):
        self.assertTrue((ROOT / "THIRD_PARTY_LICENSES.md").is_file())

    def test_catalog_has_no_retired_http_or_game_runtime(self):
        data = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text("utf-8"))
        coordinates = [item["module"] for item in data["libraries"].values()]
        self.assertFalse(any(name.startswith("io.ktor:") for name in coordinates))
        self.assertFalse(any(name.endswith(":core-ai") for name in coordinates))

    def test_apache_notice_is_present(self):
        text = (ROOT / "THIRD_PARTY_NOTICES.md").read_text("utf-8")
        self.assertIn("AndroidX/Jetpack", text)
        self.assertIn("Apache-2.0", text)
        self.assertIn("upstream licenses", text)


if __name__ == "__main__":
    unittest.main()
